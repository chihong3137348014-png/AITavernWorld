package com.aitavern.world.presentation.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.repository.AppOfficialPreset
import com.aitavern.world.data.importexport.CompatibilityReport
import com.aitavern.world.data.importexport.sillytavern.STCardReader
import com.aitavern.world.data.importexport.sillytavern.STCharacterConverter
import com.aitavern.world.data.repository.CardWorldRepository
import com.aitavern.world.data.repository.ImportedCardWorld
import com.aitavern.world.data.repository.PresetRepository
import com.aitavern.world.data.repository.GalleryRepository
import com.aitavern.world.data.repository.WorldCoverRepository
import com.aitavern.world.data.importexport.stpreset.STPresetConverter
import com.aitavern.world.data.importexport.sillytavern.STWorldbookConverter
import com.aitavern.world.domain.model.DiagnosticEvent
import com.aitavern.world.domain.model.ImportedWorldSetting
import com.aitavern.world.domain.engine.ai.AIProposalEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.nio.charset.CharacterCodingException
import java.util.UUID
import javax.inject.Inject

data class ImportPreview(val name: String, val text: String, val isWorldbook: Boolean,
                         val count: Int, val warnings: List<String>)

enum class LibraryImportKind { PRESET, WORLDBOOK, CARD }

data class CardImportDraft(val card: CharacterEntity, val cover: Uri?, val setting: ImportedWorldSetting, val notice: String)

private class ImportReadProblem(val code: String, override val message: String) : IllegalArgumentException(message)

