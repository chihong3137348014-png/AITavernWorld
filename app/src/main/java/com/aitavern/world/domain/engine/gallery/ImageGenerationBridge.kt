package com.aitavern.world.domain.engine.gallery

import com.aitavern.world.data.entity.GalleryImageEntity

/** An image provider may pass its result through the same import and attachment path as local media. */
interface ImageGenerationBridge {
    suspend fun createForParagraph(worldId: String, messageId: String, paragraphKey: String, prompt: String): GalleryImageEntity
}
