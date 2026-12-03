package com.aitavern.world.domain.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal const val LEGACY_PROMPT_ENTRIES = "xingmeng_prompt_entries"

internal fun legacyPromptEntries(source: JsonObject?): List<JsonObject> =
    (source?.get(LEGACY_PROMPT_ENTRIES) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        .filter { it.promptField("identifier").isNotBlank() }
        .distinctBy { it.promptField("identifier") }

internal fun JsonObject.promptField(key: String): String =
    (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
