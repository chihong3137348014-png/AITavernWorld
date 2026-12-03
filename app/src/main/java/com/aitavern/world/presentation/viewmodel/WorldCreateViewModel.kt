package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.data.entity.VariableEntity
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.data.entity.WorldbookDocumentEntity
import com.aitavern.world.data.repository.BuiltInWorldTemplates
import com.aitavern.world.data.repository.WorldTemplateContent
import com.aitavern.world.data.repository.*
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.WorldCharacterEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import com.aitavern.world.domain.engine.version.VersionEngine
import com.aitavern.world.domain.model.NativeWorldOpening
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class WorldDraft(
    val name: String = "", val genre: String = "", val background: String = "", val rules: String = "",
    val opening: String = "", val player: String = "", val tone: String = "", val startingGold: String = "0"
) {
    fun description() = listOfNotNull(
        genre.takeIf { it.isNotBlank() }?.let { "世界类型：${it.trim()}" },
        background.takeIf { it.isNotBlank() }?.let { "世界背景\n${it.trim()}" },
        player.takeIf { it.isNotBlank() }?.let { "我的身份\n${it.trim()}" },
        opening.takeIf { it.isNotBlank() }?.let { "${NativeWorldOpening.HEADING}\n${it.trim()}" }
    ).joinToString("\n\n")
    fun narrativeRules() = listOfNotNull(rules.trim().takeIf { it.isNotBlank() },
        tone.takeIf { it.isNotBlank() }?.let { "叙事风格：${it.trim()}" }).joinToString("\n\n")
    fun gold(): Long = startingGold.toLongOrNull()?.takeIf { it in 0..1_000_000_000L }
        ?: throw IllegalArgumentException("初始金币请填写 0 到 1000000000 的整数")
}

