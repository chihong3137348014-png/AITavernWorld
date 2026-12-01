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
    @Query("UPDATE gallery_images SET categoryId = :destination WHERE categoryId = :from")
    suspend fun moveCategoryImages(from: String, destination: String)

    @Query("SELECT * FROM gallery_images WHERE worldId = :world")
    suspend fun worldImages(world: String): List<GalleryImageEntity>

    @Query("SELECT * FROM gallery_images ORDER BY createdAt DESC, id")
    fun observeImages(): Flow<List<GalleryImageEntity>>
    @Query("SELECT * FROM gallery_images")
    suspend fun images(): List<GalleryImageEntity>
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
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertImage(row: GalleryImageEntity): Long
    @Update
    suspend fun updateImage(row: GalleryImageEntity)
    @Query("DELETE FROM gallery_images WHERE id = :id AND sourceType != 'BUILTIN_ASSET'")
    suspend fun deleteImage(id: String)

    @Query("SELECT * FROM gallery_tags ORDER BY name")
    fun observeTags(): Flow<List<GalleryTagEntity>>
    @Query("SELECT * FROM gallery_tags")
    suspend fun tags(): List<GalleryTagEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(row: GalleryTagEntity): Long
    @Update
    suspend fun updateTag(row: GalleryTagEntity)
    @Query("DELETE FROM gallery_tags WHERE id = :id")
    suspend fun deleteTag(id: String)
    @Query("SELECT * FROM gallery_image_tags")
    fun observeImageTags(): Flow<List<GalleryImageTagCrossRef>>
    @Query("SELECT * FROM gallery_image_tags")
    suspend fun imageTags(): List<GalleryImageTagCrossRef>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun linkTags(rows: List<GalleryImageTagCrossRef>)
    @Query("DELETE FROM gallery_image_tags WHERE imageId = :imageId")
    suspend fun unlinkTags(imageId: String)

    @Query("SELECT * FROM gallery_bindings")
    fun observeBindings(): Flow<List<GalleryBindingEntity>>
    @Query("SELECT * FROM gallery_bindings")
    suspend fun bindings(): List<GalleryBindingEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBinding(row: GalleryBindingEntity)
    @Query("DELETE FROM gallery_bindings WHERE id = :id")
    suspend fun deleteBinding(id: String)

    @Query("SELECT illustration.* FROM message_illustrations illustration JOIN messages message ON message.id = illustration.messageId WHERE illustration.branchId = :branch AND message.is_deleted = 0")
    fun observeIllustrations(branch: String): Flow<List<MessageIllustrationEntity>>
    @Query("SELECT * FROM message_illustrations WHERE messageId = :message ORDER BY paragraphIndex")
    suspend fun illustrations(message: String): List<MessageIllustrationEntity>
    @Query("SELECT * FROM message_illustrations")
    suspend fun illustrations(): List<MessageIllustrationEntity>
    @Query("SELECT illustration.* FROM message_illustrations illustration JOIN messages message ON message.id = illustration.messageId WHERE illustration.branchId = :branch AND message.is_deleted = 0 ORDER BY message.created_at DESC, illustration.paragraphIndex DESC LIMIT 64")
    suspend fun recent(branch: String): List<MessageIllustrationEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIllustrations(rows: List<MessageIllustrationEntity>): List<Long>
    @Query("UPDATE message_illustrations SET imageId = :image, caption = NULL WHERE messageId = :message AND paragraphKey = :key")
    suspend fun replaceIllustration(message: String, key: String, image: String)
    @Query("UPDATE OR IGNORE message_illustrations SET paragraphKey = :replacement, paragraphIndex = :paragraph WHERE messageId = :message AND paragraphKey = :old")
    suspend fun moveIllustration(message: String, old: String, replacement: String, paragraph: Int)
    @Query("DELETE FROM message_illustrations WHERE messageId = :message AND paragraphKey = :key")
    suspend fun removeIllustration(message: String, key: String)
    @Query("SELECT COUNT(*) FROM message_illustrations WHERE imageId = :image")
    suspend fun illustrationReferences(image: String): Int
    @Query("DELETE FROM message_illustrations WHERE branchId IN (SELECT id FROM chat_branches WHERE world_id = :world)")
    suspend fun removeWorldIllustrations(world: String)

    @Query("SELECT * FROM gallery_unlocks")
    fun observeUnlocks(): Flow<List<GalleryUnlockEntity>>
    @Query("SELECT * FROM gallery_unlocks")
    suspend fun unlocks(): List<GalleryUnlockEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlock(row: GalleryUnlockEntity)
}
