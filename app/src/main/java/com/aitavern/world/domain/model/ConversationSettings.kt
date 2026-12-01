package com.aitavern.world.domain.model

import kotlinx.serialization.Serializable

/** Global identity, with an optional complete override for one conversation branch. */
@Serializable
data class ConversationSettings(
    val userName: String = "User",
    val persona: String = "",
    val authorsNote: String? = null,
    val noteDepth: Int = 4,
    val noteRole: PromptRole = PromptRole.SYSTEM,
    val storyTargetChars: Int = 1500,
    val galleryEnabled: Boolean = true,
    val galleryLimit: Int = 2,
    val galleryAiCallsEnabled: Boolean = true,
) {
    fun validate() {
        require(userName.isNotBlank() && '\n' !in userName && '\r' !in userName) { "用户名不能为空或包含换行" }
        require(noteDepth in 0..1000) { "注释深度须在 0 到 1000 之间" }
        require(storyTargetChars in 500..6000) { "每次剧情长度须在 500 到 6000 字之间" }
        require(galleryLimit in 1..6) { "每条回复可配 1 到 6 张图片" }
    }
}
