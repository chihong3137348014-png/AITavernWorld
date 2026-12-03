package com.aitavern.world.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aitavern.world.data.entity.GalleryAssetType
import com.aitavern.world.data.entity.GalleryCategoryEntity
import com.aitavern.world.data.entity.GalleryImageCategoryCrossRef
import com.aitavern.world.data.entity.galleryPath
import java.util.UUID

internal data class LegacyGalleryImage(val id: String, val categoryId: String, val worldId: String?)

internal data class GalleryCategoryUpgrade(
    val created: List<GalleryCategoryEntity>,
    val imageRoots: Map<String, String>,
    val memberships: Set<GalleryImageCategoryCrossRef>,
)

internal fun upgradeGalleryCategories(
    categories: List<GalleryCategoryEntity>,
    images: List<LegacyGalleryImage>,
    tags: Map<String, String>,
    assignments: Map<String, List<String>>,
): GalleryCategoryUpgrade {
    val byId = categories.associateBy { it.id }.toMutableMap()
    val byParent = categories.groupBy { it.parentId }.mapValues { it.value.toMutableList() }.toMutableMap()
    val created = mutableListOf<GalleryCategoryEntity>()
    val roots = mutableMapOf<String, String>()
    val memberships = linkedSetOf<GalleryImageCategoryCrossRef>()
    val usedTags = mutableSetOf<String>()

    fun categoryFor(root: GalleryCategoryEntity, world: String?, label: String): GalleryCategoryEntity {
        val name = label.trim().replace('/', '∕').replace('／', '∕').take(48)
            .let { if (it in setOf(".", "..")) it.replace('.', '．') else it }
        val siblings = byParent.getOrPut(root.id) { mutableListOf() }
        val key = name.lowercase()
        return siblings.firstOrNull { it.worldId == world && it.name.lowercase() == key }
            ?: siblings.firstOrNull { it.worldId == null && it.name.lowercase() == key }
            ?: GalleryCategoryEntity(
                generateSequence { UUID.randomUUID().toString() }.first { it !in byId },
                name, root.assetType, root.id,
                (siblings.filter { it.worldId == world }.maxOfOrNull { it.sortOrder } ?: -1) + 1,
                false, world,
            ).also { created.add(it); siblings.add(it); byId[it.id] = it }
    }

    for (image in images) {
        val path = byId.galleryPath(image.categoryId)
        val root = path.firstOrNull() ?: continue
        roots[image.id] = root.id
        if (path.size > 1) memberships.add(GalleryImageCategoryCrossRef(image.id, image.categoryId))
        for (tag in assignments[image.id].orEmpty()) {
            val label = tags[tag]?.takeIf { it.isNotBlank() } ?: continue
            usedTags.add(tag)
            memberships.add(GalleryImageCategoryCrossRef(image.id, categoryFor(root, image.worldId, label).id))
        }
    }
    val historical = byId[GalleryAssetType.COMMON_POOL.name]
    if (historical != null) for ((id, label) in tags) {
        if (id !in usedTags && label.isNotBlank()) categoryFor(historical, null, label)
    }
    return GalleryCategoryUpgrade(created, roots, memberships)
}

internal val migrateGalleryCategories = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE gallery_image_categories (
            imageId TEXT NOT NULL, categoryId TEXT NOT NULL, PRIMARY KEY(imageId, categoryId),
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY (categoryId) REFERENCES gallery_categories(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_gallery_image_categories_categoryId ON gallery_image_categories(categoryId)")
        db.execSQL("""CREATE TABLE gallery_character_categories (
            characterId TEXT NOT NULL, categoryId TEXT NOT NULL, PRIMARY KEY(characterId, categoryId),
            FOREIGN KEY (categoryId) REFERENCES gallery_categories(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_gallery_character_categories_categoryId ON gallery_character_categories(categoryId)")
        db.execSQL("""CREATE TABLE gallery_character_image_exclusions (
            characterId TEXT NOT NULL, imageId TEXT NOT NULL, PRIMARY KEY(characterId, imageId),
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_gallery_character_image_exclusions_imageId ON gallery_character_image_exclusions(imageId)")

        val categories = db.query("SELECT id, name, assetType, parentId, sortOrder, isBuiltIn, worldId FROM gallery_categories").use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(GalleryCategoryEntity(cursor.getString(0), cursor.getString(1),
                    cursor.getString(2), cursor.getString(3), cursor.getInt(4), cursor.getInt(5) != 0, cursor.getString(6)))
            }
        }
        val images = db.query("SELECT id, categoryId, worldId FROM gallery_images").use { cursor ->
            buildList { while (cursor.moveToNext()) add(LegacyGalleryImage(cursor.getString(0), cursor.getString(1), cursor.getString(2))) }
        }
        val tags = db.query("SELECT id, name FROM gallery_tags ORDER BY createdAt, id").use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
        }
        val assignments = db.query("SELECT imageId, tagId FROM gallery_image_tags ORDER BY rowid").use { cursor ->
            val rows = mutableMapOf<String, MutableList<String>>()
            while (cursor.moveToNext()) rows.getOrPut(cursor.getString(0)) { mutableListOf() }.add(cursor.getString(1))
            rows
        }
        val upgrade = upgradeGalleryCategories(categories, images, tags, assignments)
        for (category in upgrade.created) {
            db.execSQL("INSERT INTO gallery_categories(id, name, assetType, parentId, sortOrder, isBuiltIn, worldId) VALUES (?, ?, ?, ?, ?, 0, ?)",
                arrayOf(category.id, category.name, category.assetType, category.parentId, category.sortOrder, category.worldId))
        }
        db.compileStatement("UPDATE gallery_images SET categoryId = ? WHERE id = ? AND categoryId <> ?").use { sql ->
            for ((id, root) in upgrade.imageRoots) {
                sql.bindString(1, root)
                sql.bindString(2, id)
                sql.bindString(3, root)
                sql.executeUpdateDelete()
            }
        }
        db.compileStatement("INSERT INTO gallery_image_categories(imageId, categoryId) VALUES (?, ?)").use { sql ->
            for ((image, category) in upgrade.memberships) {
                sql.bindString(1, image)
                sql.bindString(2, category)
                sql.executeInsert()
            }
        }
        db.execSQL("DROP TABLE gallery_image_tags")
        db.execSQL("DROP TABLE gallery_tags")
    }
}
