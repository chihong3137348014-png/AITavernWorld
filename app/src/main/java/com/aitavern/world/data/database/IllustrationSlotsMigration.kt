package com.aitavern.world.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val migrateIllustrationSlots = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE message_illustrations_v9 (messageId TEXT NOT NULL, branchId TEXT NOT NULL,
            paragraphKey TEXT NOT NULL, paragraphIndex INTEGER NOT NULL, imageId TEXT NOT NULL, caption TEXT,
            triggerType TEXT NOT NULL, targetId TEXT, createdAt INTEGER NOT NULL, slot INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY(messageId, paragraphKey, slot),
            FOREIGN KEY (messageId) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY (imageId) REFERENCES gallery_images(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""INSERT INTO message_illustrations_v9
            (messageId, branchId, paragraphKey, paragraphIndex, imageId, caption, triggerType, targetId, createdAt)
            SELECT messageId, branchId, paragraphKey, paragraphIndex, imageId, caption, triggerType, targetId, createdAt
            FROM message_illustrations""")
        db.execSQL("DROP TABLE message_illustrations")
        db.execSQL("ALTER TABLE message_illustrations_v9 RENAME TO message_illustrations")
        db.execSQL("CREATE INDEX index_message_illustrations_branchId ON message_illustrations(branchId)")
        db.execSQL("CREATE INDEX index_message_illustrations_imageId ON message_illustrations(imageId)")
    }
}
