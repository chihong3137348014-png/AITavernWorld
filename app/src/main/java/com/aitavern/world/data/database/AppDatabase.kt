package com.aitavern.world.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.aitavern.world.data.dao.AIProviderDao
import com.aitavern.world.data.dao.CharacterDao
import com.aitavern.world.data.dao.ChatBranchDao
import com.aitavern.world.data.dao.EventDao
import com.aitavern.world.data.dao.LocationDao
import com.aitavern.world.data.dao.MapDao
import com.aitavern.world.data.dao.MemoryDao
import com.aitavern.world.data.dao.MessageDao
import com.aitavern.world.data.dao.ModuleDao
import com.aitavern.world.data.dao.NPCDao
import com.aitavern.world.data.dao.PresetDao
import com.aitavern.world.data.dao.RegionDao
import com.aitavern.world.data.dao.ResourceDao
import com.aitavern.world.data.dao.VariableDao
import com.aitavern.world.data.dao.WorldCharacterDao
import com.aitavern.world.data.dao.WorldDao
import com.aitavern.world.data.dao.WorldModuleDao
import com.aitavern.world.data.dao.WorldStateDao
import com.aitavern.world.data.dao.WorldVersionDao
import com.aitavern.world.data.dao.WorldbookActivationDao
import com.aitavern.world.data.dao.WorldbookEntryDao
import com.aitavern.world.data.entity.AIProviderEntity
import com.aitavern.world.data.entity.CharacterEntity
import com.aitavern.world.data.entity.ChatBranchEntity
import com.aitavern.world.data.entity.EventEntity
import com.aitavern.world.data.entity.LocationEntity
import com.aitavern.world.data.entity.MapEntity
import com.aitavern.world.data.entity.MemoryEntity
import com.aitavern.world.data.entity.MessageEntity
import com.aitavern.world.data.entity.ModuleEntity
import com.aitavern.world.data.entity.NPCEntity
import com.aitavern.world.data.entity.PresetEntity
import com.aitavern.world.data.entity.RegionEntity
import com.aitavern.world.data.entity.ResourceEntity
import com.aitavern.world.data.entity.VariableEntity
import com.aitavern.world.data.entity.WorldCharacterEntity
import com.aitavern.world.data.entity.WorldEntity
import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.data.entity.WorldStateEntity
import com.aitavern.world.data.entity.WorldVersionEntity
import com.aitavern.world.data.entity.WorldbookActivationEntity
import com.aitavern.world.data.entity.WorldbookEntryEntity

@Database(
    entities = [
        WorldEntity::class,
        com.aitavern.world.data.entity.TagEntity::class,
        com.aitavern.world.data.entity.TagCrossRef::class,
        WorldStateEntity::class,
        WorldVersionEntity::class,
        CharacterEntity::class,
        com.aitavern.world.data.entity.ImportedWorldCardEntity::class,
        com.aitavern.world.data.entity.GalleryCategoryEntity::class,
        com.aitavern.world.data.entity.GalleryImageEntity::class,
        com.aitavern.world.data.entity.GalleryImageCategoryCrossRef::class,
        com.aitavern.world.data.entity.GalleryCharacterCategoryEntity::class,
        com.aitavern.world.data.entity.GalleryCharacterImageExclusionEntity::class,
        com.aitavern.world.data.entity.GalleryBindingEntity::class,
        com.aitavern.world.data.entity.MessageIllustrationEntity::class,
        com.aitavern.world.data.entity.GalleryUnlockEntity::class,
        WorldCharacterEntity::class,
        NPCEntity::class,
        MemoryEntity::class,
        VariableEntity::class,
        EventEntity::class,
        ModuleEntity::class,
        WorldModuleEntity::class,
        PresetEntity::class,
        AIProviderEntity::class,
        ResourceEntity::class,
        WorldbookEntryEntity::class,
        WorldbookActivationEntity::class,
        LocationEntity::class,
        MapEntity::class,
        RegionEntity::class,
        MessageEntity::class,
        ChatBranchEntity::class,
        com.aitavern.world.data.entity.WorldbookDocumentEntity::class,
    ],
    version = 10,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun worldbookDocumentDao(): com.aitavern.world.data.dao.WorldbookDocumentDao
    abstract fun tagDao(): com.aitavern.world.data.dao.TagDao
    abstract fun galleryDao(): com.aitavern.world.data.dao.GalleryDao

    abstract fun worldDao(): WorldDao
    abstract fun worldStateDao(): WorldStateDao
    abstract fun worldVersionDao(): WorldVersionDao
    abstract fun characterDao(): CharacterDao
    abstract fun worldCharacterDao(): WorldCharacterDao
    abstract fun npcDao(): NPCDao
    abstract fun memoryDao(): MemoryDao
    abstract fun variableDao(): VariableDao
    abstract fun eventDao(): EventDao
    abstract fun moduleDao(): ModuleDao
    abstract fun worldModuleDao(): WorldModuleDao
    abstract fun presetDao(): PresetDao
    abstract fun aiProviderDao(): AIProviderDao
    abstract fun resourceDao(): ResourceDao
    abstract fun worldbookEntryDao(): WorldbookEntryDao
    abstract fun worldbookActivationDao(): WorldbookActivationDao
    abstract fun locationDao(): LocationDao
    abstract fun mapDao(): MapDao
    abstract fun regionDao(): RegionDao
    abstract fun messageDao(): MessageDao
    abstract fun chatBranchDao(): ChatBranchDao

    companion object {

        private const val DATABASE_NAME = "aitavern_world.db"
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE worldbook_documents ADD COLUMN sourceBookId TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE characters ADD COLUMN source_json TEXT")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(object : androidx.room.migration.Migration(2, 3) {
                    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE presets ADD COLUMN sourceJson TEXT")
                        db.execSQL("CREATE TABLE IF NOT EXISTS worldbook_documents (id TEXT NOT NULL PRIMARY KEY, worldId TEXT NOT NULL, name TEXT NOT NULL, sourceJson TEXT NOT NULL, entryIds TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                    }
                })
                .addMigrations(MIGRATION_3_4)
                .addMigrations(MIGRATION_4_5)
                .addMigrations(migrateImportedWorldCards)
                .addMigrations(migrateGallery, migrateProductGallery(context.applicationContext), migrateIllustrationSlots, migrateGalleryCategories)
                .build()
        }
    }
}
