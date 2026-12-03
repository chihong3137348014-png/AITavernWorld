package com.aitavern.world.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class GalleryAssetType(val label: String) {
    BACKGROUND("背景图"), CHARACTER("人物图"), CG("剧情 CG"), COMMON_POOL("兜底池");

    val libraryLabel: String get() = when (this) {
        CG -> "CG插画"
        COMMON_POOL -> "历史分类"
        else -> label
    }
}

internal fun GalleryImageEntity.availableIn(world: String?) =
    !archived && (isInPublicPool || (world != null && worldId == world))

internal fun Map<String, GalleryCategoryEntity>.galleryPath(id: String): List<GalleryCategoryEntity> {
    val visited = mutableSetOf<String>()
    return generateSequence(get(id)) { it.parentId?.let(::get) }
        .takeWhile { visited.add(it.id) }.toList().asReversed()
}

enum class GallerySource { BUILTIN_ASSET, LOCAL_COPY, REMOTE_CACHE }

enum class GalleryTarget(val label: String) {
    LOCATION("地点"), CHARACTER("角色"), NPC("剧情人物"), WORLD("世界"), COMMON_ACTION("公共动作"), COMMON_EMOTION("公共情绪"),
}

@Serializable
@Entity(tableName = "gallery_categories", indices = [Index("parentId")])
data class GalleryCategoryEntity(
    @PrimaryKey val id: String, val name: String, val assetType: String,
    val parentId: String?, val sortOrder: Int, val isBuiltIn: Boolean, val worldId: String? = null,
)

@Serializable
@Entity(tableName = "gallery_images", indices = [Index("worldId"), Index("categoryId"), Index("sha256")],
    foreignKeys = [ForeignKey(entity = GalleryCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"])])
data class GalleryImageEntity(
    @PrimaryKey val id: String, val worldId: String?, val categoryId: String, val title: String,
    val sourceType: String, val originalPath: String, val thumbnailPath: String?, val sha256: String,
    val mimeType: String, val width: Int, val height: Int, val fileSize: Long,
    val isCommonFallback: Boolean, val isCollectible: Boolean, val archived: Boolean, val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val isInPublicPool: Boolean = false,
)

@Entity(tableName = "gallery_image_categories", primaryKeys = ["imageId", "categoryId"], indices = [Index("categoryId")],
    foreignKeys = [
        ForeignKey(entity = GalleryImageEntity::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = GalleryCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE),
    ])
data class GalleryImageCategoryCrossRef(val imageId: String, val categoryId: String)

@Entity(tableName = "gallery_character_categories", primaryKeys = ["characterId", "categoryId"], indices = [Index("categoryId")],
    foreignKeys = [
        ForeignKey(entity = GalleryCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE),
    ])
data class GalleryCharacterCategoryEntity(val characterId: String, val categoryId: String)

@Entity(tableName = "gallery_character_image_exclusions", primaryKeys = ["characterId", "imageId"], indices = [Index("imageId")],
    foreignKeys = [
        ForeignKey(entity = GalleryImageEntity::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
    ])
data class GalleryCharacterImageExclusionEntity(val characterId: String, val imageId: String)

@Serializable
@Entity(tableName = "gallery_bindings", indices = [Index("imageId")],
    foreignKeys = [ForeignKey(entity = GalleryImageEntity::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE)])
data class GalleryBindingEntity(
    @PrimaryKey val id: String, val imageId: String, val targetType: String, val targetId: String?,
    val variantKey: String?, val triggerKeywords: String, val actionKeywords: String, val emotionKeywords: String,
    val priority: Int, val isDefault: Boolean,
)

@Serializable
@Entity(tableName = "message_illustrations", primaryKeys = ["messageId", "paragraphKey", "slot"],
    indices = [Index("branchId"), Index("imageId")], foreignKeys = [
        ForeignKey(entity = MessageEntity::class, parentColumns = ["id"], childColumns = ["messageId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = GalleryImageEntity::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
    ])
data class MessageIllustrationEntity(
    val messageId: String, val branchId: String, val paragraphKey: String, val paragraphIndex: Int,
    val imageId: String, val caption: String?, val triggerType: String, val targetId: String?, val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val slot: Int = 0,
)

@Serializable
@Entity(tableName = "gallery_unlocks", primaryKeys = ["worldId", "imageId"], indices = [Index("imageId")], foreignKeys = [
    ForeignKey(entity = WorldEntity::class, parentColumns = ["id"], childColumns = ["worldId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = GalleryImageEntity::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
])
data class GalleryUnlockEntity(val worldId: String, val imageId: String, val unlockedAt: Long)
