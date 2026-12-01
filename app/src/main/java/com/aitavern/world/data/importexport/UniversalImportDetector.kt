package com.aitavern.world.data.importexport

import android.content.Context
import android.net.Uri
import android.util.Log
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.data.importexport.spreset.SPresetConverter
import com.aitavern.world.data.importexport.sillytavern.STCharacterConverter
import com.aitavern.world.data.importexport.stpreset.STPresetConverter
import kotlinx.serialization.json.*
import java.util.UUID
import java.util.zip.ZipFile

/**
 * Unified Import Detector - Smart format detection for SillyTavern compatible imports.
 * 
 * Supports:
 * - Character Card (.json / .png)
 * - World Card (.json) - contains 'world_name' and 'description' fields
 * - Character Preset (.json) - contains 'prompt' or 'preset' fields
 * - Worldbook/Lorebook (.json) - contains 'entries' map structure
 * 
 * Returns ImportResult with detected type and parsed entities.
 */
object UniversalImportDetector {

    internal fun galleryZipEntries(zip: ZipFile) = zip.entries().asSequence()
        .filterNot { it.isDirectory || it.name.startsWith("__MACOSX/") }
        .filter { it.size in 1..32L * 1024 * 1024 && it.name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "gif", "webp") }
        .take(300).toList()

    private const val TAG = "UniversalImport"

    sealed class ImportResult {
        data class Character(val entity: CharacterEntity, val name: String) : ImportResult()
        data class World(val entity: WorldEntity, val name: String) : ImportResult()
        data class Preset(val json: String, val name: String, val isSPreset: Boolean = false) : ImportResult()
        data class Worldbook(val json: String, val name: String) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }

    /**
     * Main entry point: detect and parse any SillyTavern compatible import.
     */
    fun detectAndParse(context: Context, uri: Uri): ImportResult {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                val rawJson = extractJsonFromBytes(bytes, uri.toString())
                if (rawJson != null) {
                    parseJsonSmart(rawJson)
                } else {
                    ImportResult.Error("无法识别文件格式")
                }
            } ?: ImportResult.Error("无法读取文件")
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            ImportResult.Error("导入失败: ${e.message}")
        }
    }

    /**
     * Extract JSON from bytes (PNG embedded or plain JSON file).
     */
    private fun extractJsonFromBytes(bytes: ByteArray, sourceHint: String): String? {
        return com.aitavern.world.data.importexport.sillytavern.STCardReader.readCardBytes(bytes, sourceHint)
    }

    /**
     * Smart JSON parser: detect type based on field presence and structure.
     */
    fun parseJsonSmart(jsonStr: String): ImportResult {
        val json = Json { ignoreUnknownKeys = true }
        
        return try {
            val obj = json.parseToJsonElement(jsonStr) as? JsonObject
                ?: return ImportResult.Error("无效的JSON格式")

            // Detection priority order:
            // 1. SPreset (SillyTavern SPreset) - has "extensions.SPreset" block + generation params
            // 2. Character Card - has "name" + ("first_mes" or "description" or "personality")
            // 3. World Card - has "world_name" or ("name" + "description" + "rules")
            // 4. Preset - has "prompt" or "preset" or "system_prompt" + no character fields
            // 5. Worldbook - has "entries" map + no character fields

            val hasName = obj.containsKey("name")
            val hasFirstMes = obj.containsKey("first_mes")
            val hasPersonality = obj.containsKey("personality")
            val hasDescription = obj.containsKey("description")
            val hasWorldName = obj.containsKey("world_name")
            val hasRules = obj.containsKey("rules")
            val hasPrompt = obj.containsKey("prompt") || obj.containsKey("system_prompt")
            val hasPreset = obj.containsKey("preset")
            val hasEntries = obj.containsKey("entries") && obj["entries"] is JsonObject
            val hasData = obj.containsKey("data") && obj["data"] is JsonObject

            // Official structures take precedence over name/description heuristics.
            if (obj["prompts"] is JsonArray || obj["prompt_order"] is JsonArray || obj.containsKey("openai_max_context")) {
                return ImportResult.Preset(jsonStr, obj["name"]?.jsonPrimitive?.content ?: "Imported Preset")
            }
            if (hasEntries) {
                return ImportResult.Worldbook(jsonStr, obj["name"]?.jsonPrimitive?.content ?: "Imported Worldbook")
            }

            // ==== SPreset DETECTION ====
            val extensions = obj["extensions"] as? JsonObject
            val spPreset = extensions?.get("SPreset") as? JsonObject
            val isSPreset = spPreset != null && (spPreset.containsKey("RegexBinding") || spPreset.containsKey("ChatSquash"))

            // V2 format wrapper check
            val dataObj = if (hasData) obj["data"] as JsonObject else obj

            // ==== CHARACTER CARD DETECTION ====
            val isCharacter = (hasName && (hasFirstMes || hasPersonality || hasDescription || hasData)) ||
                             (hasData && (dataObj.containsKey("first_mes") || dataObj.containsKey("personality")))

            if (isCharacter || (obj["spec"] as? JsonPrimitive)?.contentOrNull in setOf("chara_card_v2", "chara_card_v3")) {
                val entity = STCharacterConverter.importCharacterCard(jsonStr)
                return ImportResult.Character(entity, entity.name)
            }

            // ==== WORLD CARD DETECTION ====
            val isWorld = hasWorldName || 
                          (hasName && hasDescription && (hasRules || obj.containsKey("setting") || obj.containsKey("scenario")))

            if (isWorld) {
                val worldName = obj["world_name"]?.jsonPrimitive?.content 
                    ?: obj["name"]?.jsonPrimitive?.content 
                    ?: "Imported World"
                val worldDesc = obj["description"]?.jsonPrimitive?.content ?: ""
                val worldRules = obj["rules"]?.jsonPrimitive?.content 
                    ?: obj["setting"]?.jsonPrimitive?.content
                    ?: obj["scenario"]?.jsonPrimitive?.content
                    ?: ""
                
                val now = System.currentTimeMillis()
                val world = WorldEntity(
                    id = UUID.randomUUID().toString(),
                    name = worldName,
                    description = worldDesc,
                    rules = worldRules,
                    createdAt = now,
                    updatedAt = now,
                    isActive = true,
                    lastAccessedAt = now
                )
                return ImportResult.World(world, worldName)
            }

            // ==== PRESET DETECTION (includes SPreset) ====
            val isPreset = hasPrompt || hasPreset || 
                         (obj.containsKey("temperature") && !hasName && !hasFirstMes)

            if (isPreset) {
                val presetName = obj["name"]?.jsonPrimitive?.content
                    ?: obj["title"]?.jsonPrimitive?.content
                    ?: "Imported Preset"
                return ImportResult.Preset(jsonStr, presetName, isSPreset = isSPreset)
            }

            // ==== WORLDBOOK DETECTION ====
            val isWorldbook = hasEntries && !hasName && !hasFirstMes

            if (isWorldbook) {
                val wbName = obj["name"]?.jsonPrimitive?.content 
                    ?: obj["title"]?.jsonPrimitive?.content
                    ?: "Imported Worldbook"
                return ImportResult.Worldbook(jsonStr, wbName)
            }

            // Fallback: if it has "name" but unclear type, treat as character
            if (hasName) {
                val entity = try {
                    STCharacterConverter.importCharacterCard(jsonStr)
                } catch (e: Exception) {
                    return ImportResult.Error("无法解析为有效角色卡: ${e.message}")
                }
                return ImportResult.Character(entity, entity.name)
            }

            ImportResult.Error("无法识别文件类型。支持的格式: 角色卡、世界卡、预设配置、世界书")

        } catch (e: Exception) {
            Log.e(TAG, "Parse failed", e)
            ImportResult.Error("解析失败: ${e.message}")
        }
    }
}
