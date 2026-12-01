package com.aitavern.world.domain.engine.worldstate

import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.domain.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.security.MessageDigest

/** Pure replay: replaced or edited messages cannot retain their former character state. */
object PeoplePanelProjector {
    const val MODULE_ID = "module_people_panel"
    const val TYPE = "PEOPLE_PANEL"
    const val DATA = "peoplePanelV1"
    const val STATUS = "peoplePanelStatus"
    val baseFields = listOf("姓名", "种族", "年龄", "当前衣物", "记忆", "关系网")
    private val json = Json
    fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    fun historyHashes(rows: List<MessageEntity>): Map<String, String> {
        var previous = ""
        return rows.filter { !it.isDeleted }.associate { row ->
            val origin = StoryProjector.metadata(row)["peopleOriginId"]?.jsonPrimitive?.contentOrNull ?: row.id
            previous = hash(json.encodeToString(listOf(previous, origin, row.role, row.content)))
            row.id to previous
        }
    }
    fun target(rows: List<MessageEntity>) = rows.lastOrNull { row -> row.role == "ASSISTANT" && !row.isDeleted &&
        StoryProjector.metadata(row)["generationStatus"]?.jsonPrimitive?.contentOrNull.let { it == null || it == "COMPLETED" } }

    fun parse(raw: String): PeoplePanelDelta {
        require(raw.length <= 100000) { "人物更新内容过长" }
        val trimmed = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return json.decodeFromString<PeoplePanelDelta>(trimmed).also(::validate)
    }
    fun validate(delta: PeoplePanelDelta) {
        require(delta.version == 1 && delta.people.size <= 20 && delta.nearby.size <= 30) { "人物更新版本或数量无效" }
        require(delta.location.length <= 200 && delta.storyTime.length <= 200) { "地点或剧情时间过长" }
        require(delta.people.map { it.id }.distinct().size == delta.people.size && delta.nearby.distinct().size == delta.nearby.size) { "人物标识重复" }
        delta.people.forEach { person ->
            require(person.id.matches(Regex("[a-z][a-z0-9_-]{0,63}"))) { "人物标识无效" }
            require(person.fields.size in 6..40 && person.fields.keys.containsAll(baseFields)) { "人物基础资料不完整" }
            require(person.fields["姓名"]!!.isNotBlank()) { "人物缺少姓名" }
            require(person.location.length <= 200) { "人物地点过长" }
            require(person.fields.all { (key, value) -> key.isNotBlank() && key.length <= 60 && value.length <= 4000 }) { "人物字段过长" }
            require(person.supplemented.all { it in person.fields }) { "补全标记引用了不存在的资料" }
        }
    }

    fun project(rows: List<MessageEntity>, settingsHash: String, edits: PeoplePanelEdits? = null): PeoplePanelState {
        val hashes = historyHashes(rows)
        val people = linkedMapOf<String, PersonPanel>()
        var nearby = emptyList<String>(); var location = ""; var storyTime = ""
        var accepted: String? = null
        for (row in rows.filter { !it.isDeleted && it.role == "ASSISTANT" }) {
            val payload = StoryProjector.metadata(row)[DATA] ?: continue
            val envelope = runCatching { json.decodeFromJsonElement<PeoplePanelEnvelope>(payload) }.getOrNull() ?: continue
            if (envelope.historyHash != hashes[row.id]) continue
            if (runCatching { validate(envelope.delta) }.isFailure) continue
            val next = people.toMutableMap()
            for (patch in envelope.delta.people) {
                val old = next[patch.id]
                next[patch.id] = PersonPanel(patch.id, (if (old?.settingsHash == envelope.settingsHash) old.fields else emptyMap()) + patch.fields,
                    patch.location.ifBlank { envelope.delta.location }, envelope.generatedAt, envelope.delta.storyTime,
                    old?.supplemented.orEmpty().minus(patch.fields.keys) + patch.supplemented, settingsHash = envelope.settingsHash)
            }
            if (envelope.delta.nearby.any { it !in next || it == "player" }) continue
            people.clear(); people.putAll(next)
            nearby = envelope.delta.nearby; location = envelope.delta.location; storyTime = envelope.delta.storyTime
            accepted = row.id.takeIf { envelope.settingsHash == settingsHash }
        }
        val savedEdits = edits ?: PeoplePanelEdits("")
        savedEdits.people.forEach { (id, edit) ->
            val person = people[id] ?: return@forEach
            if (savedEdits.settingsHash != person.settingsHash) return@forEach
            val fields = person.fields.toMutableMap()
            val applied = edit.fields.filterKeys { it in edit.locked || edit.updatedAt >= person.updatedAt }
            fields.putAll(applied)
            people[id] = person.copy(fields = fields, locked = if (savedEdits.settingsHash == settingsHash) edit.locked else emptySet(),
                supplemented = person.supplemented - applied.keys)
        }
        val target = target(rows)
        val metadata = target?.let(StoryProjector::metadata)
        val status = when {
            target == null -> "尚无可更新剧情"
            accepted == target.id -> "已更新"
            metadata?.get(STATUS)?.jsonPrimitive?.contentOrNull == "RUNNING" -> "正在更新"
            else -> "数据待更新"
        }
        return PeoplePanelState(people, nearby, location, storyTime, status,
            if (status == "已更新") null else metadata?.get("peoplePanelError")?.jsonPrimitive?.contentOrNull,
            settingsHash = settingsHash)
    }
}