@HiltViewModel
class LibraryViewModel @Inject constructor(private val app: Application,
    private val database: AppDatabase, private val diagnostics: com.aitavern.world.data.repository.DiagnosticRepository? = null,
    private val cardWorlds: CardWorldRepository = CardWorldRepository(database, WorldCoverRepository(app)),
    private val presetRepository: PresetRepository = PresetRepository(database),
    private val proposals: AIProposalEngine? = null,
    private val gallery: GalleryRepository? = null,
) : ViewModel() {
    val presets = presetRepository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val worlds = database.worldDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val attachments = database.worldbookDocumentDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val books = attachments.map { rows -> rows.filter { it.sourceBookId == null } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val preview = MutableStateFlow<ImportPreview?>(null)
    val cardDraft = MutableStateFlow<CardImportDraft?>(null)
    val status = MutableStateFlow<String?>(null)
    val importedCardWorld = MutableStateFlow<ImportedCardWorld?>(null)
    val busy = MutableStateFlow(false)
    val savingPreset = MutableStateFlow(false)
    val presetSaveError = MutableStateFlow<String?>(null)
    val officialFiles = MutableStateFlow<List<String>>(emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val preferences = app.getSharedPreferences("library-seed", 0)
                if (!preferences.getBoolean("worldbook", false)) {
                    val source = com.aitavern.world.data.repository.BuiltInWorldTemplates(app).mist().sourceJson
                    database.withTransaction {
                        if (database.worldbookDocumentDao().getAll().none { it.sourceBookId == null && it.sourceJson == source })
                            com.aitavern.world.data.repository.WorldbookLibraryRepository(database).create("迷雾世界", source)
                    }
                    check(preferences.edit().putBoolean("worldbook", true).commit())
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status.value = "世界书读取失败：${e.message}" }
        }
        viewModelScope.launch(Dispatchers.IO) {
            fun files(path: String): List<String> {
                val children = app.assets.list(path).orEmpty()
                return children.flatMap { child ->
                    val full = "$path/$child"
                    if (child.endsWith(".json")) listOf(full) else files(full)
                }
            }
            officialFiles.value = listOf(AppOfficialPreset.ASSET_PATH) + files("sillytavern/presets").sorted()
        }
    }

    fun previewOfficial(path: String) = viewModelScope.launch {
        try {
            val text = withContext(Dispatchers.IO) { app.assets.open(path).bufferedReader().use { it.readText() } }
            val preset = STPresetConverter.importPreset(text, fallbackName = path.substringAfterLast('/').removeSuffix(".json"))
            diagnostics?.compatibility(CompatibilityReport.inspectPreset(text))
            preview.value = ImportPreview(preset.name, text, false,
                ((Json.parseToJsonElement(text) as JsonObject)["prompts"] as? JsonArray)?.size ?: 0, CompatibilityReport.preset(text))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { diagnostics?.failure("IMPORT_READ", e); status.value = "读取官方预设失败：${e.message}" }
    }

    fun exportOfficial(uri: Uri, path: String) = viewModelScope.launch(Dispatchers.IO) {
        try {
            app.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                app.assets.open(path).use { it.copyTo(output) }
            } ?: error("无法写入文件")
            status.value = "已导出官方原件"
        } catch (e: Exception) { status.value = "导出失败：${e.message}" }
    }

    fun readImport(uri: Uri, expected: LibraryImportKind? = null) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        preview.value = null
        cardDraft.value = null
        status.value = null
        try {
            val (text, obj, pngCover) = withContext(Dispatchers.IO) {
                val bytes = app.contentResolver.openInputStream(uri)?.use {
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val size = it.read(buffer)
                        if (size < 0) break
                        if (output.size() + size > 16 * 1024 * 1024) {
                            throw ImportReadProblem("IMPORT_TOO_LARGE", "文件超过 16 MB，请拆分后导入。")
                        }
                        output.write(buffer, 0, size)
                    }
                    output.toByteArray()
                } ?: throw ImportReadProblem("IMPORT_UNREADABLE", "无法读取文件，请重新选择。")
                val png = STCardReader.hasPngSignature(bytes)
                val text = try {
                    if (png) STCardReader.readCardBytes(bytes)
                        ?: throw ImportReadProblem("IMPORT_PNG_NO_CARD", "这张 PNG 没有可读取的角色卡资料。请选择酒馆角色卡 PNG 或 JSON。")
                    else bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                } catch (_: CharacterCodingException) {
                    throw ImportReadProblem("IMPORT_INVALID_UTF8", "这份文件无法按 UTF-8 读取，请从原应用重新导出 JSON。")
                }
                val obj = try {
                    Json.parseToJsonElement(text) as? JsonObject
                } catch (_: SerializationException) {
                    throw ImportReadProblem("IMPORT_INVALID_JSON", "文件不是有效的 JSON，请从原应用重新导出。")
                } ?: throw ImportReadProblem("IMPORT_JSON_NOT_OBJECT", "资料库需要 JSON 对象，请选择完整导出文件。")
                Triple(text, obj, uri.takeIf { png })
            }
            val book = obj["entries"] is JsonObject
            val spec = (obj["spec"] as? JsonPrimitive)?.contentOrNull
            val body = obj["data"] as? JsonObject ?: obj
            val looksLikeCard = body["name"] is JsonPrimitive &&
                listOf("first_mes", "description", "personality", "character_book").any { it in body }
            val looksLikePreset = obj["prompts"] is JsonArray || "temperature" in obj || "prompt" in obj
            val kind = when {
                spec in setOf("chara_card_v2", "chara_card_v3") || pngCover != null || !book && !looksLikePreset && looksLikeCard -> LibraryImportKind.CARD
                book -> LibraryImportKind.WORLDBOOK
                looksLikePreset -> LibraryImportKind.PRESET
                else -> null
            }
            if (expected != null && kind != expected) throw ImportReadProblem("IMPORT_TYPE_MISMATCH", when (expected) {
                LibraryImportKind.CARD -> "请选择酒馆角色卡 PNG 或 JSON。"
                LibraryImportKind.PRESET -> "请选择酒馆预设 JSON。"
                LibraryImportKind.WORLDBOOK -> "请选择酒馆世界书 JSON。"
            })
            if (kind == LibraryImportKind.CARD) {
                val card = withContext(Dispatchers.Default) { STCharacterConverter.importCharacterCard(text) }
                val fallback = CardWorldRepository.fallbackSetting(card)
                val aiReady = proposals != null && database.aiProviderDao().getSubAI() != null
                val prepared = if (aiReady) {
                    status.value = "正在用副 AI 提炼世界设定…"
                    try { withTimeoutOrNull(25_000) {
                        requireNotNull(proposals).summarizeImportedCard(CardWorldRepository.summaryMaterial(card))
                    } } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                } else null
                if (prepared == null) {
                    val notice = if (aiReady) "副 AI 未完成提炼，可以编辑原卡设定，或清空后保存。"
                        else "当前未配置副 AI，可以编辑原卡设定，或清空后保存。"
                    cardDraft.value = CardImportDraft(card, pngCover, fallback, notice)
                    status.value = null
                } else {
                    val setting = prepared.copy(
                        background = prepared.background.ifBlank { fallback.background },
                        rules = prepared.rules.ifBlank { fallback.rules },
                    )
                    status.value = "正在创建世界…"
                    try { saveCardWorld(card, pngCover, setting, card.name) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        diagnostics?.failure("IMPORT_SAVE", e)
                        cardDraft.value = CardImportDraft(card, pngCover, setting, "已提炼世界设定，保存失败。可以编辑后重试。")
                        status.value = null
                    }
                }
                return@launch
            }
            if (!book && !looksLikePreset) {
                throw ImportReadProblem("IMPORT_UNSUPPORTED_JSON", "这份 JSON 不是可导入的角色卡、预设或世界书。")
            }
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
                ?: withContext(Dispatchers.IO) { displayName(uri) } ?: if (book) "导入世界书" else "导入预设"
            if (book) STWorldbookConverter.importWorldbook(text, "preview") else STPresetConverter.importPreset(text, fallbackName = name)
            diagnostics?.compatibility(if (book) CompatibilityReport.inspectWorldbook(text) else CompatibilityReport.inspectPreset(text))
            preview.value = ImportPreview(name, text, book,
                if (book) (obj["entries"] as JsonObject).size else (obj["prompts"] as? JsonArray)?.size ?: 0,
                if (book) CompatibilityReport.worldbook(text) else CompatibilityReport.preset(text))
        } catch (e: CancellationException) { throw e }
        catch (e: ImportReadProblem) {
            diagnostics?.append(DiagnosticEvent(stage = "IMPORT_READ", code = e.code, summary = e.message))
            status.value = e.message
        }
        catch (e: Exception) {
            diagnostics?.failure("IMPORT_READ", e)
            status.value = "读取资料失败。请检查导出的文件格式，具体错误类型可在「错误详情」查看。"
        }
        finally { busy.value = false }
    }

    fun confirmCardImport(name: String, background: String, rules: String, keepInitialStory: Boolean) = viewModelScope.launch {
        val candidate = cardDraft.value ?: return@launch
        if (busy.value) return@launch
        busy.value = true
        try {
            val setting = candidate.setting.copy(background = background, rules = rules,
                people = candidate.setting.people.takeIf { keepInitialStory }.orEmpty(),
                places = candidate.setting.places.takeIf { keepInitialStory }.orEmpty())
            saveCardWorld(candidate.card, candidate.cover, setting, name)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = "导入失败：${e.message}" }
        finally { busy.value = false }
    }

    private suspend fun saveCardWorld(card: CharacterEntity, cover: Uri?, setting: ImportedWorldSetting, name: String) {
        val saved = withContext(Dispatchers.IO) { cardWorlds.create(card, cover, setting, name) }
        cardDraft.value = null
        status.value = try {
            val count = gallery?.importCardImages(card, cover, saved.worldId) ?: 0
            if (count > 0) "已创建世界，导入 $count 张随卡图片" else "已从角色卡创建世界"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "世界已创建，部分随卡图片导入失败" }
        importedCardWorld.value = saved
    }

    private fun displayName(uri: Uri): String? = try {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column < 0 || !cursor.moveToFirst()) null
            else cursor.getString(column)?.trim()?.replace(Regex("(?i)\\.json$"), "")?.trim()?.takeIf(String::isNotEmpty)
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun confirmImport(worldId: String?) = viewModelScope.launch {
        if (busy.value) return@launch
        val candidate = preview.value ?: return@launch
        busy.value = true
        try {
            if (candidate.isWorldbook) {
                com.aitavern.world.data.repository.WorldbookLibraryRepository(database).create(candidate.name, candidate.text,
                    setOfNotNull(worldId?.takeIf(String::isNotBlank)))
            } else presetRepository.importJson(candidate.text, candidate.name)
            preview.value = null
            status.value = "已保存「${candidate.name}」；请检查兼容说明后启用"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { diagnostics?.failure("IMPORT_SAVE", e); status.value = "导入失败，未完成保存：${e.message}" }
        finally { busy.value = false }
    }

    fun deleteBook(book: WorldbookDocumentEntity) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        try { com.aitavern.world.data.repository.WorldbookLibraryRepository(database).delete(book.id); status.value = "世界书已删除" }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = "删除失败：${e.message}" }
        finally { busy.value = false }
    }

    fun setDefault(preset: PresetEntity) = viewModelScope.launch {
        try { presetRepository.setDefault(preset.id); status.value = "默认预设已设为「${preset.name}」" }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = "无法设为默认：${e.message}" }
    }

    fun deletePreset(preset: PresetEntity) = viewModelScope.launch {
        try { presetRepository.delete(preset.id); status.value = "预设已删除" }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = "无法删除：${e.message}" }
    }

    fun savePreset(preset: PresetEntity, isNew: Boolean = false, onSaved: () -> Unit = {}) = viewModelScope.launch {
        if (savingPreset.value) return@launch
        savingPreset.value = true
        presetSaveError.value = null
        try {
            presetRepository.save(preset, isNew)
            status.value = "已保存预设、提示词内容、顺序与开关"
            onSaved()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { presetSaveError.value = "保存失败：${e.message}"; status.value = presetSaveError.value }
        finally { savingPreset.value = false }
    }

    fun export(uri: Uri, preset: PresetEntity? = null, book: WorldbookDocumentEntity? = null) = viewModelScope.launch {
        try {
            val text = if (preset != null) STPresetConverter.exportPreset(preset) else {
                require(book != null)
                val ids = Json.decodeFromString<List<String>>(book.entryIds)
                val entries = ids.mapNotNull { database.worldbookEntryDao().getById(it) }
                STWorldbookConverter.exportWorldbook(entries, book.name, originalDocument = book.sourceJson)
            }
            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri, "wt")?.use { output -> output.bufferedWriter().use { it.write(text) } }
                    ?: error("无法写入目标文件")
            }
            status.value = "已导出 JSON"
        } catch (e: Exception) { status.value = "导出失败：${e.message}" }
    }
}
