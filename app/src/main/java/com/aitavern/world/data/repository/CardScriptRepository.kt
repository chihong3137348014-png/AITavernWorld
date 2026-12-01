package com.aitavern.world.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.WorldbookDocumentEntity
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.domain.engine.ai.AIEngine
import com.aitavern.world.domain.engine.ai.AIProviderException
import com.aitavern.world.domain.engine.chat.ChatEngine
import com.aitavern.world.domain.model.AIRequest
import com.aitavern.world.domain.model.PromptMessage
import com.aitavern.world.domain.model.PromptRole
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class CardScriptTarget(val worldId: String, val branchId: String, val messageId: String, val userName: String)
internal data class RubyChange(val worldId: String, val branchId: String, val detail: JsonObject)

@Singleton
class CardScriptRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val cardBooks: CardWorldBookRepository,
    private val library: WorldbookLibraryRepository,
    private val ai: AIEngine,
    private val chat: ChatEngine,
) {
    private val gameState = context.getSharedPreferences("card-script-state", Context.MODE_PRIVATE)
    private val _rubyChanges = MutableSharedFlow<RubyChange>(extraBufferCapacity = 16)
    internal val rubyChanges = _rubyChanges.asSharedFlow()
    private val rubyAnalysis = Mutex()

    private suspend fun activeCards(worldId: String) = db.worldCharacterDao().getByWorld(worldId)
        .filter { it.isActive }.mapNotNull { db.characterDao().getById(it.characterId) }

    private fun helperConfig(source: String?): JsonObject? {
        val raw = parseObject(source) ?: return null
        val body = raw["data"] as? JsonObject ?: raw
        return when (val config = (body["extensions"] as? JsonObject)?.get("tavern_helper")) {
            is JsonObject -> config
            is JsonArray -> JsonObject(config.mapNotNull { entry ->
                val pair = entry as? JsonArray
                val name = (pair?.firstOrNull() as? JsonPrimitive)?.contentOrNull
                if (pair != null && pair.size == 2 && name != null) name to pair[1] else null
            }.toMap())
            else -> null
        }
    }

    suspend fun hasScripts(worldId: String) = withContext(Dispatchers.IO) {
        activeCards(worldId).any { enabledScripts(helperConfig(it.sourceJson)?.get("scripts"), 0).isNotEmpty() }
    }

    fun observeMessages(branchId: String) = db.messageDao().observeByBranch(branchId)

    suspend fun open(target: CardScriptTarget, html: String, templates: List<String>, loadScripts: Boolean = true): JsonObject = withContext(Dispatchers.IO) {
        validateTarget(target)
        val opening = if (target.messageId.isBlank()) null else
            (parseObject(message(target).metadata)?.get("cardOpening") as? JsonPrimitive)?.intOrNull
        cardBooks.ensureWorld(target.worldId)
        val cards = activeCards(target.worldId)
        val timeline = timeline(target)
        val documents = books(target)
        val bookNames = documents.map { it.name }.distinct()
        val ownBook = documents.firstOrNull { CardWorldBookRepository.isCardBook(it.id) }?.name
        val helpers = cards.mapNotNull { helperConfig(it.sourceJson) }
        var scriptBudget = 3 * 1024 * 1024
        val enabled = cards.map { card -> card to enabledScripts(helperConfig(card.sourceJson)?.get("scripts"), 0) }
        val scripts = if (!loadScripts) emptyList() else enabled.flatMap { (card, descriptors) ->
            descriptors.mapIndexed { index, script ->
                val key = "${card.id}:${script.text("id").ifBlank { index.toString() }}"
                val initial = script["data"] as? JsonObject ?: JsonObject(emptyMap())
                val saved = parseObject(gameState.getString(scriptKey(target, key), null)) ?: initial
                JsonObject(script + mapOf("key" to JsonPrimitive(key), "data" to saved))
            }
        }.distinct().filter { script ->
            val length = script.text("code").length
            if (length > scriptBudget) false else { scriptBudget -= length; true }
        }
        buildJsonObject {
            put("html", html)
            val fromOpening = if (opening == null) emptyList() else cards.take(1).flatMap { card ->
                CardWorldRepository.openings(card).map { CardWorldRepository.renderOpening(it.source, target.userName, card.name) }
            }
            var approvalBudget = 1536 * 1024
            put("templates", buildJsonArray {
                (fromOpening + templates).distinct().forEach { template ->
                    if (template.length <= approvalBudget) {
                        add(template)
                        approvalBudget -= template.length
                    }
                }
            })
            timeline.forEach { (key, value) -> put(key, value) }
            put("standalone", target.messageId.isBlank())
            put("mvuExpected", enabled.any { (_, descriptors) -> descriptors.any { script ->
                val code = script.text("code")
                "registerMvuSchema" in code || "mvu_zod.js" in code || "MagVarUpdate" in code
            } })
            put("branch", target.branchId)
            put("user", target.userName)
            put("character", cards.firstOrNull()?.name.orEmpty())
            put("chatVars", readState(target, "chat"))
            put("storage", readState(target, "storage"))
            put("cardVars", helpers.firstOrNull()?.get("variables") as? JsonObject ?: JsonObject(emptyMap()))
            put("books", buildJsonArray { bookNames.forEach { add(it) } })
            put("primaryBook", ownBook?.let(::JsonPrimitive) ?: JsonNull)
            put("chatBook", documents.firstOrNull { it.id == rubyBookId(target.branchId) }?.name?.let(::JsonPrimitive) ?: JsonNull)
            put("scripts", buildJsonArray { scripts.take(48).forEach { add(it) } })
        }
    }

    suspend fun timeline(target: CardScriptTarget): JsonObject = withContext(Dispatchers.IO) {
        val characters = activeCards(target.worldId)
        val messages = db.messageDao().getByBranch(target.branchId).filter { it.role in chatRoles }
        val selected = messages.indexOfFirst { it.id == target.messageId }
        var remaining = 384 * 1024
        val vars = mutableMapOf<String, JsonElement>()
        val rows = messages.withIndex().reversed().mapNotNull { (index, row) ->
            if (remaining <= 0 && index != selected) return@mapNotNull null
            val content = row.content.take(minOf(remaining.coerceAtLeast(16_000), 128 * 1024))
            remaining -= content.length + 48
            val data = parseObject(row.metadata)?.get(MESSAGE_STATE) as? JsonObject ?: JsonObject(emptyMap())
            vars[index.toString()] = data
            buildJsonObject {
                put("nativeId", row.id)
                put("message_id", index)
                put("message", content)
                put("role", if (row.role == "USER") "user" else "assistant")
                put("is_hidden", false)
                put("extra", parseObject(row.metadata)?.get(MESSAGE_EXTRA) as? JsonObject ?: JsonObject(emptyMap()))
                put("name", if (row.role == "USER") target.userName else
                    characters.firstOrNull { it.id == row.characterId }?.name ?: characters.firstOrNull()?.name.orEmpty())
            }
        }.reversed()
        buildJsonObject {
            put("current", if (target.messageId.isBlank()) messages.lastIndex else selected)
            put("last", messages.lastIndex)
            put("messages", JsonArray(rows))
            put("messageVars", JsonObject(vars))
        }
    }

    suspend fun request(target: CardScriptTarget, method: String, args: JsonObject): JsonElement {
        validateTarget(target)
        return when (method) {
            "patchMessages" -> db.withTransaction {
                val changes = args["messages"] as? JsonArray ?: error("没有有效的消息修改")
                require(changes.size <= 64) { "一次最多修改 64 条消息" }
                for (element in changes) {
                    val change = element as? JsonObject ?: error("消息修改必须是对象")
                    val row = db.messageDao().getById(change.text("id"))
                        ?.takeIf { it.worldId == target.worldId && it.branchId == target.branchId && !it.isDeleted && it.role in chatRoles }
                        ?: error("要修改的消息已离开当前分支")
                    val text = (change["message"] as? JsonPrimitive)?.contentOrNull
                    if (text != null && text != row.content) {
                        require(text.length <= MAX_STATE) { "消息正文超过大小限制" }
                        chat.editMessage(row.id, text)
                    }
                    val data = change["data"] as? JsonObject
                    val extra = change["extra"] as? JsonObject
                    if (data != null || extra != null) {
                        require((data?.toString()?.length ?: 0) + (extra?.toString()?.length ?: 0) <= MAX_STATE) { "消息变量超过大小限制" }
                        val updated = requireNotNull(db.messageDao().getById(row.id))
                        val metadata = parseObject(updated.metadata).orEmpty().toMutableMap()
                        if (data != null) metadata[MESSAGE_STATE] = data
                        if (extra != null) metadata[MESSAGE_EXTRA] = extra
                        db.messageDao().update(updated.copy(metadata = JsonObject(metadata).toString()))
                    }
                }
                JsonNull
            }
            "variables" -> {
                val value = args["value"] as? JsonObject ?: error("脚本变量必须是对象")
                require(value.toString().length <= MAX_STATE) { "脚本变量超过大小限制" }
                val type = args.text("type")
                when (type) {
                    "chat", "storage" -> withContext(Dispatchers.IO) {
                        check(gameState.edit().putString(stateKey(target, type), value.toString()).commit()) { "脚本变量保存失败" }
                    }
                    "script" -> withContext(Dispatchers.IO) {
                        val key = args.text("scriptKey")
                        require(target.messageId.isBlank() && activeCards(target.worldId).any { card ->
                            enabledScripts(helperConfig(card.sourceJson)?.get("scripts"), 0).withIndex().any { (i, script) ->
                                key == "${card.id}:${script.text("id").ifBlank { i.toString() }}"
                            }
                        }) { "这个脚本不属于当前角色卡" }
                        check(gameState.edit().putString(scriptKey(target, key), value.toString()).commit()) { "脚本变量保存失败" }
                    }
                    "message" -> db.withTransaction {
                        val id = (args["index"] as? JsonPrimitive)?.intOrNull ?: error("未指定消息")
                        val row = db.messageDao().getByBranch(target.branchId).filter { it.role in chatRoles }
                            .getOrNull(id) ?: error("消息已不存在")
                        val metadata = parseObject(row.metadata).orEmpty()
                        db.messageDao().update(row.copy(metadata = JsonObject(metadata + (MESSAGE_STATE to value)).toString()))
                    }
                    else -> error("此页面不能保存 $type 变量")
                }
                JsonNull
            }
            "book" -> db.withTransaction {
                val book = books(target).firstOrNull { it.name == args.text("name") } ?: error("当前世界找不到这份世界书")
                JsonArray(entriesByUid(book).map { (uid, entry) ->
                    buildJsonObject {
                        put("uid", uid)
                        put("name", entry.name)
                        put("enabled", entry.isEnabled)
                        put("content", entry.content)
                        put("strategy", buildJsonObject {
                            put("type", if (entry.isConstant) "constant" else "selective")
                            put("keys", Json.parseToJsonElement(entry.keys))
                            put("keys_secondary", buildJsonObject {
                                put("keys", Json.parseToJsonElement(entry.secondaryKeys ?: "[]"))
                                put("logic", secondaryLogic.getOrElse(entry.selectiveLogic) { "and_any" })
                            })
                            put("scan_depth", entry.scanDepth)
                        })
                    }
                })
            }
            "mvuInitialEntries" -> db.withTransaction {
                val book = books(target).firstOrNull { CardWorldBookRepository.isCardBook(it.id) }
                JsonArray((if (book == null) emptyMap() else entriesByUid(book)).values
                    .filter { it.name.contains("[InitVar]", ignoreCase = true) }
                    .take(16).map { JsonPrimitive(it.content) })
            }
            "updateBook" -> db.withTransaction {
                val book = ownBook(target, args.text("name"))
                val existing = entriesByUid(book)
                val edits = args["entries"] as? JsonArray ?: error("世界书修改格式错误")
                for (element in edits) {
                    val edit = element as? JsonObject ?: error("世界书条目格式错误")
                    val uid = (edit["uid"] as? JsonPrimitive)?.intOrNull ?: error("世界书缺少条目编号")
                    val row = existing[uid] ?: error("世界书条目已不存在")
                    require(edit.text("content").length <= MAX_STATE) { "世界书条目过长" }
                    val updated = row.copy(name = edit.text("name"), content = edit.text("content"),
                        isEnabled = (edit["enabled"] as? JsonPrimitive)?.booleanOrNull ?: row.isEnabled)
                    saveEdit(row, updated)
                }
                JsonNull
            }
            "setBookField" -> db.withTransaction {
                val book = ownBook(target, args.text("name"))
                val uid = (args["uid"] as? JsonPrimitive)?.intOrNull ?: error("世界书条目编号无效")
                val entry = entriesByUid(book)[uid] ?: error("找不到世界书条目 $uid")
                val value = args.text("value")
                val updated = when (args.text("field")) {
                    "disable" -> entry.copy(isEnabled = value != "true" && value != "1")
                    "constant" -> entry.copy(isConstant = value == "true" || value == "1")
                    "content" -> entry.copy(content = value)
                    "comment" -> entry.copy(name = value)
                    "order" -> entry.copy(priority = value.toIntOrNull() ?: error("世界书顺序必须是整数"))
                    else -> error("当前版本无法处理这种世界书字段")
                }
                saveEdit(entry, updated)
                JsonNull
            }
            "rubyRead" -> readRubyBook(target, args)
            "rubyWrite" -> {
                val key = args.text("key").trim()
                require(key.isNotBlank() && key.length <= 160) { "世界书条目关键词无效" }
                val result = db.withTransaction {
                    val requested = args.text("book")
                    val book = if (requested.isBlank() || requested == "chat") ensureRubyBook(target)
                        else if (requested == "char") ownBook(target)
                        else if (requested == rubyBook(target)?.name) requireNotNull(rubyBook(target))
                        else ownBook(target, requested)
                    val position = rubyPosition((args["position"] as? JsonPrimitive)?.intOrNull)
                    writeBookEntry(book, key, args.text("content"), (args["constant"] as? JsonPrimitive)?.booleanOrNull,
                        (args["order"] as? JsonPrimitive)?.intOrNull ?: 100, position,
                        (args["depth"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 100) ?: 4,
                        args.text("comment").takeIf(String::isNotBlank), args.text("keys").takeIf(String::isNotBlank),
                        (args["disable"] as? JsonPrimitive)?.booleanOrNull)
                }
                publishRubyChange(target, result, "write")
                result
            }
            else -> error("当前版本无法处理这个卡片动作")
        }
    }

    suspend fun generate(target: CardScriptTarget, raw: Boolean, config: JsonObject): String {
        message(target)
        val custom = (config["ordered_prompts"] as? JsonArray).orEmpty().mapNotNull { item ->
            val message = item as? JsonObject ?: return@mapNotNull null
            val role = when (message.text("role")) {
                "system" -> PromptRole.SYSTEM
                "assistant" -> PromptRole.ASSISTANT
                "user" -> PromptRole.USER
                else -> error("卡片生成使用了当前版本无法识别的消息角色")
            }
            PromptMessage(role, message.text("content"))
        }
        val userInput = config.text("user_input")
        val history = if (raw) emptyList() else db.messageDao().getLatest(target.branchId, 24).asReversed()
            .filter { it.role in chatRoles }.map {
                PromptMessage(if (it.role == "USER") PromptRole.USER else PromptRole.ASSISTANT, it.content)
            }
        val prompts = history + custom + listOfNotNull(userInput.takeIf(String::isNotBlank)?.let { PromptMessage(PromptRole.USER, it) })
        require(prompts.isNotEmpty() && prompts.sumOf { it.content.length } <= 500_000) { "生成内容为空或超过长度限制" }
        return ai.generateBlocking(AIRequest(prompts, "", "", stream = false)).content
    }

    suspend fun runRubyTasks(target: CardScriptTarget, command: JsonObject): JsonObject {
        check(rubyAnalysis.tryLock()) { "已有 RUBY 分析任务正在执行" }
        try {
            return runSelectedTasks(target, command)
        } finally {
            rubyAnalysis.unlock()
        }
    }

    private suspend fun runSelectedTasks(target: CardScriptTarget, command: JsonObject): JsonObject {
        message(target)
        val book = ownBook(target)
        val source = db.worldCharacterDao().getByWorld(target.worldId).firstOrNull { it.isActive &&
            STCharacterBookConverter.bindingSettings(it)?.get(STCharacterBookConverter.EDITABLE_BOOK_BINDING) == JsonPrimitive(book.id) }
            ?.let { db.characterDao().getById(it.characterId) }?.sourceJson
        val root = parseObject(source).orEmpty()
        val body = root["data"] as? JsonObject ?: JsonObject(root)
        val config = ((body["extensions"] as? JsonObject)?.get("RubyAnalyzer") as? JsonObject)
            ?: error("卡片没有附带 Ruby 的分析任务配置")
        val presets = (config["presets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val preset = presets.firstOrNull { it.text("id") == config.text("activePresetId") } ?: presets.firstOrNull()
            ?: config.takeIf { it["tasks"] is JsonArray }
            ?: error("卡片没有附带 Ruby 的分析方案")
        val tasks = (preset["tasks"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .filter { it["enabled"] != JsonPrimitive(false) }
        val specs = command.text("task").split(',').map(String::trim).filter(String::isNotBlank).distinct()
        val selected = if ((command["all"] as? JsonPrimitive)?.booleanOrNull == true) tasks else specs.map { spec ->
            tasks.firstOrNull { task ->
                listOf("id", "displayName", "name", "promptKey", "outputKey").any { task.text(it).equals(spec, true) } ||
                    (task["keywordScanKeywords"] as? JsonArray).orEmpty().any { it == JsonPrimitive(spec) }
            } ?: error("找不到已启用的 RUBY 任务「$spec」")
        }.distinct()
        require(selected.isNotEmpty()) { "卡片没有指定可运行的分析任务" }
        val results = mutableListOf<JsonObject>()
        for (task in selected) {
            val name = task.text("displayName").ifBlank { task.text("promptKey") }
            val key = task.text("outputKey")
            val failure = try {
                runRubyTask(target, book, preset, task, name)
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AIProviderException) {
                if (error.code == "NO_PROVIDER") throw error
                "模型调用失败"
            } catch (error: Exception) {
                error.message?.take(160) ?: "分析任务失败"
            }
            results += buildJsonObject {
                put("name", name); put("outputKey", key); put("ok", failure == null)
                if (failure != null) put("reason", failure)
            }
        }
        val succeeded = results.count { it["ok"] == JsonPrimitive(true) }
        return buildJsonObject {
            put("ok", succeeded == selected.size); put("completed", succeeded); put("failed", selected.size - succeeded)
            put("summary", "RUBY 分析完成（$succeeded/${selected.size} 成功）")
            put("tasks", JsonArray(results))
        }
    }

    private suspend fun runRubyTask(target: CardScriptTarget, book: WorldbookDocumentEntity, preset: JsonObject,
        task: JsonObject, name: String) {
        val entries = library.entries(book)
        fun find(key: String): WorldbookEntryEntity? = entries.firstOrNull { hasKey(it, key) }
        val instructions = find(task.text("promptKey"))?.content?.takeIf(String::isNotBlank)
            ?: error("找不到分析任务的提示词条目")
        val refs = (task["useReferences"] as? JsonArray).orEmpty().toSet()
        val referenceText = (preset["referencePool"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .filter { it["varName"] in refs }.mapNotNull { find(it.text("entryKey"))?.content }
        val outputKey = task.text("outputKey")
        require(outputKey.isNotBlank()) { "分析任务没有指定结果条目" }
        val priorResults = (task["useOutputs"] as? JsonArray).orEmpty().toSet()
        val previous = rubyBook(target)?.let { library.entries(it) }.orEmpty()
        val preceding = (preset["tasks"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .filter { it["outputVarName"] in priorResults }.mapNotNull { task ->
                val key = task.text("outputKey")
                (previous.firstOrNull { hasKey(it, key) } ?: find(key))?.content
            }
        val prompt = (listOf(instructions) + referenceText + preceding).joinToString("\n\n")
        val result = generate(target, false, buildJsonObject {
            put("ordered_prompts", buildJsonArray { add(buildJsonObject { put("role", "user"); put("content", prompt) }) })
        })
        val edited = db.withTransaction {
            message(target)
            writeBookEntry(ensureRubyBook(target), outputKey, result, task["outputConstant"] == JsonPrimitive(true),
                (task["order"] as? JsonPrimitive)?.intOrNull ?: 100,
                rubyPosition((task["position"] as? JsonPrimitive)?.intOrNull),
                depth = (task["depth"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 100) ?: 4,
                disabled = (task["outputDisable"] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.intOrNull?.let { n -> n != 0 } })
        }
        publishRubyChange(target, edited, "run", name)
    }

    private suspend fun readRubyBook(target: CardScriptTarget, args: JsonObject): JsonArray = db.withTransaction {
        val requested = args.text("book")
        val targetBook = when (requested) {
            "", "chat" -> rubyBook(target)
            "char" -> runCatching { ownBook(target) }.getOrNull()
            else -> books(target).firstOrNull { it.name == requested }
        }
        val term = args.text("key").trim()
        val all = args.text("all") == "true"
        suspend fun matching(book: WorldbookDocumentEntity?): List<JsonObject> {
            if (book == null) return emptyList()
            val entries = entriesByUid(book)
            val matches = if (term.isBlank()) {
                if (all) entries.entries.toList() else emptyList()
            } else {
                val exact = entries.entries.filter { hasKey(it.value, term) }
                exact.ifEmpty { entries.entries.filter { it.value.name.contains(term, true) ||
                    keys(it.value).any { key -> key.contains(term, true) } } }
            }
            return (if (all) matches else matches.take(1)).map { (uid, row) ->
                buildJsonObject {
                    put("uid", uid); put("book", book.name); put("comment", row.name); put("content", row.content)
                    put("keys", Json.encodeToJsonElement(keys(row)))
                    put("disabled", !row.isEnabled); put("constant", row.isConstant)
                }
            }
        }
        val rows = matching(targetBook)
        val oldRpc = args["legacy"] == JsonPrimitive(true) && requested == "chat"
        JsonArray(if (rows.isEmpty() && (requested.isBlank() || oldRpc) && term.isNotBlank())
            matching(runCatching { ownBook(target) }.getOrNull()) else rows)
    }

    private suspend fun rubyBook(target: CardScriptTarget) = db.worldbookDocumentDao().getById(rubyBookId(target.branchId))
        ?.takeIf { it.worldId == target.worldId }

    private suspend fun ensureRubyBook(target: CardScriptTarget): WorldbookDocumentEntity {
        rubyBook(target)?.let { return it }
        val branch = requireNotNull(db.chatBranchDao().getById(target.branchId)) { "剧情分支已不存在" }
        require(branch.worldId == target.worldId) { "剧情分支归属错误" }
        val name = "RUBY · ${branch.name}"
        return WorldbookDocumentEntity(rubyBookId(branch.id), target.worldId, name,
            buildJsonObject { put("name", name); put("entries", JsonObject(emptyMap())) }.toString(),
            "[]", System.currentTimeMillis()).also { db.worldbookDocumentDao().insert(it) }
    }

    private suspend fun publishRubyChange(target: CardScriptTarget, result: JsonObject, source: String, task: String? = null) {
        _rubyChanges.emit(RubyChange(target.worldId, target.branchId, buildJsonObject {
            result.forEach { (key, value) -> put(key, value) }
            put("keys", buildJsonArray { add(result.getValue("key")) })
            put("source", source)
            if (task != null) put("taskName", task)
        }))
    }

    private suspend fun saveEdit(before: WorldbookEntryEntity, after: WorldbookEntryEntity) {
        require(after.content.length <= MAX_STATE) { "世界书条目过长" }
        if (before == after) return
        db.worldbookEntryDao().update(after.copy(updatedAt = System.currentTimeMillis()))
        db.worldbookActivationDao().getByEntry(before.id).forEach { db.worldbookActivationDao().delete(it) }
    }

    private suspend fun writeBookEntry(book: WorldbookDocumentEntity, key: String, content: String, constant: Boolean?,
        order: Int, position: String, depth: Int = 4, comment: String? = null, extraKeys: String? = null,
        disabled: Boolean? = null): JsonObject {
        require(content.length <= MAX_STATE) { "世界书条目过长" }
        val rows = entriesByUid(book)
        val old = rows.entries.firstOrNull { hasKey(it.value, key) }
        val providedKeys = extraKeys?.split(',')?.map(String::trim)?.filter(String::isNotBlank)?.distinct()
        val uid = old?.key ?: (rows.keys.maxOrNull() ?: -1) + 1
        if (old != null) {
            val row = old.value
            val updated = row.copy(content = content, name = comment ?: row.name,
                keys = providedKeys?.let { Json.encodeToString(it) } ?: row.keys,
                isConstant = constant ?: row.isConstant, isEnabled = disabled?.not() ?: row.isEnabled)
            saveEdit(row, updated)
        } else {
            val row = WorldbookEntryEntity(UUID.randomUUID().toString(), book.worldId, comment ?: key, content,
                Json.encodeToString(providedKeys ?: listOf(key)), isConstant = constant == true,
                insertionPosition = position, priority = order, depth = depth, preventRecursion = true, excludeRecursion = true,
                isEnabled = disabled != true,
                metadata = buildJsonObject {
                    put("st_entry_key", uid.toString())
                    put(STCharacterBookConverter.EDITABLE_BOOK_ENTRY, book.id)
                }.toString(), createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
            db.worldbookEntryDao().insert(row)
            db.worldbookDocumentDao().insert(book.copy(entryIds = Json.encodeToString(rows.values.map { it.id } + row.id),
                updatedAt = System.currentTimeMillis()))
        }
        return buildJsonObject {
            put("ok", true); put("book", book.name); put("key", key); put("uid", uid)
            put("created", old == null)
            put("branchBook", isRubyBook(book.id))
        }
    }

    private fun keys(entry: WorldbookEntryEntity): List<String> =
        runCatching { Json.decodeFromString<List<String>>(entry.keys) }.getOrDefault(emptyList())

    private fun hasKey(entry: WorldbookEntryEntity, key: String): Boolean =
        key.isNotBlank() && (entry.name.equals(key, true) || keys(entry).any { it.equals(key, true) })

    private suspend fun entriesByUid(book: WorldbookDocumentEntity): Map<Int, WorldbookEntryEntity> {
        val result = linkedMapOf<Int, WorldbookEntryEntity>()
        val rows = library.entries(book)
        val fallback = rows.filterNot {
            val metadata = parseObject(it.metadata).orEmpty()
            val original = metadata["st_card_original_entry"] as? JsonObject
            val uid = (original?.get("id") as? JsonPrimitive)?.intOrNull
                ?: (metadata["st_entry_key"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
            uid != null && uid >= 0 && result.putIfAbsent(uid, it) == null
        }
        var next = 0
        for (row in fallback) {
            while (result.containsKey(next)) next++
            result[next++] = row
        }
        return result
    }

    private suspend fun validateTarget(target: CardScriptTarget) {
        require(db.chatBranchDao().getById(target.branchId)?.worldId == target.worldId) { "这段剧情已关闭或删除" }
        if (target.messageId.isNotBlank()) message(target)
    }

    private suspend fun message(target: CardScriptTarget) = requireNotNull(
        if (target.messageId.isBlank()) db.messageDao().getByBranch(target.branchId).lastOrNull {
            it.role in chatRoles && it.worldId == target.worldId
        } else db.messageDao().getById(target.messageId)
            ?.takeIf { !it.isDeleted && it.worldId == target.worldId && it.branchId == target.branchId }
    ) { "这段剧情还没有可操作的消息" }

    private suspend fun books(target: CardScriptTarget): List<WorldbookDocumentEntity> {
        val active = STCharacterBookConverter.activeEditableBooks(db.worldCharacterDao().getByWorld(target.worldId))
        return db.worldbookDocumentDao().getByWorld(target.worldId)
            .filter {
                when {
                    isRubyBook(it.id) -> it.id == rubyBookId(target.branchId)
                    CardWorldBookRepository.isCardBook(it.id) -> it.id in active
                    else -> true
                }
            }
    }

    private suspend fun ownBook(target: CardScriptTarget, name: String = "") =
        books(target).firstOrNull { CardWorldBookRepository.isCardBook(it.id) && (name.isBlank() || it.name == name) }
            ?: error("脚本只能修改当前世界的随卡世界书")

    private fun readState(target: CardScriptTarget, section: String) =
        parseObject(gameState.getString(stateKey(target, section), null)) ?: JsonObject(emptyMap())

    private fun stateKey(target: CardScriptTarget, section: String) = "${target.worldId}:${target.branchId}:$section"

    private fun scriptKey(target: CardScriptTarget, key: String) = "${target.worldId}:script:$key"

    private fun enabledScripts(value: JsonElement?, depth: Int): List<JsonObject> {
        if (depth > 8) return emptyList()
        return when (value) {
            is JsonArray -> value.flatMap { enabledScripts(it, depth + 1) }
            is JsonObject -> {
                if ((value["enabled"] as? JsonPrimitive)?.booleanOrNull == false) emptyList()
                else {
                    val script = value.text("content").trim()
                    if (script.isNotBlank() && script.length <= 1024 * 1024) {
                        val unfenced = if (script.startsWith("```") && script.endsWith("```"))
                            script.substringAfter('\n').dropLast(3) else script
                        val button = value["button"] as? JsonObject
                        listOf(buildJsonObject {
                            put("code", unfenced)
                            put("id", value.text("id").take(256))
                            put("name", value.text("name").take(256))
                            put("info", value.text("info").take(2048))
                            (value["data"] as? JsonObject)?.takeIf { it.toString().length <= MAX_STATE }?.let { put("data", it) }
                            put("buttonsEnabled", button?.get("enabled") != JsonPrimitive(false))
                            put("buttons", buildJsonArray {
                                for (item in (button?.get("buttons") as? JsonArray).orEmpty().take(48)) {
                                    val row = item as? JsonObject ?: continue
                                    val name = row.text("name")
                                    if (name.isNotBlank() && name.length <= 120) add(buildJsonObject {
                                        put("name", name)
                                        put("visible", row["visible"] != JsonPrimitive(false))
                                    })
                                }
                            })
                        })
                    } else enabledScripts(value["scripts"] ?: value["children"], depth + 1)
                }
            }
            else -> emptyList()
        }
    }

    companion object {
        private const val RUBY_BOOK_PREFIX = "ruby-branch-book-"
        internal fun rubyBookId(branchId: String) = RUBY_BOOK_PREFIX + branchId
        internal fun isRubyBook(id: String) = id.startsWith(RUBY_BOOK_PREFIX)
        private fun rubyPosition(position: Int?) = when (position) {
            0 -> "BEFORE_CHAR"
            1 -> "AFTER_CHAR"
            2 -> "BEFORE_NOTE"
            3 -> "AFTER_NOTE"
            else -> "AT_DEPTH"
        }
        private const val MAX_STATE = 256 * 1024
        internal const val MESSAGE_STATE = "cardScriptVariables"
        private const val MESSAGE_EXTRA = "cardScriptExtra"
        private val chatRoles = setOf("USER", "ASSISTANT")
        private val secondaryLogic = listOf("and_any", "and_all", "not_all", "not_any")
        private fun parseObject(value: String?): JsonObject? = value?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
