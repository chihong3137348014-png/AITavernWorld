package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.StRegexScript
import com.aitavern.world.presentation.ui.common.TierHighlightedText
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class SceneCard(val fields: List<Pair<String, String>>, val image: String?, val title: String = "场景面板") {
    val character = fields.firstOrNull { it.first == "角色" }?.second.orEmpty()
    val location = fields.firstOrNull { it.first == "地点" }?.second.orEmpty()

    companion object {
        const val OPEN = "<scene_card>"
        const val CLOSE = "</scene_card>"
        private val field = Regex("""[\[【]\s*([^|\]】\r\n]{1,40}?)\s*[|｜]\s*([^\]】]{0,2400})[\]】]""")
        private val repo = Regex("""\bREPO\s*=\s*["'](https://[^"'\s]{1,350}/)["']""")
        private val characterName = Regex("""\bid\s*:\s*'([a-z0-9_-]{1,64})'\s*,\s*sur\s*:\s*'[^']*'\s*,\s*cn\s*:\s*'([^'\r\n]{1,80})'""")
        private val imageAlias = Regex("""\bif\s*\(\s*charId\s*===\s*['"]([a-z0-9_-]{1,64})['"]\s*\)\s*charId\s*=\s*['"]([A-Za-z0-9_-]{1,64})['"]""")
        private val slug = Regex("[a-z0-9_-]{1,64}")

        fun hostRule(script: StRegexScript): Boolean =
            script.markdownOnly && "scene_card" in script.findRegex &&
                "<script" in script.replaceString.lowercase() && "getChatMessages" in script.replaceString

        fun read(body: String, rule: StRegexScript?): SceneCard? {
            val fields = field.findAll(body).take(32).map { it.groupValues[1].trim() to it.groupValues[2].trim() }
                .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.toList()
            if (fields.isEmpty()) return null
            val character = fields.firstOrNull { it.first == "角色" }?.second.orEmpty()
            val picture = fields.firstOrNull { it.first == "图片" }?.second.orEmpty()
            val shell = rule?.replaceString.orEmpty()
            val name = characterName.findAll(shell).firstOrNull { it.groupValues[1] == character }?.groupValues?.get(2)
            val base = repo.find(shell)?.groupValues?.get(1)?.toHttpUrlOrNull()
                ?.takeIf { it.encodedPath.endsWith('/') && it.username.isEmpty() && it.password.isEmpty() }
            val url = picture.toHttpUrlOrNull()?.toString() ?: if (base != null && slug.matches(character) && slug.matches(picture)) {
                val id = imageAlias.findAll(shell).firstOrNull { it.groupValues[1] == character }?.groupValues?.get(2) ?: character
                base.resolve("${id}_$picture.png")?.toString()
            } else null
            return SceneCard(fields.map { (key, value) -> key to if (key == "角色" && name != null) name else value }, url)
        }
    }
}

@Composable
internal fun SceneCardView(card: SceneCard) {
    var expanded by rememberSaveable(card.character, card.location) { mutableStateOf(true) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = card.character.ifBlank { card.title }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TierHighlightedText(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(if (expanded) "收起" else "展开")
                }
            }
            if (card.location.isNotBlank()) TierHighlightedText(card.location, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            if (expanded) {
                card.image?.let { RemoteReplyImage(it, label, autoLoad = true) }
                for ((name, value) in card.fields) {
                    if (name == "角色" || (name == "图片" && card.image != null) || name == "地点") continue
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        TierHighlightedText(value, tier = value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
