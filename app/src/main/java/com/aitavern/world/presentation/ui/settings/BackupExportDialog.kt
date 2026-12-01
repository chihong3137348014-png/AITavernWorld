package com.aitavern.world.presentation.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitavern.world.presentation.viewmodel.SettingsViewModel

@Composable
internal fun BackupExportDialog(show: Boolean, close: () -> Unit, model: SettingsViewModel, world: String? = null) {
    var images by rememberSaveable { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { model.exportBackup(it, images, world) }
    }
    if (!show) return
    AlertDialog(onDismissRequest = close, title = { Text(if (world == null) "导出星梦备份" else "备份当前世界") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(images, { images = it })
                Text("包含图库图片")
            }
            Text("勾选后会随存档保存导入图片。内置图只保存引用。模型连接和密钥使用设置中的单独导出。",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton({ close(); save.launch("星梦备份-${System.currentTimeMillis()}.zip") }) { Text("选择保存位置") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}
