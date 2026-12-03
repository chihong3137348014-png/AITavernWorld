package com.aitavern.world.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aitavern.world.data.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GalleryDao {
    @Query("SELECT * FROM gallery_categories ORDER BY sortOrder, name")
    fun observeCategories(): Flow<List<GalleryCategoryEntity>>
    @Query("SELECT * FROM gallery_categories ORDER BY sortOrder, name")
    suspend fun categories(): List<GalleryCategoryEntity>
    @Query("SELECT * FROM gallery_categories WHERE id = :id")
    suspend fun category(id: String): GalleryCategoryEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategories(rows: List<GalleryCategoryEntity>)
    @Update
    suspend fun updateCategory(row: GalleryCategoryEntity)
    @Query("DELETE FROM gallery_categories WHERE id = :id AND parentId IS NOT NULL")
    suspend fun deleteCategory(id: String)

    @Query("SELECT * FROM gallery_images WHERE worldId = :world")
    suspend fun worldImages(world: String): List<GalleryImageEntity>

    @Query("SELECT * FROM gallery_images ORDER BY createdAt DESC, id")
    fun observeImages(): Flow<List<GalleryImageEntity>>
    @Query("SELECT * FROM gallery_images")
    suspend fun images(): List<GalleryImageEntity>
    @Query("SELECT title FROM gallery_images WHERE substr(title, 1, length(:prefix)) = :prefix COLLATE NOCASE")
    suspend fun titlesWithPrefix(prefix: String): List<String>
    @Query("SELECT * FROM gallery_images WHERE archived = 0 AND (worldId = :world OR isInPublicPool = 1)")
    suspend fun availableImages(world: String): List<GalleryImageEntity>
    @Query("SELECT * FROM gallery_images WHERE id = :id")
    suspend fun image(id: String): GalleryImageEntity?
    @Query("""
        SELECT * FROM gallery_images
        WHERE sha256 = :hash AND sourceType != 'BUILTIN_ASSET' AND worldId IS :worldId
            AND categoryId = :categoryId AND archived = 0
            AND (:worldId IS NOT NULL OR isInPublicPool = :publicPool)
        LIMIT 1
    """)
    suspend fun existingImport(hash: String, worldId: String?, categoryId: String, publicPool: Boolean): GalleryImageEntity?
    @Query("SELECT COUNT(*) FROM gallery_images WHERE originalPath = :path AND sourceType != 'BUILTIN_ASSET'")
    suspend fun fileReferences(path: String): Int
    @Query("SELECT COUNT(*) FROM gallery_images WHERE sha256 = :hash AND sourceType != 'BUILTIN_ASSET'")
    suspend fun contentReferences(hash: String): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertImage(row: GalleryImageEntity): Long
    @Update
    suspend fun updateImage(row: GalleryImageEntity)
    @Query("DELETE FROM gallery_images WHERE id = :id AND sourceType != 'BUILTIN_ASSET'")
    suspend fun deleteImage(id: String)

    @Query("SELECT * FROM gallery_image_categories ORDER BY rowid")
    fun observeImageCategories(): Flow<List<GalleryImageCategoryCrossRef>>
    @Query("SELECT * FROM gallery_image_categories ORDER BY rowid")
    suspend fun imageCategories(): List<GalleryImageCategoryCrossRef>
    @Query("SELECT categoryId FROM gallery_image_categories WHERE imageId = :imageId ORDER BY rowid")
    suspend fun categoryIds(imageId: String): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun linkCategories(rows: List<GalleryImageCategoryCrossRef>)
    @Query("DELETE FROM gallery_image_categories WHERE imageId = :imageId")
    suspend fun unlinkCategories(imageId: String)

    @Query("SELECT * FROM gallery_character_categories ORDER BY rowid")
    fun observeCharacterCategories(): Flow<List<GalleryCharacterCategoryEntity>>
    @Query("SELECT * FROM gallery_character_categories ORDER BY rowid")
    suspend fun characterCategories(): List<GalleryCharacterCategoryEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun bindCharacterCategories(rows: List<GalleryCharacterCategoryEntity>)
    @Query("DELETE FROM gallery_character_categories WHERE characterId = :characterId AND categoryId = :categoryId")
    suspend fun unbindCharacterCategory(characterId: String, categoryId: String)
    @Query("SELECT * FROM gallery_character_image_exclusions")
    suspend fun characterImageExclusions(): List<GalleryCharacterImageExclusionEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun excludeCharacterImage(row: GalleryCharacterImageExclusionEntity)
    @Query("DELETE FROM gallery_character_image_exclusions WHERE characterId = :characterId AND imageId = :imageId")
    suspend fun includeCharacterImage(characterId: String, imageId: String)
    @Query("DELETE FROM gallery_bindings WHERE targetType = 'CHARACTER' AND targetId = :characterId AND imageId = :imageId")
    suspend fun unbindCharacterImage(characterId: String, imageId: String)
    @Query(CHARACTER_GALLERY_QUERY)
    fun observeCharacterImages(characterId: String): Flow<List<GalleryImageEntity>>
    @Query(CHARACTER_GALLERY_QUERY)
    suspend fun characterImages(characterId: String): List<GalleryImageEntity>

    @Query("SELECT * FROM gallery_bindings")
    fun observeBindings(): Flow<List<GalleryBindingEntity>>
    @Query("SELECT * FROM gallery_bindings")
    suspend fun bindings(): List<GalleryBindingEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBinding(row: GalleryBindingEntity)
    @Query("DELETE FROM gallery_bindings WHERE id = :id")
    suspend fun deleteBinding(id: String)

    @Query("SELECT illustration.* FROM message_illustrations illustration JOIN messages message ON message.id = illustration.messageId WHERE illustration.branchId = :branch AND message.is_deleted = 0 ORDER BY illustration.paragraphIndex, illustration.slot")
    fun observeIllustrations(branch: String): Flow<List<MessageIllustrationEntity>>
    @Query("SELECT * FROM message_illustrations WHERE messageId = :message ORDER BY paragraphIndex, slot")
    suspend fun illustrations(message: String): List<MessageIllustrationEntity>
    @Query("SELECT * FROM message_illustrations")
    suspend fun illustrations(): List<MessageIllustrationEntity>
    @Query("SELECT illustration.* FROM message_illustrations illustration JOIN messages message ON message.id = illustration.messageId WHERE illustration.branchId = :branch AND message.is_deleted = 0 ORDER BY message.created_at DESC, illustration.paragraphIndex DESC LIMIT 64")
    suspend fun recent(branch: String): List<MessageIllustrationEntity>
    @Query("""SELECT illustration.* FROM message_illustrations illustration
        JOIN messages message ON message.id = illustration.messageId
        WHERE illustration.branchId = :branch AND message.is_deleted = 0 AND illustration.triggerType = 'AI_CALL'
        ORDER BY illustration.createdAt DESC, illustration.rowid DESC""")
    suspend fun aiHistory(branch: String): List<MessageIllustrationEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIllustrations(rows: List<MessageIllustrationEntity>): List<Long>
    @Query("UPDATE message_illustrations SET imageId = :image, caption = NULL WHERE messageId = :message AND paragraphKey = :key AND slot = :slot")
    suspend fun replaceIllustration(message: String, key: String, image: String, slot: Int = 0)
    @Query("UPDATE OR IGNORE message_illustrations SET paragraphKey = :replacement, paragraphIndex = :paragraph WHERE messageId = :message AND paragraphKey = :old")
    suspend fun moveIllustration(message: String, old: String, replacement: String, paragraph: Int)
    @Query("DELETE FROM message_illustrations WHERE messageId = :message AND paragraphKey = :key AND slot = :slot")
    suspend fun removeIllustration(message: String, key: String, slot: Int = 0)
    @Query("DELETE FROM message_illustrations WHERE branchId IN (SELECT id FROM chat_branches WHERE world_id = :world)")
    suspend fun removeWorldIllustrations(world: String)

    @Query("SELECT * FROM gallery_unlocks")
    fun observeUnlocks(): Flow<List<GalleryUnlockEntity>>
    @Query("SELECT * FROM gallery_unlocks")
    suspend fun unlocks(): List<GalleryUnlockEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlock(row: GalleryUnlockEntity)
}

private const val CHARACTER_GALLERY_QUERY = """
    WITH RECURSIVE boundCategories(id) AS (
        SELECT categoryId FROM gallery_character_categories WHERE characterId = :characterId
        UNION
        SELECT child.id FROM gallery_categories child JOIN boundCategories parent ON child.parentId = parent.id
    )
    SELECT image.* FROM gallery_images image
    WHERE image.archived = 0 AND (
        EXISTS (SELECT 1 FROM gallery_bindings binding
            WHERE binding.imageId = image.id AND binding.targetType = 'CHARACTER' AND binding.targetId = :characterId)
        OR (EXISTS (SELECT 1 FROM gallery_image_categories membership
            JOIN boundCategories binding ON binding.id = membership.categoryId
            WHERE membership.imageId = image.id)
            AND NOT EXISTS (SELECT 1 FROM gallery_character_image_exclusions exclusion
                WHERE exclusion.imageId = image.id AND exclusion.characterId = :characterId))
    )
    ORDER BY image.createdAt, image.id
"""
