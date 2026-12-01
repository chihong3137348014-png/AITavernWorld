package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.StRegexScript

/** Read-only projection of one 问天理 reply. Values are always rendered as native text. */
internal data class WentianliHud(
    val location: String?,
    val time: String?,
    val elapsed: String?,
    val details: List<Pair<String, String>>,
) {
    companion object {
        const val OPEN = "<status_bar>"
        const val CLOSE = "</status_bar>"
        const val MAX_BODY_SIZE = 32_000

        private val detailLabels = linkedMapOf(
            "favor_char" to "本幕焦点",
            "favor_score" to "互动原始得分",
            "favor_reason" to "本幕因由",
            "favor_mind" to "人物心声",
            "favor_companion" to "人物形貌",
            "growth_skill" to "武学成长",
            "growth_reason" to "成长契机",
            "crisis" to "天下风声",
        )
        private val fields = (detailLabels.keys + listOf("location", "end_time", "elapsed")).associateWith { tag ->
            Regex("<$tag>([\\s\\S]*?)</$tag>")
        }

        fun supports(rule: StRegexScript): Boolean =
            rule.id == "wentianli-regex-hud-render" &&
                rule.findRegex == "/<status_bar>[\\s\\S]*?<\\/status_bar>/g" &&
                rule.markdownOnly && rule.trimStrings.isEmpty() &&
                rule.replaceString.contains("WentianliHUD")

        fun parse(body: String): WentianliHud? {
            if (body.length > MAX_BODY_SIZE) return null
            fun read(tag: String): String? = fields.getValue(tag).find(body)?.groupValues?.get(1)
                ?.trim()?.takeIf { it.isNotEmpty() && it != "无" }?.take(480)
            val location = read("location")
            val time = read("end_time")
            val elapsed = read("elapsed")
            val hasFocus = read("favor_char") != null
            val details = detailLabels.mapNotNull { (tag, label) ->
                if (tag.startsWith("favor_") && !hasFocus) return@mapNotNull null
                val value = read(tag) ?: return@mapNotNull null
                if (tag == "favor_score" && value.toIntOrNull()?.let { it in -10..10 } != true) return@mapNotNull null
                label to value
            }
            if (location == null && time == null && elapsed == null && details.isEmpty()) return null
            return WentianliHud(location, time, elapsed, details)
        }
    }
}

@Composable
internal fun WentianliHudCard(status: WentianliHud?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("问天理 · 本幕态势", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (status == null) {
                Text("本幕没有可读的态势数据。可查看原始回复。", style = MaterialTheme.typography.bodySmall)
            } else {
                status.location?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                val time = listOfNotNull(status.time, status.elapsed?.let { "历时 $it" }).joinToString(" · ")
                if (time.isNotEmpty()) Text(time, style = MaterialTheme.typography.bodyMedium)
                if (status.details.isNotEmpty()) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起态势详情" else "展开态势详情") }
                    if (expanded) for ((label, value) in status.details) {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
