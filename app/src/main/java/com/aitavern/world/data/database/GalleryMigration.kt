package com.aitavern.world.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val migrateGallery = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_categories (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL,
            assetType TEXT NOT NULL, parentId TEXT, sortOrder INTEGER NOT NULL, isBuiltIn INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_images (id TEXT NOT NULL PRIMARY KEY, worldId TEXT,
            categoryId TEXT NOT NULL, title TEXT NOT NULL, sourceType TEXT NOT NULL, originalPath TEXT NOT NULL,
            thumbnailPath TEXT, sha256 TEXT NOT NULL, mimeType TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL,
            fileSize INTEGER NOT NULL, isCommonFallback INTEGER NOT NULL, isCollectible INTEGER NOT NULL,
            archived INTEGER NOT NULL, createdAt INTEGER NOT NULL,
            FOREIGN KEY (categoryId) REFERENCES gallery_categories(id) ON UPDATE NO ACTION ON DELETE NO ACTION)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_tags (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL,
            colorHex TEXT, createdAt INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_image_tags (imageId TEXT NOT NULL, tagId TEXT NOT NULL,
            PRIMARY KEY(imageId, tagId), FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY (tagId) REFERENCES gallery_tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_bindings (id TEXT NOT NULL PRIMARY KEY, imageId TEXT NOT NULL,
            targetType TEXT NOT NULL, targetId TEXT, variantKey TEXT, triggerKeywords TEXT NOT NULL,
            actionKeywords TEXT NOT NULL, emotionKeywords TEXT NOT NULL, priority INTEGER NOT NULL, isDefault INTEGER NOT NULL,
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS message_illustrations (messageId TEXT NOT NULL, branchId TEXT NOT NULL,
            paragraphKey TEXT NOT NULL, paragraphIndex INTEGER NOT NULL, imageId TEXT NOT NULL, caption TEXT,
            triggerType TEXT NOT NULL, targetId TEXT, createdAt INTEGER NOT NULL, PRIMARY KEY(messageId, paragraphKey),
            FOREIGN KEY (messageId) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS gallery_unlocks (worldId TEXT NOT NULL, imageId TEXT NOT NULL,
            unlockedAt INTEGER NOT NULL, PRIMARY KEY(worldId, imageId),
            FOREIGN KEY (worldId) REFERENCES worlds(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        val indexes = mapOf("gallery_categories" to listOf("parentId"), "gallery_images" to listOf("worldId", "categoryId", "sha256"),
            "gallery_image_tags" to listOf("tagId"), "gallery_bindings" to listOf("imageId"),
            "message_illustrations" to listOf("branchId", "imageId"), "gallery_unlocks" to listOf("imageId"))
        for ((table, columns) in indexes) for (column in columns)
            db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_$column ON $table($column)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_gallery_tags_name ON gallery_tags(name)")
    }
}
