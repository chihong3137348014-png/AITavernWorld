package com.aitavern.world.data.database

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aitavern.world.data.entity.TagScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
private data class LegacyAssetTags(
    val labels: List<String> = emptyList(),
    val assignments: Map<String, List<String>> = emptyMap(),
)

internal fun migrateProductGallery(context: Context) = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE gallery_images ADD COLUMN isInPublicPool INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE gallery_categories ADD COLUMN worldId TEXT")
        db.execSQL("CREATE TABLE asset_tags (id TEXT NOT NULL PRIMARY KEY, scope TEXT NOT NULL, name TEXT NOT NULL, nameKey TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX index_asset_tags_scope_nameKey ON asset_tags(scope, nameKey)")
        db.execSQL("""CREATE TABLE asset_tag_links (tagId TEXT NOT NULL, entityId TEXT NOT NULL, PRIMARY KEY(tagId, entityId),
            FOREIGN KEY(tagId) REFERENCES asset_tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")

        val file = File(context.filesDir, "library-tags.json")
        if (!file.exists() && !File(file.path + ".bak").exists()) return
        val legacy = try {
            val original = AtomicFile(file).openRead().use { input ->
                require(input.available() <= 2_000_000)
                input.bufferedReader().readText()
            }
            Json { ignoreUnknownKeys = true }.decodeFromString<LegacyAssetTags>(original)
        } catch (_: Exception) {
            Log.w("AssetTagMigration", "Legacy tags could not be read. The original file was retained.")
            return
        }
        val ids = mutableMapOf<Pair<TagScope, String>, String>()
        for ((resource, labels) in legacy.assignments) {
            val scope = TagScope.from(resource.substringBefore(':')) ?: continue
            val entityId = resource.substringAfter(':', "").takeIf { it.isNotBlank() } ?: continue
            for (name in labels.filter(String::isNotBlank)) {
                val key = name.lowercase()
                val tagId = ids.getOrPut(scope to key) {
                    UUID.randomUUID().toString().also { id ->
                        db.execSQL("INSERT INTO asset_tags(id, scope, name, nameKey) VALUES (?, ?, ?, ?)", arrayOf(id, scope.name, name, key))
                    }
                }
                db.execSQL("INSERT OR IGNORE INTO asset_tag_links(tagId, entityId) VALUES (?, ?)", arrayOf(tagId, entityId))
            }
        }
    }
}
