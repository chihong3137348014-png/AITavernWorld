package com.aitavern.world.domain.model

data class ItemOrigin(val messageId: String, val chapter: Int, val quantity: Int, val timestamp: Long, val excerpt: String)
data class OwnedItem(val id: String, val name: String, val description: String, val quantity: Int,
    val category: String = "", val quality: String = "", val origins: List<ItemOrigin> = emptyList(), val fromStory: Boolean = false)
data class InventoryState(val balance: Double = 0.0, val items: List<OwnedItem> = emptyList(), val readError: String? = null,
    val branchId: String? = null, val branchName: String = "", val gameplay: GameplayState = GameplayState())
