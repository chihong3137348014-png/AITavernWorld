package com.aitavern.world.util

import java.util.UUID

/**
 * Centralized ID generation to ensure consistency.
 */
object IdGenerator {
    fun generate(): String = UUID.randomUUID().toString()
    fun shortId(): String = UUID.randomUUID().toString().take(8)
}
