package com.aitavern.world.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.domain.engine.version.VersionEngine
import com.aitavern.world.domain.model.ImportedWorldSetting
import com.aitavern.world.domain.model.NativeWorldOpening
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject

data class ImportedCardWorld(val worldId: String, val branchId: String)

data class CardOpening(
    val title: String, val source: String, val customPage: Boolean = false, val htmlPage: Boolean = false,
)

class CardWorldRepository @Inject constructor(
    private val database: AppDatabase,
    private val covers: WorldCoverRepository,
    private val story: StoryMemoryRepository? = null,
) {
    private val versions = VersionEngine(database.worldVersionDao(), database.worldStateDao(),
        database.chatBranchDao(), database.messageDao(), database.worldDao(), database)

    suspend fun create(card: CharacterEntity, cover: Uri?,
        setting: ImportedWorldSetting = fallbackSetting(card), importName: String = card.name): ImportedCardWorld {
        require(importName.isNotBlank()) { "请填写世界名称" }
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val world = WorldEntity(id, importName.trim(), overviewText(setting.background), overviewText(setting.rules), now, now, true, now)
        try {
            if (cover != null) covers.setCover(id, cover)
            return database.withTransaction {
                database.worldDao().insert(world)
                database.characterDao().insertImported(ImportedWorldCardEntity(id, card))
                val binding = buildJsonObject {
                    put("cardWorld", true)
                    put("characterBookEnabled", true)
                }
                val row = WorldCharacterEntity(UUID.randomUUID().toString(), id, card.id, binding.toString(), true, now, now)
                database.worldCharacterDao().insert(row)
                CardWorldBookRepository(database).attach(row, card)
                val branch = versions.createMainBranch(id)
                val initial = setting.initialStory()
                if (initial.locations.isNotEmpty() || initial.npcs.isNotEmpty())
                    requireNotNull(story).saveEdit(id, branch.id, initial)
                ImportedCardWorld(id, branch.id)
            }
        } catch (e: Exception) {
            if (cover != null) withContext(NonCancellable) {
                if (database.worldDao().getById(id) == null) covers.removeCover(id)
            }
            throw e
        }
    }

    suspend fun character(world: String): CharacterEntity? {
        val binding = database.worldCharacterDao().getByWorld(world).firstOrNull {
            it.isActive && isImportedCard(it.instanceData)
        } ?: return null
        return database.characterDao().getById(binding.characterId)
    }

    suspend fun openingsForWorld(world: WorldEntity): List<CardOpening> {
        val card = character(world.id)
        return if (card != null) openings(card) else nativeOpenings(world)
    }

    suspend fun canStart(world: String, branch: String): Boolean {
        require(database.chatBranchDao().getById(branch)?.worldId == world) { "开场不属于当前分支" }
        return database.messageDao().getByBranch(branch).none { it.role == "USER" || it.role == "ASSISTANT" }
    }

    suspend fun start(world: String, branch: String, index: Int, user: String) = database.withTransaction {
        require(canStart(world, branch)) { "这个分支已经开始" }
        val card = character(world) ?: error("这个世界的原角色卡已移除")
        saveOpening(world, branch, index, user, openings(card), card)
    }

    suspend fun startFromOverview(world: String, branch: String, index: Int, user: String): Boolean =
        database.withTransaction {
            if (!canStart(world, branch)) return@withTransaction false
            val card = character(world)
            val openings = if (card != null) openings(card) else {
                nativeOpenings(database.worldDao().getById(world) ?: error("这个世界已不存在"))
            }
            val selected = openings.getOrNull(index) ?: error("开场白已更改，请重新选择")
            if (selected.customPage) return@withTransaction true
            saveOpening(world, branch, index, user, openings, card)
            false
        }

    private suspend fun saveOpening(world: String, branch: String, index: Int, user: String,
        available: List<CardOpening>, card: CharacterEntity?,
    ) {
        val opening = available.getOrNull(index)?.takeUnless { it.customPage } ?: error("请选择有效的开场")
        val content = if (card == null) opening.source else renderOpening(opening.source, user, card.name)
        val metadata = buildJsonObject {
            if (card == null) put("origin", "world-opening") else put("cardOpening", index)
            put("generationStatus", "COMPLETED")
            put("sourceOutput", opening.source)
        }
        val now = System.currentTimeMillis()
        database.messageDao().insert(MessageEntity(UUID.randomUUID().toString(), world, branch,
            role = "ASSISTANT", characterId = card?.id, content = content,
            metadata = metadata.toString(), createdAt = now, updatedAt = now))
    }

    companion object {
        private const val LUANXUE_OPENING = "[[LUANXUE_OPENING]]"
        private val identity = Regex("""\{\{\s*(user|char)\s*\}\}""", RegexOption.IGNORE_CASE)
        private val html = Regex("""(?is)^\s*(?:\x60{3}html\b|<!doctype\s+html\b|<html\b)""")
        private val dataUri = Regex("""(?i)data:[a-z0-9.+-]+/[a-z0-9.+-]+(?:;[a-z0-9=.-]+)*;base64,[A-Za-z0-9+/_=-]{32,}""")
        private val hiddenComment = Regex("""(?s)\{\{\s*//.*?(?:\}\}|\z)""")
        private val controlCharacters = Regex("""[\p{Cc}&&[^\t\r\n]]""")

        internal fun nativeOpenings(world: WorldEntity): List<CardOpening> =
            NativeWorldOpening.opening(world.description).takeIf(String::isNotBlank)
                ?.let { listOf(CardOpening("默认开场", it)) }.orEmpty()

        internal fun isImportedCard(instanceData: String): Boolean = runCatching {
            (Json.parseToJsonElement(instanceData) as? JsonObject)?.get("cardWorld") == JsonPrimitive(true)
        }.getOrDefault(false)

        /** Hide encoded attachments in the overview while preserving the card's stored scenario. */
        internal fun overviewText(scenario: String): String {
            val text = dataUri.replace(hiddenComment.replace(scenario, ""), "").replace(controlCharacters, "")
            val visible = mutableListOf<String>()
            val possiblyEncoded = mutableListOf<String>()
            fun flush() {
                val sum = possiblyEncoded.sumOf { it.trim().length }
                val hasEncodingCharacters = possiblyEncoded.any { line -> line.any { it in '0'..'9' || it in "+/=_-" } }
                if (sum < 160 || !hasEncodingCharacters) visible.addAll(possiblyEncoded)
                possiblyEncoded.clear()
            }
            for (line in text.lineSequence()) {
                val value = line.trim()
                if (value.length >= 28 && value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "+/=_-" }) {
                    possiblyEncoded += line
                } else {
                    flush()
                    visible += line
                }
            }
            flush()
            return visible.joinToString("\n").trim()
        }

        internal fun fallbackSetting(card: CharacterEntity) = ImportedWorldSetting(
            background = overviewText(card.scenario).ifBlank { overviewText(card.description) }.take(6000),
            rules = overviewText(card.systemPrompt.orEmpty()).take(4000),
        )

        internal fun summaryMaterial(card: CharacterEntity): JsonObject = buildJsonObject {
            put("name", card.name.take(120))
            put("description", overviewText(card.description).take(5000))
            put("scenario", overviewText(card.scenario).take(4000))
            put("opening", overviewText(card.firstMessage).take(2500))
            put("rules", overviewText(card.systemPrompt.orEmpty()).take(2000))
            val book = card.characterBook?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            val entries = when (val values = book?.get("entries")) {
                is JsonArray -> values.asSequence()
                is JsonObject -> values.values.asSequence()
                else -> emptySequence()
            }
            val excerpts = entries.mapNotNull { (it as? JsonObject)?.get("content") as? JsonPrimitive }
                .mapNotNull { it.contentOrNull }.map { overviewText(it).take(500) }.filter(String::isNotBlank).take(24)
            put("worldbook", JsonArray(excerpts.map(::JsonPrimitive).toList()))
        }

        internal fun openings(card: CharacterEntity): List<CardOpening> {
            val raw = card.sourceJson?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            val data = (raw?.get("data") as? JsonObject) ?: raw
            val alternates = (data?.get("alternate_greetings") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            return (listOf(card.firstMessage) + alternates).mapIndexedNotNull { index, value ->
                if (value.isBlank()) return@mapIndexedNotNull null
                val custom = index == 0 && LUANXUE_OPENING in value && alternates.any { it.isNotBlank() }
                val page = html.containsMatchIn(value)
                val label = when {
                    custom -> "打开专属开局页"
                    page -> if (index == 0) "默认开场 · HTML" else "备用开场 $index · HTML"
                    index == 0 -> "默认开场"
                    else -> "备用开场 $index"
                }
                CardOpening(label, value.replace(LUANXUE_OPENING, "").trim(), custom, page)
            }
        }

        internal fun renderOpening(source: String, user: String, character: String): String {
            val markup = html.containsMatchIn(source) || source.contains("<script", ignoreCase = true)
            return identity.replace(source) { match ->
                val value = if (match.groupValues[1].equals("user", true)) user else character
                if (markup) value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\"", "&quot;").replace("'", "&#39;") else value
            }
        }
    }
}
