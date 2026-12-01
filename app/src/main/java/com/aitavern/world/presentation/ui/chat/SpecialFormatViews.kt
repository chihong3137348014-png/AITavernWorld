package com.aitavern.world.presentation.ui.chat

import com.aitavern.world.presentation.ui.common.SubpageToolbar
import com.aitavern.world.presentation.ui.common.TideAccent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitavern.world.domain.engine.module.SpecialFormats
import com.aitavern.world.domain.engine.module.SpecialFormats.Field
import com.aitavern.world.domain.engine.module.SpecialFormats.Kind
import kotlin.random.Random

private data class FormatStyle(val icon: ImageVector, val accent: Color, val paper: Color, val ink: Color = Color(0xFF1C1C1E))

private fun Kind.style() = when (this) {
    Kind.PHONE -> FormatStyle(Icons.Default.Chat, Color(0xFF157849), Color(0xFFF0F1F2))
    Kind.MOMENTS -> FormatStyle(Icons.Default.PhotoLibrary, Color(0xFF455C88), Color.White)
    Kind.FORUM -> FormatStyle(Icons.Default.Forum, Color(0xFF514680), Color(0xFFF5F5F7))
    Kind.DIARY -> FormatStyle(Icons.Default.EditNote, Color(0xFF77511C), Color(0xFFFFFAEF))
    Kind.MAIL -> FormatStyle(Icons.Default.Email, Color(0xFF1460A9), Color(0xFFF5F5F7))
    Kind.LOTTERY -> FormatStyle(Icons.Default.Casino, Color(0xFF665599), Color(0xFFF5F5F7))
    Kind.CALL -> FormatStyle(Icons.Default.Call, Color(0xFF81E59D), Color(0xFF242429), Color.White)
    Kind.NOVEL -> FormatStyle(Icons.Default.AutoStories, Color(0xFF71533A), Color(0xFFFAF6EC))
    Kind.WEIBO -> FormatStyle(Icons.Default.Campaign, Color(0xFFA94C00), Color(0xFFFFF5EB))
    Kind.PHONECHK -> FormatStyle(Icons.Default.PhoneAndroid, Color(0xFFB7D8FA), Color(0xFF222C3C), Color.White)
    Kind.PHONEAPP -> FormatStyle(Icons.Default.Apps, Color(0xFF165CA8), Color(0xFFF3F5F8))
    Kind.PHONEREACT -> FormatStyle(Icons.Default.Person, Color(0xFF52698D), Color(0xFFF3F5F8))
}

private data class FormatTile(
    val label: String,
    val style: FormatStyle,
    val onClick: (() -> Unit)?,
)

@Composable
internal fun SpecialFormatLauncher(onAction: ((String) -> Unit)?, onClose: () -> Unit) {
    var apps by rememberSaveable { mutableStateOf(false) }
    FormatWindow(if (apps) "手机应用" else "特殊格式", Kind.PHONEAPP.style(), onClose, if (apps) ({ apps = false }) else null) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (apps) {
                FormatGrid(appTiles(onAction))
            } else {
                val shortcuts = Kind.values().filter { it.command.isNotEmpty() }.map { kind ->
                    FormatTile(kind.title, kind.style(), onAction?.let { { it(kind.command) } })
                } + listOf(
                    FormatTile("手机应用", Kind.PHONEAPP.style()) { apps = true },
                    FormatTile("微博主页", Kind.WEIBO.style(), onAction?.let { { it("查看对方的微博主页") } }),
                )
                FormatGrid(shortcuts)
                Text("打开已有手机内容；首次打开时会根据当前剧情生成。", style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF515B69))
            }
        }
    }
}

