package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ImportedWorldSetting(
    val background: String = "",
    val rules: String = "",
    val people: List<ImportedSettingEntry> = emptyList(),
    val places: List<ImportedSettingEntry> = emptyList(),
) {
    fun initialStory(): StoryUpdate = StoryUpdate(
        npcs = people.filter { it.name.isNotBlank() }.take(12).mapIndexed { index, row ->
            StoryPerson("import-person-$index", row.name.trim().take(80), row.description.trim().take(800))
        },
        locations = places.filter { it.name.isNotBlank() }.take(12).mapIndexed { index, row ->
            StoryLocation("import-place-$index", row.name.trim().take(80), row.description.trim().take(800))
        },
    )
}

@Serializable
data class ImportedSettingEntry(val name: String, val description: String = "")
