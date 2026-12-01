package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.StRegexScript

/** Read-only action check from a single block in 日式中专大乱斗. */
internal data class SchoolActionPanel(
    val heading: String?,
    val result: String?,
    val details: List<Pair<String, String>>,
) {
    companion object {
        const val OPEN = "<action_info>"
        const val CLOSE = "</action_info>"
        const val MAX_BODY_SIZE = 16_000
        private const val RULE_ID = "ba6400f9-8934-49c2-a997-7e84809ec3c3"
        private const val RULE_PATTERN = "/<action_info>((?:(?!<\\/?action_info>)[\\s\\S])*?)<\\/action_info>/gs"
        private val fieldLine = Regex("^([^:：]{1,32})[:：]\\s*(.+)$")
        private val detailLabels = listOf("检定项", "攻方 / 主导", "守方 / 目标", "掷骰", "判定公式", "经验结算")

        fun supports(rule: StRegexScript) = rule.id == RULE_ID && rule.findRegex == RULE_PATTERN &&
            rule.markdownOnly && rule.trimStrings.isEmpty() &&
            rule.replaceString.contains("getChatMessages(getCurrentMessageId())") &&
            rule.replaceString.contains("ac-root")

        fun parse(body: String): SchoolActionPanel? {
            if (body.length > MAX_BODY_SIZE) return null
            var title: String? = null
            val fields = mutableMapOf<String, String>()
            for (raw in body.lineSequence()) {
                val line = raw.trim().removePrefix("|").removeSuffix("|").trim()
                if (line.startsWith("{") && line.endsWith("}")) {
                    title = line.substring(1, line.lastIndex).trim().take(120).ifEmpty { null }
                    continue
                }
                val (key, value) = fieldLine.matchEntire(line)?.destructured ?: continue
                val label = when (val name = key.trim()) {
                    "类型", "结果" -> name
                    in detailLabels -> name
                    else -> when {
                        name.startsWith("攻方") || name.startsWith("主导") -> "攻方 / 主导"
                        name.startsWith("守方") || name.startsWith("目标") -> "守方 / 目标"
                        name.startsWith("经验结算") -> "经验结算"
                        else -> continue
                    }
                }
                val readable = value.split('|').joinToString(" · ") { it.trim() }.take(480)
                if (readable.isNotBlank()) fields[label] = readable
            }
            if (fields.isEmpty()) return null
            return SchoolActionPanel(
                fields["类型"] ?: title,
                fields["结果"],
                detailLabels.mapNotNull { label -> fields[label]?.let { label to it } },
            )
        }
    }
}

@Composable
internal fun SchoolActionCard(check: SchoolActionPanel?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("日式中专 · 检定", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (check == null) {
                Text("这段检定数据不完整，可查看原始回复。", style = MaterialTheme.typography.bodySmall)
            } else {
                check.heading?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                check.result?.let { Text("结果 · $it", style = MaterialTheme.typography.titleSmall) }
                for ((label, value) in check.details) {
                    Text("$label · $value", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