private fun phoneAppStyle(name: String): FormatStyle {
    val (icon, color) = when (name) {
        "Instagram", "Tinder" -> Icons.Default.PhotoCamera to Color(0xFFAD285E)
        "X", "TikTok" -> Icons.Default.Bolt to Color(0xFF202228)
        "Telegram", "Discord", "Facebook" -> Icons.Default.Chat to Color(0xFF2364A9)
        "Snapchat" -> Icons.Default.CameraAlt to Color(0xFF776000)
        "Reddit", "Pinterest" -> Icons.Default.Forum to Color(0xFFAE330D)
        "YouTube", "Netflix" -> Icons.Default.PlayArrow to Color(0xFFAA2431)
        "Spotify" -> Icons.Default.MusicNote to Color(0xFF157849)
        "地图" -> Icons.Default.Map to Color(0xFF157849)
        "日历" -> Icons.Default.CalendarToday to Color(0xFFAD253C)
        "电话" -> Icons.Default.Call to Color(0xFF157849)
        "相机", "相册" -> Icons.Default.PhotoLibrary to Color(0xFF514680)
        "备忘录" -> Icons.Default.EditNote to Color(0xFF77511C)
        "设置" -> Icons.Default.Settings to Color(0xFF535D6B)
        else -> Icons.Default.Apps to Color(0xFF165CA8)
    }
    return FormatStyle(icon, color, Color(0xFFF3F5F8))
}

private fun appTiles(onAction: ((String) -> Unit)?) = SpecialFormats.phoneApps.map { (id, name) ->
    FormatTile(name, phoneAppStyle(name), onAction?.let { { it("打开APP:$id") } })
}

