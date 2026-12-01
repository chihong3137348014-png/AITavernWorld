package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class PersonPanelPatch(val id: String, val fields: Map<String, String>,
    val location: String = "", val supplemented: Set<String> = emptySet())

@Serializable
data class PeoplePanelDelta(val version: Int = 1, val location: String, val storyTime: String = "",
    val nearby: List<String> = emptyList(), val people: List<PersonPanelPatch> = emptyList())

@Serializable
data class PeoplePanelEnvelope(val historyHash: String, val settingsHash: String, val generatedAt: Long,
    val delta: PeoplePanelDelta)

@Serializable
data class PersonPanelEdit(val fields: Map<String, String>, val locked: Set<String>, val updatedAt: Long)

@Serializable
data class PeoplePanelEdits(val settingsHash: String, val people: Map<String, PersonPanelEdit> = emptyMap())

data class PersonPanel(val id: String, val fields: Map<String, String>, val location: String,
    val updatedAt: Long, val storyTime: String, val supplemented: Set<String> = emptySet(), val locked: Set<String> = emptySet(),
    val settingsHash: String = "") {
    val name: String get() = fields["姓名"].orEmpty()
}

data class PeoplePanelState(val people: Map<String, PersonPanel> = emptyMap(), val nearby: List<String> = emptyList(),
    val location: String = "", val storyTime: String = "", val status: String = "尚未更新",
    val detail: String? = null, val branchId: String = "", val settingsHash: String = "", val enabled: Boolean = false)
