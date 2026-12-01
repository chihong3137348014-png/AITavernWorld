package com.aitavern.world.presentation.viewmodel

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.repository.*
import com.aitavern.world.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@HiltViewModel
class DialogueSpeechViewModel @Inject constructor(
    private val speech: DialogueSpeechRepository,
    private val peoplePanel: PeoplePanelRepository,
    private val characters: CharacterRepository,
    private val ai: com.aitavern.world.domain.engine.ai.AIEngine? = null,
    private val conversationRepository: ConversationSettingsRepository? = null
) : ViewModel() {
    val people = MutableStateFlow<List<SpeechPerson>>(emptyList())
    val lines = MutableStateFlow<List<SpokenLine>>(emptyList())
    val status = MutableStateFlow("")
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val ready = MutableStateFlow(false)
    val boundaries = MutableStateFlow(speech.boundaries())
    fun saveBoundaries(rules: List<SpeechBoundary>) {
        try { error.value = null; stop(); speech.saveBoundaries(rules); if (boundaries.value != rules) { ready.value = false; boundaries.value = rules } }
        catch (e: Exception) { error.value = e.message }
    }
    private var scope = ""
    private var preparation: Job? = null
    private var playback: Job? = null
    private var player: MediaPlayer? = null
    private var playbackVersion = 0
    private val assignments = linkedMapOf<String, ResolvedSpeech>()
    private var activeKey = ""
    private var retry: (() -> Unit)? = null
    private fun rememberAssignment() {
        assignments[activeKey] = ResolvedSpeech(people.value, lines.value)
        if (assignments.size > 4) assignments.remove(assignments.keys.first())
    }
    private fun summary() = "识别到 ${lines.value.size} 句台词，${lines.value.count { it.personId.isBlank() }} 句待确认人物"
    fun retrySpeakers() { if (ready.value && !running.value) retry?.invoke() }
    fun assign(index: Int, personId: String) {
        if (!ready.value || running.value) return
        val person = people.value.singleOrNull { it.id == personId } ?: return
        lines.value = lines.value.mapIndexed { i, line -> if (i == index) line.copy(personId = person.id, name = person.name, suggestedPersonId = null) else line }
        rememberAssignment(); status.value = summary()
    }
    fun addSpeaker(index: Int, name: String, traits: String) {
        if (!ready.value || running.value) return
        try {
            error.value = null
            require(name.isNotBlank() && name.length <= 60 && traits.length <= 1200) { "请输入 1–60 字的人物名，描述不超过 1200 字" }
            val person = people.value.firstOrNull { it.name == name.trim() } ?: SpeechPerson("manual:${name.trim()}", name.trim(), traits).also { people.value = people.value + it }
            assign(index, person.id)
        } catch (e: Exception) { error.value = e.message }
    }
    fun endpoint() = speech.endpoint
    fun configured() = speech.configured()
    fun saveConnection(endpoint: String, key: String) { try { error.value = null; speech.saveConnection(endpoint, key); status.value = "连接配置已保存；点击朗读时才调用语音服务" } catch (e: Exception) { error.value = e.message } }
    fun description(person: SpeechPerson) = speech.voice(scope, person)
    fun saveVoice(person: SpeechPerson, value: String) { try { error.value = null; stop(); speech.saveVoice(scope, person, value); status.value = "${person.name}的音色描述已保存，下次朗读会按新描述设计声音" } catch (e: Exception) { error.value = e.message } }

    fun prepare(world: String, branch: String, content: String, snapshot: StorySnapshot, settings: ReplyDisplaySettings,
        force: Boolean = false, generate: suspend (AIRequest) -> AIResponse = { request -> ai?.generateBlocking(request, isMainAI = false) ?: error("请先在设置中配置副 AI 连接") }) {
        preparation?.cancel(); stop(); ready.value = false; lines.value = emptyList(); people.value = emptyList(); error.value = null
        scope = "$world/$branch"
        retry = { prepare(world, branch, content, snapshot, settings, true, generate) }
        preparation = viewModelScope.launch {
            try {
                status.value = "正在识别对白与人物…"
                val scene = withContext(Dispatchers.Default) { SpeechSpeakers.visible(content, settings) }
                lines.value = withContext(Dispatchers.Default) { DialogueSpeech.extractAll(scene, emptyList(), boundaries.value) }
                val candidates = withContext(Dispatchers.IO) {
                    val panel = peoplePanel.load(world, branch)
                    val fromPanel = panel.people.values.filter { it.name.isNotBlank() && it.settingsHash == panel.settingsHash }.map { p ->
                        val fields = p.fields.filterKeys { key -> listOf("声音", "音色", "语气", "年龄", "性别", "性格", "身份", "种族", "外貌", "描述").any { key.contains(it) } }
                        SpeechPerson("panel:${p.id}", p.name, fields.entries.joinToString("；") { "${it.key}：${it.value}" },
                            p.fields["别名"].orEmpty().split('、', ',', '，', '/').map { it.trim() }.filter { it.isNotBlank() })
                    }
                    val fromStory = snapshot.people.values.mapNotNull { p -> p.name?.takeIf { it.isNotBlank() }?.let {
                        SpeechPerson("story:${p.key}", it, listOfNotNull(p.description, p.personality).joinToString("；")) } }
                    val fromLibrary = characters.getWorldCharacters(world).filter { it.isActive }.mapNotNull { instance ->
                        characters.getById(instance.characterId)?.let { SpeechPerson("character:${it.id}", it.name, "${it.description}；${it.personality}") }
                    }
                    // Prefer current save's panel over library templates.
                    fromPanel + fromStory.filter { row -> fromPanel.none { it.name == row.name } } +
                        fromLibrary.filter { row -> (fromPanel + fromStory).none { it.name == row.name } }
                }
                val identity = conversationRepository?.get(branch)
                val known = if (candidates.any { it.id == "panel:player" || it.id == "player" }) candidates else candidates + SpeechPerson("player", identity?.userName ?: "玩家", identity?.persona.orEmpty().take(1200), listOf("<user>"))
                people.value = known
                val rules = boundaries.value
                lines.value = withContext(Dispatchers.Default) { DialogueSpeech.extractAll(scene, known, rules) }
                activeKey = java.security.MessageDigest.getInstance("SHA-256").digest("$scope\u0000$scene\u0000$rules\u0000$known".toByteArray()).joinToString("") { "%02x".format(it) }
                val cached = assignments[activeKey]
                if (!force && cached != null) { people.value = cached.people; lines.value = cached.lines }
                else if (lines.value.any { it.personId.isBlank() }) {
                    status.value = "已提取 ${lines.value.size} 句台词，副 AI 正在结合正文判断说话人…"
                    try {
                        val request = SpeechSpeakers.request(scene, known, lines.value)
                        val response = withTimeout(120000) { generate(request) }
                        ensureActive()
                        val resolved = SpeechSpeakers.apply(response.content, known, lines.value)
                        people.value = resolved.people; lines.value = resolved.lines
                    } catch (e: Exception) {
                        if (e is CancellationException && e !is TimeoutCancellationException) throw e
                        error.value = "副 AI 判断失败，台词已保留，可重试或手动指定人物：${e.message}"
                    }
                }
                rememberAssignment()
                status.value = if (lines.value.isEmpty()) "没有找到所选标记包裹的正文台词。请检查标记是否勾选及是否闭合。" else summary()
                ready.value = true
            } catch (e: Exception) { if (e is CancellationException) throw e; error.value = "人物读取失败，已提取台词仍保留：${e.message}"; ready.value = true; status.value = summary() }
        }
    }

    fun play() {
        if (!ready.value || running.value || lines.value.isEmpty()) return
        if (lines.value.any { line -> line.personId.isBlank() || people.value.none { it.id == line.personId } }) { error.value = "请先确认每句台词的说话人，再朗读"; return }
        val queue = lines.value.toList(); val identities = people.value.associateBy { it.id }; val currentScope = scope
        val version = ++playbackVersion
        playback = viewModelScope.launch {
            error.value = null
            running.value = true
            try {
                for ((i, line) in queue.withIndex()) for (chunk in DialogueSpeech.chunks(line.text)) {
                    status.value = "${line.name} · ${i + 1}/${queue.size} · 正在生成语音…"
                    val audio = speech.audio(currentScope, identities.getValue(line.personId), chunk)
                    ensureActive(); status.value = "${line.name} · ${i + 1}/${queue.size} · 正在朗读"
                    playFile(audio.absolutePath)
                }
                status.value = "人物对白已读完"
            } catch (e: Exception) { if (e is CancellationException) throw e; error.value = e.message ?: "语音播放失败" }
            finally { if (version == playbackVersion) { player?.release(); player = null; running.value = false } }
        }
    }
    private suspend fun playFile(path: String) {
        val media = MediaPlayer(); player = media
        try { suspendCancellableCoroutine<Unit> { continuation ->
        continuation.invokeOnCancellation { /* released by stop/finally on main thread */ }
        media.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        media.setOnPreparedListener { if (continuation.isActive) it.start() }
        media.setOnCompletionListener { if (continuation.isActive) continuation.resume(Unit) }
        media.setOnErrorListener { _, _, _ -> if (continuation.isActive) continuation.resumeWithException(IllegalStateException("音频无法播放，请检查节点返回格式")); true }
        media.setDataSource(path); media.prepareAsync()
        } } finally { if (player === media) { media.release(); player = null } }
    }
    fun stop() { playbackVersion++; playback?.cancel(); player?.release(); player = null; running.value = false; status.value = "已停止朗读" }
    fun close() { preparation?.cancel(); stop() }
    override fun onCleared() { close() }
}