@Composable
private fun FormatGrid(tiles: List<FormatTile>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in tiles.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (tile in row) {
                    Surface(onClick = { tile.onClick?.invoke() }, enabled = tile.onClick != null,
                        modifier = Modifier.weight(1f).heightIn(min = 96.dp), shape = RoundedCornerShape(18.dp),
                        color = if (tile.style.ink == Color.White) tile.style.paper else Color.White) {
                        Column(Modifier.padding(horizontal = 5.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = tile.style.accent.copy(alpha = 0.14f), shape = RoundedCornerShape(13.dp)) {
                                Icon(tile.style.icon, null, Modifier.padding(10.dp).size(22.dp), tint = tile.style.accent)
                            }
                            Text(tile.label, style = MaterialTheme.typography.labelMedium, color = tile.style.ink,
                                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun SpecialFormatReply(panel: SpecialFormats.Panel, onAction: ((String) -> Unit)?) {
    val style = if (panel.kind == Kind.PHONEAPP) phoneAppStyle(panel.title) else panel.kind.style()
    val originalPhone = LocalOriginalPhone.current
    var opened by rememberSaveable(panel) { mutableStateOf(false) }
    var unlocked by rememberSaveable(panel) { mutableStateOf(false) }
    var accepted by rememberSaveable(panel) { mutableStateOf(false) }
    var draw by rememberSaveable(panel) { mutableIntStateOf(-1) }
    val subtitle = when (panel.kind) {
        Kind.PHONE -> "聊天列表"
        Kind.MAIL -> "收件箱"
        Kind.NOVEL -> panel.fields.firstOrNull { it.tag == "INFO" }?.get(0)
        Kind.CALL -> panel.fields.firstOrNull { it.tag == "INFO" }?.get(0)
        Kind.DIARY -> panel.fields.firstOrNull { it.tag == "OWNER" }?.get(0)
        Kind.PHONECHK -> panel.fields.firstOrNull { it.tag == "LOCK" }?.get(0)?.let { "${it}的手机" }
        else -> null
    }
    Surface(onClick = { if (originalPhone != null) originalPhone(panel) else opened = true }, modifier = Modifier.fillMaxWidth(), color = style.paper, shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(style.icon, null, Modifier.size(26.dp), tint = style.accent)
            Column(Modifier.weight(1f)) {
                Text(panel.title, style = MaterialTheme.typography.titleMedium, color = style.ink)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = style.ink.copy(alpha = 0.8f))
            }
            Icon(Icons.Default.KeyboardArrowRight, "打开${panel.title}", tint = style.ink)
        }
    }
    if (opened) FormatPanelWindow(panel, style, onAction, unlocked, { unlocked = true },
        accepted, { accepted = it }, draw, { draw = it }) { opened = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormatWindow(title: String, style: FormatStyle, onClose: () -> Unit, onBack: (() -> Unit)? = null,
                         content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onBack ?: onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight(0.91f).padding(horizontal = 12.dp),
            color = style.paper, contentColor = style.ink, shape = RoundedCornerShape(28.dp)) {
            Column {
                SubpageToolbar(accent = TideAccent.BLUE, title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回列表") }
                    },
                    actions = { IconButton(onClick = onClose) { Icon(Icons.Default.Close, "关闭") } })
                content()
            }
        }
    }
}

private val groupTag = mapOf(Kind.PHONE to "CHAT", Kind.MAIL to "LETTER", Kind.FORUM to "DETAIL", Kind.PHONECHK to "PHONEAPP")
private val overviewTag = mapOf(Kind.PHONE to "MSG", Kind.MAIL to "INBOX", Kind.FORUM to "POST")

private fun SpecialFormats.Panel.groups(): Map<String, List<Field>> {
    val header = groupTag[kind] ?: return emptyMap()
    val groups = linkedMapOf<String, MutableList<Field>>()
    var current: MutableList<Field>? = null
    for (field in fields) {
        if (field.tag == header && field[0].isNotBlank()) current = groups.getOrPut(field[0]) { mutableListOf() }
        else current?.add(field)
    }
    return groups
}

@Composable
private fun FormatPanelWindow(
    panel: SpecialFormats.Panel, style: FormatStyle, onAction: ((String) -> Unit)?,
    unlocked: Boolean, unlock: () -> Unit, accepted: Boolean, setAccepted: (Boolean) -> Unit,
    draw: Int, setDraw: (Int) -> Unit, onClose: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf<Int?>(null) }
    val groups = remember(panel) { panel.groups() }
    val lock = panel.fields.firstOrNull { it.tag == "LOCK" }
    val pin = if (panel.kind == Kind.DIARY) lock?.get(0) else lock?.get(1)
    val hasPin = !pin.isNullOrBlank() && pin !in setOf("无", "无密码", "未上锁")
    val action: ((String) -> Unit)? = onAction?.let { send -> { command -> onClose(); send(command) } }

    FormatWindow(selected ?: panel.title, style, onClose, if (selected != null) ({ selected = null; page = null; detail = null }) else null) {
        when {
            hasPin && !unlocked && panel.kind in setOf(Kind.PHONECHK, Kind.DIARY) ->
                FormatLock(panel.kind, lock!!, pin!!, style, unlock, action)
            panel.kind == Kind.PHONECHK && selected == null -> {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        if (lock != null) {
                            Text(lock[3], style = MaterialTheme.typography.displaySmall, color = style.ink)
                            Text(lock[0].ifBlank { "角色手机" }, color = style.ink)
                        }
                    }
                    item {
                        val builtIns = groups.keys.map { name -> FormatTile(name, phoneAppStyle(name)) { selected = name } }
                        FormatGrid(builtIns + appTiles(action))
                    }
                }
            }
            panel.kind == Kind.CALL -> CallContent(panel, style, accepted, setAccepted, action, onClose)
            panel.kind == Kind.LOTTERY -> LotteryContent(panel, style, draw, setDraw, action)
            else -> {
                val overview = overviewTag[panel.kind]
                val rows = when {
                    selected != null -> groups[selected].orEmpty()
                    overview != null -> panel.fields.filter { it.tag == overview }
                    else -> panel.fields
                }
                val pages = rows.filter { it.tag == "PAGE" }.map { it[0] }.distinct()
                val activePage = page ?: pages.firstOrNull()
                val shown = remember(rows, activePage) {
                    var current: String? = null
                    rows.filter {
                        if (it.tag == "PAGE") current = it[0]
                        it.tag !in setOf("PAGE", "LOCK", "PW", "BADGE") && (current == null || current == activePage)
                    }
                }
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pages.size > 1) item {
                        FormatActions(pages.map { name -> FormatTile(name, style) { page = name; detail = null } })
                    }
                    if (overview != null && selected == null && rows.isEmpty()) items(groups.keys.toList()) { name ->
                        FormatLine(name, "", style) { selected = name; detail = null }
                    }
                    items(shown.size) { index ->
                        val field = shown[index]
                        val (label, body) = displayField(panel.kind, field)
                        val openRow: (() -> Unit)? = when {
                            overview != null && selected == null ->
                                ({ selected = if (field.tag == "POST") field[1].ifBlank { field[0] } else field[0]; detail = null })
                            detail == index -> ({ detail = null })
                            else -> ({ detail = index })
                        }
                        when {
                            panel.kind == Kind.PHONE && field.tag in setOf("R", "U") -> ChatFormatBubble(field)
                            panel.kind == Kind.NOVEL && field.tag == "P" -> Text(body,
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodyLarge)
                            else -> FormatLine(label, body, style, expanded = detail == index, onClick = openRow)
                        }
                        if (detail == index) RowActions(panel, field, action)
                    }
                    if (overview != null && selected != null && shown.isEmpty()) item {
                        val match = panel.fields.firstOrNull { it.tag == overview && (it[0] == selected || it[1] == selected) }
                        if (match != null) {
                            val (label, body) = displayField(panel.kind, match)
                            FormatLine(label, body, style, expanded = true)
                        }
                    }
                    item { PanelActions(panel, selected, shown, action) }
                }
            }
        }
    }
}

