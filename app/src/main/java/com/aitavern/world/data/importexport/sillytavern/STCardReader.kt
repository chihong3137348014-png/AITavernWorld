package com.aitavern.world.data.importexport.sillytavern

import android.net.Uri
import android.content.Context
import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.CRC32
import java.util.Base64

/**
 * Reads SillyTavern character cards from disk.
 *
 * Supported on-disk shapes:
 *  - Plain JSON file (.json) — V1 flat, V2 {data:{...}}, V3 {data:{...}}
 *  - PNG image (.png) with embedded card metadata:
 *      * tEXt chunk  keyword "chara" (V1/V2) or "ccv3" (V3) — base64 UTF-8 JSON
 *      * zTXt chunk  same keywords, zlib-compressed, then base64? No: raw zlib stream of the UTF-8 JSON bytes
 *      * iTXt chunk  same keywords, UTF-8, possibly compressed
 *
 * Priority: ccv3 -> chara -> character (legacy V1).
 *
 * Reference: SillyTavern src/character-card-parser.js, tavern-card PyPI,
 * LM Studio lmexif-sniffer sillyTavernPng.ts.
 */
object STCardReader {

    internal fun embeddedGalleryImages(source: String?): List<Pair<String, ByteArray>> {
        if (source == null) return emptyList()
        val json = kotlinx.serialization.json.Json
        val root = runCatching { json.parseToJsonElement(source) as? kotlinx.serialization.json.JsonObject }.getOrNull() ?: return emptyList()
        val card = root["data"] as? kotlinx.serialization.json.JsonObject ?: root
        val assets = card["assets"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        val inlineImage = Regex("^data:image/(?:png|jpe?g|webp|gif);base64,([A-Za-z0-9+/=]+)$", RegexOption.IGNORE_CASE)
        return assets.asSequence().filterIsInstance<kotlinx.serialization.json.JsonObject>().take(24).mapNotNull { asset ->
            val uri = (asset["uri"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            if (uri.length > 12 * 1024 * 1024) return@mapNotNull null
            val encoded = inlineImage.matchEntire(uri)?.groupValues?.get(1) ?: return@mapNotNull null
            val bytes = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() ?: return@mapNotNull null
            val name = (asset["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty().take(80).ifBlank { "随卡图片" }
            name to bytes
        }.take(12).toList()
    }
    private const val TAG = "STCardReader"
    private val json = Json { ignoreUnknownKeys = true }
    private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    internal fun hasPngSignature(bytes: ByteArray): Boolean =
        bytes.size >= pngSignature.size && pngSignature.indices.all { bytes[it] == pngSignature[it] }

    fun readCardJson(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                readCardBytes(bytes, uri.toString())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read card uri=$uri", e)
            null
        }
    }

    fun readCardBytes(bytes: ByteArray, sourceHint: String = ""): String? {
        return if (hasPngSignature(bytes)) {
            runCatching { extractPngCard(bytes) }.getOrNull()
        } else {
            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
            if (text.startsWith("{") || text.startsWith("[")) text else null
        }
    }

    /**
     * Walk PNG chunks and return the first card JSON found, in priority order:
     * ccv3 > chara > character. We collect all candidates first then pick.
     */
    private fun extractPngCard(pngBytes: ByteArray): String? {
        val buf = ByteBuffer.wrap(pngBytes).order(ByteOrder.BIG_ENDIAN)
        buf.position(8)

        var charaText: String? = null
        var ccv3Text: String? = null
        var legacyText: String? = null
        var extraText: String? = null
        while (buf.remaining() >= 8) {
            val length = buf.int
            val type = ByteArray(4)
            buf.get(type)
            val typeStr = String(type, Charsets.US_ASCII)

            if (length < 0 || length > 16 * 1024 * 1024) {
                // Corrupt or absurd chunk; stop.
                break
            }
            if (length > buf.remaining() - 4) return null
            val dataStart = buf.position()
            val crc = CRC32().apply { update(type); update(pngBytes, dataStart, length) }.value
            if ((buf.getInt(dataStart + length).toLong() and 0xffffffffL) != crc) return null

            when (typeStr) {
                "tEXt" -> {
                    val chunkData = ByteArray(length)
                    buf.get(chunkData)
                    buf.int // CRC
                    val decoded = decodeTextChunk(chunkData)
                    if (decoded != null) {
                        val (keyword, value) = decoded
                        when (keyword.lowercase()) {
                            "ccv3" -> if (ccv3Text == null) ccv3Text = value
                            "chara" -> if (charaText == null) charaText = value
                            "character" -> if (legacyText == null) legacyText = value
                            "world", "preset", "st" -> if (extraText == null) extraText = value
                        }
                    }
                }
                "zTXt" -> {
                    val chunkData = ByteArray(length)
                    buf.get(chunkData)
                    buf.int
                    val decoded = decodeZtxtChunk(chunkData)
                    if (decoded != null) {
                        val (keyword, value) = decoded
                        when (keyword.lowercase()) {
                            "ccv3" -> if (ccv3Text == null) ccv3Text = value
                            "chara" -> if (charaText == null) charaText = value
                            "character" -> if (legacyText == null) legacyText = value
                            "world", "preset", "st" -> if (extraText == null) extraText = value
                        }
                    }
                }
                "iTXt" -> {
                    val chunkData = ByteArray(length)
                    buf.get(chunkData)
                    buf.int
                    val decoded = decodeItxtChunk(chunkData)
                    if (decoded != null) {
                        val (keyword, value) = decoded
                        when (keyword.lowercase()) {
                            "ccv3" -> if (ccv3Text == null) ccv3Text = value
                            "chara" -> if (charaText == null) charaText = value
                            "character" -> if (legacyText == null) legacyText = value
                            "world", "preset", "st" -> if (extraText == null) extraText = value
                        }
                    }
                }
                else -> {
                    buf.position(buf.position() + length + 4)
                }
            }
            if (typeStr == "IEND") {
                return ccv3Text ?: charaText ?: legacyText ?: extraText
            }
        }

        return null
    }

    /** tEXt: keyword\0text (Latin-1). Value for chara/ccv3 is base64. */
    private fun decodeTextChunk(data: ByteArray): Pair<String, String>? {
        val nul = data.indexOf(0)
        if (nul <= 0) return null
        val keyword = String(data.copyOfRange(0, nul), Charsets.ISO_8859_1)
        val raw = String(data.copyOfRange(nul + 1, data.size), Charsets.ISO_8859_1)
        // If it looks like base64, decode it. Otherwise treat as raw.
        val decoded = try {
            if (raw.trimStart().startsWith("{")) raw else Base64.getMimeDecoder().decode(raw.trim()).toString(Charsets.UTF_8)
        } catch (e: Exception) {
            raw
        }
        return keyword to decoded
    }

    /**
     * zTXt: keyword\0 compressionByte(0)\zlibData.
     * The zlib stream itself is the UTF-8 JSON bytes (NOT base64).
     */
    private fun decodeZtxtChunk(data: ByteArray): Pair<String, String>? {
        val nul = data.indexOf(0)
        if (nul <= 0 || data.size <= nul + 2) return null
        val keyword = String(data.copyOfRange(0, nul), Charsets.ISO_8859_1)
        if (data[nul + 1] != 0.toByte()) return null
        // byte nul+1 is compression method (0 = zlib)
        val compressed = data.copyOfRange(nul + 2, data.size)
        return try {
            keyword to (inflate(compressed)?.toString(Charsets.UTF_8) ?: return null)
        } catch (e: Exception) {
            Log.w(TAG, "zTXt inflate failed for $keyword", e)
            null
        }
    }

    /**
     * iTXt: keyword\0 compressionFlag(1) compressionMethod(0) languageTag\0 translatedKeyword\0 text(UTF-8).
     * For card chunks, text is usually base64 (ST writes iTXt with base64 payload).
     */
    private fun decodeItxtChunk(data: ByteArray): Pair<String, String>? {
        val nul = data.indexOf(0)
        if (nul <= 0) return null
        val keyword = String(data.copyOfRange(0, nul), Charsets.ISO_8859_1)
        if (data.size <= nul + 3) return null
        val compFlag = data[nul + 1].toInt()
        if (compFlag !in 0..1 || data[nul + 2] != 0.toByte()) return null
        // compressionMethod = data[nul + 2]
        var pos = nul + 3
        // language tag
        var nextNul = indexOfNul(data, pos)
        if (nextNul < 0) return null
        pos = nextNul + 1
        // translated keyword
        nextNul = indexOfNul(data, pos)
        if (nextNul < 0) return null
        pos = nextNul + 1
        val raw = data.copyOfRange(pos, data.size)
        return try {
            val text = if (compFlag == 1) {
                inflate(raw)?.toString(Charsets.UTF_8) ?: return null
            } else {
                String(raw, Charsets.UTF_8)
            }
            // iTXt payload is base64 per ST convention.
            val decoded = try {
                if (text.trimStart().startsWith("{")) text else Base64.getMimeDecoder().decode(text.trim()).toString(Charsets.UTF_8)
            } catch (e: Exception) {
                text
            }
            keyword to decoded
        } catch (e: Exception) {
            Log.w(TAG, "iTXt decode failed for $keyword", e)
            null
        }
    }

    fun parseToCharacterEntity(rawJson: String): com.aitavern.world.data.entity.CharacterEntity? {
        return try {
            val obj = json.parseToJsonElement(rawJson) as? JsonObject ?: return null
            val hasName = obj["name"] != null || obj["data"]?.let { (it as? JsonObject)?.get("name") } != null
            if (!hasName) return null
            STCharacterConverter.importCharacterCard(rawJson)
        } catch (e: Exception) {
            Log.e(TAG, "parseToCharacterEntity failed", e)
            null
        }
    }

    private fun indexOfNul(data: ByteArray, from: Int): Int {
        for (i in from until data.size) {
            if (data[i] == 0.toByte()) return i
        }
        return -1
    }

    private fun inflate(compressed: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 || out.size().toLong() + count > 16 * 1024 * 1024) return null
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } finally { inflater.end() }
    }
}
