package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.VariableEntity
import com.aitavern.world.data.repository.*
import com.aitavern.world.domain.engine.version.VersionEngine
import com.aitavern.world.domain.model.StoryLocation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class AtlasViewModel @Inject constructor(
    private val db: AppDatabase,
    private val versions: VersionEngine,
    private val storyMemory: StoryMemoryRepository,
    handle: SavedStateHandle
) : ViewModel() {
    val worldId = handle.get<String>("worldId").orEmpty()
    val kind = handle.get<String>("kind").orEmpty()
    val recordId = handle.get<String>("record").orEmpty()
    private val requestedBranch = handle.get<String>("branch").orEmpty()
    val records = MutableStateFlow<List<AtlasRecord>>(emptyList())
    val note = MutableStateFlow("")
    val savedNote = MutableStateFlow("")
    val loading = MutableStateFlow(true)
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val feedback = MutableStateFlow<String?>(null)
    val branch = MutableStateFlow("")
    val branchName = MutableStateFlow("")
    val locations = MutableStateFlow<Map<String, StoryLocation>>(emptyMap())
    val factions = MutableStateFlow<Map<String, AtlasFaction>>(emptyMap())
    val factionError = MutableStateFlow<String?>(null)
    private var references = emptyList<AtlasRecord>()
    private var loadJob: Job? = null

    init { load() }

    fun load() {
        if (loadJob?.isActive == true || saving.value) return
        loadJob = viewModelScope.launch { readAtlas() }
    }

    private suspend fun readAtlas() {
        loading.value = true; error.value = null
        branch.value = ""
        branchName.value = ""
        locations.value = emptyMap()
        factions.value = emptyMap()
        records.value = emptyList()
        try {
            require(kind in AtlasKinds.names) { "未知资料类型" }
            require(db.worldDao().getById(worldId) != null) { "世界不存在" }
            require(isModuleEnabled()) { "请先为世界启用此模块" }
            val chosen = if (requestedBranch.isBlank()) versions.getActiveBranch(worldId)
                else versions.getBranches(worldId).firstOrNull { it.id == requestedBranch }
            require(chosen != null) { "请先开启这个世界的故事" }
            branch.value = chosen.id
            branchName.value = chosen.name
            references = readReferences()
            records.value = references
            if (kind == AtlasKinds.PLACES) {
                locations.value = withContext(Dispatchers.Default) { storyMemory.load(worldId, chosen.id).locations }
                records.value = references + locations.value.values.map(::placeRecord)
            }
            if (kind == AtlasKinds.FACTIONS) showFactions(readFactions(chosen.id))
            if (recordId.isNotBlank()) {
                require(records.value.any { it.id == recordId }) { "这份资料已不存在" }
                note.value = db.variableDao().getByName(worldId, noteKey())?.value.orEmpty()
                savedNote.value = note.value
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = e.message ?: "资料读取失败" }
        finally { loading.value = false }
    }

    private suspend fun readReferences(): List<AtlasRecord> {
        val raw = db.variableDao().getByName(worldId, "atlas.catalog")?.value ?: "[]"
        return Json.decodeFromString<List<AtlasRecord>>(raw).filter { it.kind == kind }
    }

    fun placeId(key: String) = "story-place:$key"

    private fun placeRecord(place: StoryLocation) = AtlasRecord(placeId(place.key), kind, place.name.orEmpty(),
        place.description.orEmpty(), "当前存档剧情", buildMap {
            place.parentKey?.let { locations.value[it]?.name }?.let { put("所属地点", it) }
        })

    private fun factionKey(branchId: String) = "atlas.factions.$branchId"

    private suspend fun readFactions(branchId: String): Map<String, AtlasFaction> =
        db.variableDao().getByName(worldId, factionKey(branchId))?.value
            ?.let { Json.decodeFromString<Map<String, AtlasFaction>>(it) }.orEmpty()

    private fun showFactions(data: Map<String, AtlasFaction>) {
        factions.value = data
        records.value = references + data.filterKeys { it.startsWith("local-faction:") }.map { (id, faction) ->
            AtlasRecord(id, kind, faction.name, "", "手动登记")
        }
    }

    fun saveFaction(id: String?, draft: AtlasFaction, onSaved: () -> Unit) {
        if (kind != AtlasKinds.FACTIONS || loading.value || saving.value || branch.value.isBlank()) return
        val branchId = branch.value
        val key = id ?: "local-faction:${UUID.randomUUID()}"
        val normalized = draft.copy(name = draft.name.trim(), recent = draft.recent.trim())
        factionError.value = null
        saving.value = true
        viewModelScope.launch {
            try {
                val (catalog, updated) = db.withTransaction {
                    requireWritableBranch(branchId)
                    val catalog = readReferences()
                    val existing = readFactions(branchId)
                    val reference = catalog.find { it.id == key }
                    require(id == null || reference != null || key in existing) { "阵营已不存在" }
                    val faction = normalized.copy(name = reference?.title ?: normalized.name)
                    require(reference != null || faction.name.length in 1..80) { "请输入 1 至 80 字的阵营名称" }
                    require(faction.recent.length <= 2400) { "近况最多 2400 字" }
                    if (reference == null) {
                        require(catalog.none { it.title.trim().equals(faction.name, ignoreCase = true) } &&
                            existing.none { (otherId, other) -> otherId != key &&
                                other.name.equals(faction.name, ignoreCase = true) }) { "已登记同名阵营，请编辑已有条目" }
                    }
                    val updated = existing + (key to faction)
                    val now = System.currentTimeMillis()
                    db.variableDao().upsert(VariableEntity(UUID.randomUUID().toString(), worldId, factionKey(branchId),
                        "BRANCH", branchId, "JSON", Json.encodeToString(updated), "手动阵营记录", null, now, now))
                    catalog to updated
                }
                references = catalog
                showFactions(updated)
                onSaved()
                feedback.value = "阵营记录已保存"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { factionError.value = e.message ?: "阵营保存失败" }
            finally { saving.value = false }
        }
    }

    private suspend fun requireWritableBranch(branchId: String) {
        require(db.worldDao().getById(worldId) != null) { "世界已不存在" }
        require(db.chatBranchDao().getById(branchId)?.worldId == worldId) { "存档已不存在" }
        require(isModuleEnabled()) { "模块已停用" }
    }

    private fun noteKey() = "atlas.note.${branch.value}.$kind.$recordId"
    private suspend fun isModuleEnabled() = db.worldModuleDao().getEnabled(worldId).any { instance ->
        val type = runCatching { Json.parseToJsonElement(instance.instanceData).jsonObject["moduleType"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        (type ?: if (instance.moduleId == AtlasKinds.moduleId(kind)) kind else null) == kind
    }
    fun saveNote() {
        if (saving.value || loading.value || branch.value.isBlank() || recordId.isBlank()) return
        val value = note.value
        if (value.length > 10000) { error.value = "笔记最多10000字"; return }
        saving.value = true
        viewModelScope.launch {
            try {
                db.withTransaction {
                    requireWritableBranch(branch.value)
                    val now = System.currentTimeMillis()
                    db.variableDao().upsert(VariableEntity(UUID.randomUUID().toString(), worldId, noteKey(), "BRANCH", branch.value,
                        "STRING", value, "手动资料笔记；不是已结算行动或自动更新状态", null, now, now))
                }
                savedNote.value = value; error.value = null; feedback.value = "已保存到当前存档"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = e.message ?: "保存失败，笔记仍保留在输入框中" }
            finally { saving.value = false }
        }
    }
}
