package com.aitavern.world.domain.engine.prompt

import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.PresetEntity
import com.aitavern.world.data.repository.AppOfficialPreset
import com.aitavern.world.data.repository.DuoPreset
import com.aitavern.world.domain.model.ChatMessage
import com.aitavern.world.domain.model.ConversationSettings
import com.aitavern.world.domain.model.MessageRole
import kotlinx.serialization.json.*
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** Values that the native chat can supply to the ST 1.19.0 macro surface. */
internal object MacroEnvironment {
    // ST emits empty strings for disabled Instruct settings or absent swipes.
    private val disabledHostValues = (
        "instructstorystringprefix instructstorystringsuffix instructuserprefix instructinput instructusersuffix " +
        "instructassistantprefix instructoutput instructassistantsuffix instructseparator instructsystemprefix instructsystemsuffix " +
        "instructfirstassistantprefix instructfirstoutputprefix instructlastassistantprefix instructlastoutputprefix " +
        "instructfirstuserprefix instructfirstinput instructlastuserprefix instructlastinput instructstop " +
        "instructuserfiller instructsysteminstructionprefix instructsystem instructsystemprompt chatstart exampleseparator chatseparator " +
        "lastswipeid currentswipeid"
    ).split(' ').associateWith { "" }

    val supportedNames = (
        "user char charname group groupnotmuted charifnotgroup notchar persona description chardescription " +
        "personality charpersonality scenario charscenario charprompt charinstruction chardepthprompt " +
        "charcreatornotes creatornotes charversion char_version version mesexamples mesexamplesraw " +
        "lastmessage lastmessageid lastusermessage lastcharmessage firstincludedmessageid firstdisplayedmessageid allchatrange " +
        "time date weekday isotime isodate datetimeformat idleduration idle_duration timediff maxprompt maxprompttokens maxcontext maxcontexttokens maxresponse maxresponsetokens " +
        "model ismobile lastgenerationtype systemprompt defaultsystemprompt authorsnote charauthorsnote defaultauthorsnote original input"
    ).split(' ').toSet() + disabledHostValues.keys

    fun characterFields(character: CharacterEntity?): Map<String, String> {
        val card = cardData(character)
        val extensions = card["extensions"] as? JsonObject
        val description = character?.description.orEmpty()
        val personality = character?.personality.orEmpty()
        val scenario = character?.scenario.orEmpty()
        val examples = character?.exampleDialogue.orEmpty()
        val notes = card.string("creator_notes")
        val version = card.string("character_version")
        val depthPrompt = (extensions?.get("depth_prompt") as? JsonObject)?.string("prompt").orEmpty()
        return mapOf(
            "char" to (character?.name ?: "Character"),
            "charname" to (character?.name ?: "Character"),
            "description" to description, "chardescription" to description,
            "personality" to personality, "charpersonality" to personality,
            "scenario" to scenario, "charscenario" to scenario,
            "charprompt" to character?.systemPrompt.orEmpty(),
            "charinstruction" to card.string("post_history_instructions"),
            "chardepthprompt" to depthPrompt, "charauthorsnote" to "",
            "charcreatornotes" to notes, "creatornotes" to notes,
            "charversion" to version, "version" to version, "char_version" to version,
            "mesexamples" to examples, "mesexamplesraw" to examples,
            "firstmessage" to character?.firstMessage.orEmpty(), "exampledialogue" to examples,
        )
    }

    fun session(
        preset: PresetEntity,
        settings: ConversationSettings,
        characters: List<CharacterEntity>,
        history: List<ChatMessage>,
        input: String,
        lastUser: String,
        branchId: String,
        locals: Map<String, String>,
        globals: Map<String, String> = emptyMap(),
        generation: String = "normal",
        selectedCharacter: CharacterEntity? = characters.firstOrNull(),
        model: String = preset.model.orEmpty(),
        firstIncludedMessageId: String? = null,
        messageVariables: JsonObject? = null,
    ): PresetMacroSession {
        val now = ZonedDateTime.now()
        val card = cardData(selectedCharacter)
        val greeting = listOf(selectedCharacter?.firstMessage.orEmpty()) +
            (card["alternate_greetings"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }
        val chat = history.filter { !it.isDeleted && (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) }
        val lastUserRow = chat.dropLast(1).lastOrNull { it.role == MessageRole.USER }
        val lastId = chat.lastIndex
        val group = characters.joinToString(", ") { it.name }.ifEmpty { selectedCharacter?.name ?: "Character" }
        val note = settings.authorsNote ?: preset.authorsNote.orEmpty()
        val defaultPrompt = preset.systemPromptTemplate.orEmpty()
        val idleDuration = lastUserRow?.let {
            MacroTime.humanize(Duration.between(Instant.ofEpochMilli(it.createdAt), now.toInstant()))
        } ?: "just now"
        val promptTokens = (preset.totalTokenBudget - preset.maxTokens).coerceAtLeast(0).toString()
        val env = disabledHostValues + characterFields(selectedCharacter) + mapOf(
            "user" to settings.userName, "persona" to settings.persona,
            "group" to group, "groupnotmuted" to group,
            "charifnotgroup" to if (characters.size > 1) "" else group,
            "notchar" to (listOf(settings.userName) + characters.filter { it.id != selectedCharacter?.id }.map { it.name }).joinToString(", "),
            "input" to input,
            "lastmessage" to chat.lastOrNull()?.content.orEmpty(),
            "lastmessageid" to if (lastId >= 0) lastId.toString() else "",
            "lastcharmessage" to chat.lastOrNull { it.role == MessageRole.ASSISTANT }?.content.orEmpty(),
            "firstincludedmessageid" to chat.indexOfFirst { it.id == firstIncludedMessageId }.takeIf { it >= 0 }?.toString().orEmpty(),
            "firstdisplayedmessageid" to if (lastId >= 0) "0" else "",
            "allchatrange" to if (lastId >= 0) "0-$lastId" else "",
            "idleduration" to idleDuration, "idle_duration" to idleDuration,
            "ismobile" to "true", "model" to model,
            "lastgenerationtype" to generation,
            "maxprompt" to promptTokens, "maxprompttokens" to promptTokens,
            "maxcontext" to preset.totalTokenBudget.toString(), "maxresponse" to preset.maxTokens.toString(),
            "maxcontexttokens" to preset.totalTokenBudget.toString(),
            "maxresponsetokens" to preset.maxTokens.toString(),
            "systemprompt" to defaultPrompt, "defaultsystemprompt" to defaultPrompt, "original" to "",
            "authorsnote" to note, "defaultauthorsnote" to preset.authorsNote.orEmpty(),
        )
        return PresetMacroSession(lastUser, initialValues = locals, environment = env,
            branchId = branchId, initialGlobals = globals, now = now, greetings = greeting,
            messageVariables = messageVariables,
            keepBuiltInLiterals = preset.isBuiltIn && (preset.id == DuoPreset.ID || preset.id == AppOfficialPreset.ID))
    }

    private fun cardData(character: CharacterEntity?): JsonObject {
        val root = character?.sourceJson?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            ?: return JsonObject(emptyMap())
        return root["data"] as? JsonObject ?: root
    }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
