package com.aitavern.world.presentation.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.domain.model.PromptBudgetReport
import com.aitavern.world.domain.model.PromptSource
import java.text.NumberFormat

@Composable
internal fun PromptBudgetDialog(report: PromptBudgetReport, onManagePrompts: (() -> Unit)?, onDismiss: () -> Unit) {
    val blocked = report.requiredTokens > report.availableBudget
    val format = NumberFormat.getIntegerInstance()
    val sources = report.sources.filter { it.requestedTokens > 0 || it.limitTokens != null }
        .sortedByDescending { it.requestedTokens }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (blocked) "提示词超出预算" else "提示词预算") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("本次输入 ${format.format(report.requestedTokens)} / 可用上限 ${format.format(report.availableBudget)} Token",
                    style = MaterialTheme.typography.titleSmall)
                Text(if (blocked) {
                    "核心系统指令和本条行动需要 ${format.format(report.requiredTokens)} Token。这轮尚未发给模型。"
                } else {
                    "最近一次生成保留 ${format.format(report.retainedTokens)} Token。"
                })
                Text("Token 是模型计算文本长度的单位。这里显示按发出内容估算的数量。",
                    style = MaterialTheme.typography.bodySmall)
                for (entry in sources) {
                    val limit = entry.limitTokens?.let { " · 分项上限 ${format.format(it)}" }.orEmpty()
                    val retained = if (blocked) "" else " · 保留 ${format.format(entry.retainedTokens)}"
                    Text("${entry.source.label} · ${format.format(entry.requestedTokens)}$retained$limit",
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (blocked) Text("缩短本条行动，或在预设中调大上下文长度、调小回复长度后重试。")
                else if (report.wasTrimmed) {
                    val tips = buildList {
                        if (sources.any { it.source == PromptSource.WORLDBOOK && it.requestedTokens > it.retainedTokens })
                            add("精简常驻世界书")
                        if (sources.any { it.source == PromptSource.MODULE && it.requestedTokens > it.retainedTokens })
                            add("关闭占用较大的模块")
                        if (sources.any { it.source in setOf(PromptSource.SYSTEM_PROMPT, PromptSource.PRESET) && it.requestedTokens > it.retainedTokens })
                            add("精简预设提示词")
                        add("调大上下文长度")
                    }
                    Text("星梦已为本轮裁剪部分资料。可${tips.joinToString("、")}后再试。")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = { if (onManagePrompts != null) TextButton(onClick = onManagePrompts) { Text("提示词管理") } },
    )
}
