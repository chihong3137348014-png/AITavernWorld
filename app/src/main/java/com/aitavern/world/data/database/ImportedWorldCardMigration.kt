package com.aitavern.world.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val migrateImportedWorldCards = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS imported_world_cards (
            world_id TEXT NOT NULL PRIMARY KEY, id TEXT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL,
            personality TEXT NOT NULL, scenario TEXT NOT NULL, first_message TEXT NOT NULL, example_dialogue TEXT NOT NULL,
            system_prompt TEXT, character_book TEXT, avatar_path TEXT, tags TEXT NOT NULL,
            created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, source_json TEXT,
            FOREIGN KEY (world_id) REFERENCES worlds(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_imported_world_cards_id ON imported_world_cards(id)")
        // Old imports stored their runtime card as a library character. Move only cards with
        // a single owner and no other placement, keeping reused library characters intact.
        db.execSQL("""INSERT INTO imported_world_cards (
            world_id, id, name, description, personality, scenario, first_message, example_dialogue,
            system_prompt, character_book, avatar_path, tags, created_at, updated_at, source_json
        ) SELECT placement.world_id, card.id, card.name, card.description, card.personality, card.scenario,
            card.first_message, card.example_dialogue, card.system_prompt, card.character_book, card.avatar_path,
            card.tags, card.created_at, card.updated_at, card.source_json
        FROM characters card JOIN world_characters placement ON placement.character_id = card.id
        JOIN worlds world ON world.id = placement.world_id
        WHERE replace(placement.instance_data, ' ', '') LIKE '%"cardWorld":true%'
            AND NOT EXISTS (SELECT 1 FROM world_characters other WHERE other.character_id = card.id AND other.id != placement.id)
            AND 1 = (SELECT COUNT(*) FROM world_characters local WHERE local.world_id = placement.world_id
                AND replace(local.instance_data, ' ', '') LIKE '%"cardWorld":true%')""")
        db.execSQL("DELETE FROM characters WHERE id IN (SELECT id FROM imported_world_cards)")
    }
}
