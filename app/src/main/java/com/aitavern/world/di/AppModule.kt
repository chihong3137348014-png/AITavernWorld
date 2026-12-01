package com.aitavern.world.di

import android.content.Context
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
import com.aitavern.world.data.database.AppDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt dependency injection module for the AI Tavern World application.
 *
 * Provides the Room database singleton and all 21 DAO instances.
 * Repositories and engine classes use @Inject constructor and are
 * auto-provided by Hilt without explicit @Provides declarations.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // ──────────────────────────────────────────────
    //  Database
    // ──────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return AppDatabase.getInstance(context)
    }

    // ──────────────────────────────────────────────
    //  DAOs — World & State
    // ──────────────────────────────────────────────

    @Provides
    fun provideWorldDao(database: AppDatabase): WorldDao {
        return database.worldDao()
    }

    @Provides
    fun provideWorldStateDao(database: AppDatabase): WorldStateDao {
        return database.worldStateDao()
    }

    @Provides
    fun provideWorldVersionDao(database: AppDatabase): WorldVersionDao {
        return database.worldVersionDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Characters & NPCs
    // ──────────────────────────────────────────────

    @Provides
    fun provideCharacterDao(database: AppDatabase): CharacterDao {
        return database.characterDao()
    }

    @Provides
    fun provideWorldCharacterDao(database: AppDatabase): WorldCharacterDao {
        return database.worldCharacterDao()
    }

    @Provides
    fun provideNPCDao(database: AppDatabase): NPCDao {
        return database.npcDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Locations & Maps
    // ──────────────────────────────────────────────

    @Provides
    fun provideLocationDao(database: AppDatabase): LocationDao {
        return database.locationDao()
    }

    @Provides
    fun provideMapDao(database: AppDatabase): MapDao {
        return database.mapDao()
    }

    @Provides
    fun provideRegionDao(database: AppDatabase): RegionDao {
        return database.regionDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Chat & Messages
    // ──────────────────────────────────────────────

    @Provides
    fun provideMessageDao(database: AppDatabase): MessageDao {
        return database.messageDao()
    }

    @Provides
    fun provideChatBranchDao(database: AppDatabase): ChatBranchDao {
        return database.chatBranchDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Memory & State Tracking
    // ──────────────────────────────────────────────

    @Provides
    fun provideMemoryDao(database: AppDatabase): MemoryDao {
        return database.memoryDao()
    }

    @Provides
    fun provideVariableDao(database: AppDatabase): VariableDao {
        return database.variableDao()
    }

    @Provides
    fun provideEventDao(database: AppDatabase): EventDao {
        return database.eventDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Modules & Extensions
    // ──────────────────────────────────────────────

    @Provides
    fun provideModuleDao(database: AppDatabase): ModuleDao {
        return database.moduleDao()
    }

    @Provides
    fun provideWorldModuleDao(database: AppDatabase): WorldModuleDao {
        return database.worldModuleDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Configuration & Resources
    // ──────────────────────────────────────────────

    @Provides
    fun providePresetDao(database: AppDatabase): PresetDao {
        return database.presetDao()
    }

    @Provides
    fun provideAIProviderDao(database: AppDatabase): AIProviderDao {
        return database.aiProviderDao()
    }

    @Provides
    fun provideResourceDao(database: AppDatabase): ResourceDao {
        return database.resourceDao()
    }

    // ──────────────────────────────────────────────
    //  DAOs — Worldbook / Lorebook
    // ──────────────────────────────────────────────

    @Provides
    fun provideWorldbookEntryDao(database: AppDatabase): WorldbookEntryDao {
        return database.worldbookEntryDao()
    }

    @Provides
    fun provideWorldbookActivationDao(database: AppDatabase): WorldbookActivationDao {
        return database.worldbookActivationDao()
    }
}