@Composable
private fun ChatFormatBubble(field: Field) {
    val outgoing = field.tag == "U"
    val hasName = field.values.size >= 3
    val time = field[if (hasName) 1 else 0]
    val body = field[if (hasName) 2 else 1]
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start) {
        val label = if (hasName) listOf(field[0], time).joinToString(" · ") else time
        Text(label, color = Color(0xFF555E65), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
        Surface(shape = RoundedCornerShape(13.dp), color = if (outgoing) Color(0xFFB2E785) else Color.White) {
            SelectionContainer(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Text(body, color = Color(0xFF1C1C1E), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun displayField(kind: Kind, field: Field): Pair<String, String> {
    val f = field
    return when {
        f.tag == "MSG" -> f[0] to listOf(f[2], f[4]).filter(String::isNotBlank).joinToString(" · ")
        f.tag == "INBOX" -> f[2] to listOf(f[0], f[3], f[5]).filter(String::isNotBlank).joinToString(" · ")
        f.tag == "POST" && kind == Kind.FORUM -> f[0] to listOf(f[1], f[2], f[3]).filter(String::isNotBlank).joinToString("\n")
        f.tag == "POST" && kind == Kind.MOMENTS -> f[0] to listOf(f[2], f[3], f[4]).filter(String::isNotBlank).joinToString("\n")
        f.tag == "P" && kind == Kind.NOVEL -> "" to f[1]
        f.tag == "P" && kind == Kind.WEIBO -> f[1] to listOf(f[3], f[5], f[6]).filter(String::isNotBlank).joinToString("\n")
        f.tag == "R" && f.values.size >= 3 -> f[0] to "${f[1]}  ${f[2]}"
        f.tag in setOf("R", "U", "UBODY") -> f[0] to f[1]
        f.tag == "BODY" -> f[0] to listOf(f[1], f[3], f[4], f[5]).filter(String::isNotBlank).joinToString("\n\n")
        f.tag in setOf("DAILY", "PRIVATE") -> f[3].ifBlank { f[0] } to listOf(f[0], f[1], f[2], f[4]).filter(String::isNotBlank).joinToString("\n")
        else -> f[0] to f.values.drop(1).filter(String::isNotBlank).joinToString(" · ")
    }
}

@Composable
private fun FormatLine(label: String, body: String, style: FormatStyle, expanded: Boolean = false, onClick: (() -> Unit)? = null) {
    val background = if (style.ink == Color.White) Color(0xFF373F4D) else Color.White
    val line: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (label.isNotBlank()) Text(label, fontWeight = FontWeight.SemiBold, color = style.ink)
            if (body.isNotBlank()) {
                val text: @Composable () -> Unit = {
                    Text(body, color = style.ink, maxLines = if (expanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                if (expanded) SelectionContainer(content = text) else text()
            }
        }
    }
    if (onClick == null) Surface(color = background, shape = RoundedCornerShape(12.dp), content = line)
    else Surface(onClick = onClick, color = background, shape = RoundedCornerShape(12.dp), content = line)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatActions(tiles: List<FormatTile>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (tile in tiles) {
            OutlinedButton(onClick = { tile.onClick?.invoke() }, enabled = tile.onClick != null,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = tile.style.accent),
                modifier = Modifier.heightIn(min = 48.dp)) { Text(tile.label) }
        }
    }
}

@Composable
private fun RowActions(panel: SpecialFormats.Panel, field: Field, action: ((String) -> Unit)?) {
    if (action == null) return
    val kind = panel.kind
    val command = when {
        kind == Kind.MOMENTS && field.tag == "POST" -> "评论${field[0]}的朋友圈「${field[3].take(80)}」:"
        kind == Kind.WEIBO && field.tag == "P" -> "回复${field[1]}的微博:"
        kind == Kind.WEIBO && field.tag == "HOT" -> "查看热搜：${field[1]}"
        kind == Kind.PHONEAPP -> "查手机:${panel.title}：${field[0].take(80)}>"
        else -> return
    }
    FormatActions(listOf(FormatTile(if (kind == Kind.PHONEAPP) "问角色" else if (field.tag == "HOT") "查看热搜" else "评论", kind.style()) { action(command) }))
}

@Composable
private fun PanelActions(panel: SpecialFormats.Panel, selected: String?, shown: List<Field>, action: ((String) -> Unit)?) {
    if (action == null) return
    val commands = when (panel.kind) {
        Kind.PHONE -> if (selected == null) emptyList() else listOf("回复" to "回复$selected:")
        Kind.MAIL -> if (selected == null) emptyList() else listOf("回复邮件" to "回复邮件$selected:", "收下附件" to "收下邮件$selected")
        Kind.FORUM -> if (selected == null) listOf("换一批" to "换一批帖子", "发帖" to "发布帖子:")
            else listOf("回复帖子" to "回复帖子$selected:")
        Kind.DIARY -> listOf("交换日记" to "交换日记${panel.fields.firstOrNull { it.tag == "OWNER" }?.get(0).orEmpty()}:")
        Kind.NOVEL -> listOf("下一章" to "下一章", "选书" to "查看小说「」")
        Kind.WEIBO -> listOf("发微博" to "发微博：", "查看主页" to "查看对方的微博主页", "查看超话" to "查看超话：")
        Kind.PHONECHK -> if (selected == null) emptyList() else listOf("问角色" to "查手机:$selected：${shown.firstOrNull()?.get(0).orEmpty()}>")
        else -> emptyList()
    }
    FormatActions(commands.map { (label, command) -> FormatTile(label, panel.kind.style()) { action(command) } })
}

@Composable
private fun FormatLock(kind: Kind, field: Field, pin: String, style: FormatStyle, unlock: () -> Unit, action: ((String) -> Unit)?) {
    var input by rememberSaveable { mutableStateOf("") }
    var failed by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Default.Lock, null, tint = style.accent)
        if (kind == Kind.PHONECHK && field[3].isNotBlank()) Text(field[3], style = MaterialTheme.typography.displayLarge)
        Text(if (kind == Kind.DIARY) "日记已上锁" else "${field[0]}的手机", style = MaterialTheme.typography.titleLarge)
        if (kind == Kind.PHONECHK && field[2].isNotBlank()) Text("提示：${field[2]}")
        if (kind == Kind.PHONECHK) {
            for (notification in field[5].split(";;").filter { it.isNotBlank() }.take(5))
                FormatLine(notification.substringBefore("::"), notification.substringAfter("::", ""), style)
        }
        OutlinedTextField(input, { input = it.take(40) }, singleLine = true, label = { Text("密码", color = style.ink) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = if (pin.all(Char::isDigit)) KeyboardType.NumberPassword else KeyboardType.Password),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = style.ink, unfocusedTextColor = style.ink))
        if (failed > 0) Text("密码不匹配，已尝试 $failed 次", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { if (input == pin) unlock() else { input = ""; failed++ } }, enabled = input.isNotBlank()) { Text("解锁") }
        if (failed > 0 && kind == Kind.PHONECHK && action != null)
            FormatActions(listOf(FormatTile("让角色回应", style) { action("猜错密码:${failed}次") }))
    }
}

@Composable
private fun CallContent(panel: SpecialFormats.Panel, style: FormatStyle, accepted: Boolean, setAccepted: (Boolean) -> Unit,
                        action: ((String) -> Unit)?, onClose: () -> Unit) {
    val caller = panel.fields.firstOrNull { it.tag == "INFO" }?.get(0).orEmpty().ifBlank { "来电角色" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        item {
            Icon(Icons.Default.Person, null, Modifier.size(64.dp), tint = style.accent)
            Text(caller, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(if (accepted) "通话中" else "剧情来电", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        if (accepted) items(panel.fields.filter { it.tag == "DIALOGUE" }) { field -> FormatLine("", field[0], style, expanded = true) }
        item {
            val primary = if (accepted) FormatTile("回复通话", style, action?.let { { it("回复${caller}的电话:") } })
                else FormatTile("接听", style) { setAccepted(true) }
            FormatActions(listOf(primary, FormatTile(if (accepted) "挂断" else "拒接", style) {
                setAccepted(false)
                if (action == null) onClose() else action("挂断电话")
            }))
        }
    }
}

@Composable
private fun LotteryContent(panel: SpecialFormats.Panel, style: FormatStyle, draw: Int, setDraw: (Int) -> Unit,
                           action: ((String) -> Unit)?) {
    val machine = panel.fields.firstOrNull { it.tag == "MACHINE" }
    val cards = panel.fields.filter { it.tag == "CARD" && it[0].isNotBlank() }
    val weighted = cards.mapIndexedNotNull { index, field ->
        field[1].toIntOrNull()?.takeIf { it in 1..100 }?.let { index to it }
    }
    val result = cards.getOrNull(draw)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { FormatLine(machine?.get(0).orEmpty().ifBlank { "抽奖机" }, machine?.get(1).orEmpty(), style, expanded = true) }
        if (result != null) item {
            FormatLine("抽中 · ${result[0]}", result[2], style, expanded = true)
            if (action != null) FormatActions(listOf(FormatTile("把结果填入聊天", style) {
                action("【抽奖结果】${result[0]}：${result[2]}")
            }))
        } else item {
            FormatActions(listOf(
                FormatTile("抽一张", style, if (weighted.isEmpty()) null else ({
                    var ticket = Random.nextInt(weighted.sumOf { it.second })
                    val winner = weighted.first { (_, weight) -> ticket -= weight; ticket < 0 }
                    setDraw(winner.first)
                })),
                FormatTile("换卡池", style, action?.let { { it("卡池内容:") } }),
            ))
            if (weighted.isEmpty()) Text("当前卡池没有可用的抽取权重。", style = MaterialTheme.typography.bodySmall)
        }
        items(cards) { card -> FormatLine(card[0], card[2], style, expanded = true) }
    }
}
