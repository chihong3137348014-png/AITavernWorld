package com.aitavern.world.data.repository

import android.content.Context
import android.util.Base64
import android.util.AtomicFile
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aitavern.world.domain.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class DialogueSpeechRepository @Inject constructor(@ApplicationContext private val context: Context) {
    // Excluded from Android backup by the manifest's backup rules.
    private val prefs by lazy { EncryptedSharedPreferences.create(context,
        "dialogue-speech",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM) }
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).followRedirects(false).build()
    val endpoint: String
        get() = prefs.getString("endpoint", MiMoSpeechProtocol.endpoints.first())!!
    fun configured() = !prefs.getString("key", "").isNullOrBlank()
    fun boundaries(): List<SpeechBoundary> = prefs.getString("boundaries", null)?.let {
        Json.decodeFromString<List<SpeechBoundary>>(it).also(SpeechBoundaries::validate)
    } ?: SpeechBoundaries.defaults
    fun saveBoundaries(rules: List<SpeechBoundary>) {
        SpeechBoundaries.validate(rules)
        check(prefs.edit().putString("boundaries", Json.encodeToString(rules)).commit()) { "对白标记保存失败" }
    }
    fun saveConnection(endpoint: String, newKey: String) {
        require(endpoint in MiMoSpeechProtocol.endpoints) { "请选择受支持的节点" }
        require(newKey.isBlank() || (newKey.trim().length <= 1000 && newKey.trim().all { it.code in 33..126 })) { "密钥格式无效" }
        require(newKey.isNotBlank() || configured()) { "请填写此节点的语音 API Key" }
        require(endpoint == this.endpoint || newKey.isNotBlank()) { "切换节点时请填写对应的新密钥" }
        val edit = prefs.edit().putString("endpoint", endpoint)
        if (newKey.isNotBlank()) edit.putString("key", newKey.trim())
        check(edit.commit()) { "语音设置保存失败" }
    }
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    // Names are accepted only when unambiguous. Keep voice identity when a story NPC later gets a panel ID.
    fun voice(scope: String, person: SpeechPerson) = prefs.getString("voice.${hash("$scope/${person.name}")}", null) ?: DialogueSpeech.description(person)
    fun saveVoice(scope: String, person: SpeechPerson, description: String) {
        require(description.isNotBlank() && description.length <= 2200) { "音色描述须为 1–2200 个字" }
        check(prefs.edit().putString("voice.${hash("$scope/${person.name}")}", description).commit()) { "人物音色保存失败" }
    }

    suspend fun audio(scope: String, person: SpeechPerson, text: String): File = withContext(Dispatchers.IO) {
        check(configured()) { "请先保存语音服务节点和 API Key" }
        val description = voice(scope, person)
        saveVoice(scope, person, description)
        // Scope includes world + save branch, never reuses another world's same-name person.
        val identity = hash("$endpoint/$scope/${person.name}/$description")
        val refs = File(context.noBackupFilesDir, "dialogue-voices").apply { mkdirs() }
        val reference = File(refs, "$identity.mp3")
        if (!reference.exists()) {
            val sample = synthesize("你好，很高兴在这里与你相遇。风吹过长街，我们可以慢慢交谈，把今天的故事继续讲下去。", description)
            currentCoroutineContext().ensureActive()
            writeAudio(reference, sample)
        }
        val cache = File(context.cacheDir, "dialogue-audio").apply { mkdirs() }
        val audio = File(cache, "${hash("$identity/$text")}.mp3")
        if (!audio.exists()) {
            val ref = "data:audio/mpeg;base64," + Base64.encodeToString(reference.readBytes(), Base64.NO_WRAP)
            val bytes = synthesize(text, "保持参考音频中的人物音色，自然朗读。", ref)
            currentCoroutineContext().ensureActive()
            // Bound disposable audio cache; permanent references remain in noBackupFilesDir.
            var total = cache.listFiles().orEmpty().sumOf { it.length() }
            for (old in cache.listFiles().orEmpty().sortedBy { it.lastModified() }) {
                if (total + bytes.size <= 64L * 1024 * 1024) break
                val size = old.length(); if (old.delete()) total -= size
            }
            writeAudio(audio, bytes)
        }
        audio
    }

    private fun writeAudio(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try { stream.write(bytes); atomic.finishWrite(stream) }
        catch (e: Exception) { atomic.failWrite(stream); throw e }
    }

    private suspend fun synthesize(text: String, description: String, reference: String? = null): ByteArray {
        val key = prefs.getString("key", "").orEmpty()
        val request = Request.Builder().url("$endpoint/chat/completions").header("Authorization", "Bearer $key")
            .post(MiMoSpeechProtocol.request(text, description, reference).toRequestBody("application/json".toMediaType())).build()
        val body = suspendCancellableCoroutine<String> { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) { if (continuation.isActive) continuation.resumeWithException(java.io.IOException("语音服务连接失败，请检查网络或稍后重试")) }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use {
                            check(it.isSuccessful) { "语音请求失败（HTTP ${it.code}），请检查节点、余额和模型权限" }
                            val source = it.body?.source() ?: error("语音返回为空")
                            val buffer = okio.Buffer()
                            while (source.read(buffer, 8192) != -1L) { check(buffer.size <= 16L * 1024 * 1024) { "语音返回过大，请缩短对白" } }
                            buffer.readUtf8()
                        }
                        if (continuation.isActive) continuation.resume(result)
                    } catch (e: Exception) { if (continuation.isActive) continuation.resumeWithException(e) }
                }
            })
        }
        return Base64.decode(MiMoSpeechProtocol.audio(body), Base64.DEFAULT).also { require(it.isNotEmpty()) { "语音音频为空" } }
    }
}