@HiltViewModel
class WorldCreateViewModel @Inject constructor(private val database: AppDatabase, private val versions: VersionEngine,
    private val templates: BuiltInWorldTemplates) : ViewModel() {
    val draft = MutableStateFlow(WorldDraft())
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val selectedTemplate = MutableStateFlow<WorldTemplateContent?>(null)
    val loadingTemplate = MutableStateFlow(false)
    val availableTemplates = MutableStateFlow<List<AdaptedWorld>>(emptyList())
    val selectedModules = MutableStateFlow<Set<String>>(emptySet())
    init { viewModelScope.launch {
        try { availableTemplates.value = templates.adaptations() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "内置世界读取失败：${e.message}" }
    } }
    fun toggleModule(type: String) {
        if (saving.value || loadingTemplate.value) return
        if (type !in AtlasKinds.names && type != "PEOPLE_PANEL") return
        selectedModules.value = if (type in selectedModules.value) selectedModules.value - type else selectedModules.value + type
    }
    fun useMistWorld() = useTemplate(MistWorld.ID)
    fun useTemplate(id: String) = viewModelScope.launch {
        if (saving.value || loadingTemplate.value) return@launch
        loadingTemplate.value = true; error.value = null
        try {
            val template = templates.load(id)
            draft.value = WorldDraft(name = template.name, genre = template.genre, background = template.background,
                rules = template.rules, opening = template.opening, player = template.player, tone = template.tone)
            selectedTemplate.value = template
            selectedModules.value = emptySet()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "世界设定读取失败：${e.message}" }
        finally { loadingTemplate.value = false }
    }
    fun clearTemplate() { if (!saving.value && !loadingTemplate.value) { selectedTemplate.value = null; selectedModules.value = emptySet(); draft.value = WorldDraft(); error.value = null } }
    fun change(update: (WorldDraft) -> WorldDraft) { draft.value = update(draft.value); error.value = null }
    fun create(onSaved: (String) -> Unit) = viewModelScope.launch {
        if (saving.value || loadingTemplate.value) return@launch
        saving.value = true; error.value = null
        try {
            val value = draft.value
            val template = selectedTemplate.value
            require(value.name.isNotBlank()) { "请给世界取个名字" }
            val gold = value.gold()
            val id = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
            database.withTransaction {
                database.worldDao().insert(WorldEntity(id = id, name = value.name.trim(),
                    description = value.description(), rules = value.narrativeRules(), createdAt = now,
                    updatedAt = now, isActive = true, lastAccessedAt = now))
                val branch = versions.createMainBranch(id)
                database.variableDao().upsert(VariableEntity(id = UUID.randomUUID().toString(), worldId = id,
                    name = "player.gold", scope = "CHARACTER", scopeId = "player", valueType = "NUMBER",
                    value = gold.toString(), description = "初始金币", metadata = null, createdAt = now, updatedAt = now))
                if (template != null) {
                    val entries = template.entries(id)
                    database.worldbookEntryDao().insertAll(entries)
                    database.worldbookDocumentDao().insert(WorldbookDocumentEntity(UUID.randomUUID().toString(), id,
                        template.bookName, template.sourceJson, Json.encodeToString(entries.map { it.id }), now))
                    if (template.records.isNotEmpty()) {
                        database.variableDao().upsert(VariableEntity(UUID.randomUUID().toString(), id, "atlas.catalog", "LIBRARY", null,
                            "JSON", Json.encodeToString(template.records), "内置改编资料（非当前状态）", null, now, now))
                        template.records.filter { it.kind == "ATLAS_PEOPLE" }.forEach { record ->
                            val characterId = UUID.randomUUID().toString()
                            database.characterDao().insert(CharacterEntity(id = characterId, name = record.title,
                                description = record.text + "\n" + record.fields.entries.joinToString("\n") { "${it.key}：${it.value}" },
                                personality = "以人物资料和当前剧情为准", scenario = template.name, firstMessage = "", exampleDialogue = "",
                                tags = "内置改编,${template.name}", createdAt = now, updatedAt = now))
                            database.worldCharacterDao().insert(WorldCharacterEntity(UUID.randomUUID().toString(), id, characterId,
                                buildJsonObject { put("source", record.source); put("templateId", template.id) }.toString(), true, now, now))
                        }
                    }
                    if (template.id == MistWorld.ID) {
                    // Native storage uses the same world-level item format as shop purchases.
                    val catalog = buildJsonObject {
                        put("mist_world_guide", buildJsonObject { put("name", "世界指南"); put("description", "随穿越者到来的指南，记录迷雾大陆的生存和领地常识。") })
                        put("mist_starter_pack", buildJsonObject { put("name", "新手礼包（未开启）"); put("description", "穿越时获得的新手礼包。尚未开启，内容需在后续剧情中发现。") })
                    }
                    database.variableDao().upsert(VariableEntity(UUID.randomUUID().toString(), id, "player.inventory", "CHARACTER", "player",
                        "JSON", Json.encodeToString(listOf("mist_world_guide", "mist_starter_pack")), "随身初始物品",
                        buildJsonObject { put("catalog", catalog); put("templateId", template.id) }.toString(), now, now))
                    // This is the built-in native inventory adapter; no imported code or event handlers are executed.
                    database.worldModuleDao().insert(WorldModuleEntity(UUID.randomUUID().toString(), id, "module_inventory", "背包", "1.0.0", true,
                        "{}", "{}", buildJsonObject { put("moduleType", "INVENTORY"); put("templateId", template.id) }.toString(), now, now))
                    }
                }
                if (value.opening.isNotBlank()) database.messageDao().insert(MessageEntity(
                    id = UUID.randomUUID().toString(), worldId = id, branchId = branch.id, role = "ASSISTANT",
                    content = value.opening.trim(), metadata = buildJsonObject {
                        put("origin", if (template != null) "world-template" else "world-opening")
                        if (template != null) {
                            put("templateId", template.id)
                            put("sourceSha256", template.sourceHash)
                        }
                    }.toString(), createdAt = now, updatedAt = now))
                selectedModules.value.forEach { type -> database.worldModuleDao().insert(WorldModuleEntity(
                    UUID.randomUUID().toString(), id,
                    if (type == "PEOPLE_PANEL") "module_people_panel" else AtlasKinds.moduleId(type),
                    if (type == "PEOPLE_PANEL") "人物探视" else AtlasKinds.names.getValue(type), "1.0.0", true,
                    "{}", "{}", buildJsonObject { put("moduleType", type) }.toString(), now, now)) }
            }
            onSaved(id)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "创建失败：${e.message}" }
        finally { saving.value = false }
    }
}
