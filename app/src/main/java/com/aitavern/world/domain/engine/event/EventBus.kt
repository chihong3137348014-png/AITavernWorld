package com.aitavern.world.domain.engine.event

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified Event Bus for the entire application.
 * All engines, UI, modules, and AI can subscribe to events.
 * Events are typed and carry structured data.
 */
@Singleton
class EventBus @Inject constructor() {

    private val _events = MutableSharedFlow<AppEvent>(
        replay = 0,
        extraBufferCapacity = 256
    )
    val events: SharedFlow<AppEvent> = _events.asSharedFlow()

    private val listeners = mutableMapOf<String, MutableList<EventListener>>()
    private val mutex = Mutex()

    /**
     * Emit an event to all subscribers.
     */
    suspend fun emit(event: AppEvent) {
        _events.emit(event)
        notifyListeners(event)
    }

    /**
     * Register a listener for a specific event type.
     */
    suspend fun subscribe(eventType: String, listener: EventListener): String {
        val listenerId = java.util.UUID.randomUUID().toString()
        mutex.withLock {
            listeners.getOrPut(eventType) { mutableListOf() }.add(listener)
        }
        return listenerId
    }

    /**
     * Unsubscribe a listener.
     */
    suspend fun unsubscribe(eventType: String, listener: EventListener) {
        mutex.withLock {
            listeners[eventType]?.remove(listener)
        }
    }

    private suspend fun notifyListeners(event: AppEvent) {
        val typeListeners = mutex.withLock {
            listeners[event.type]?.toList() ?: emptyList()
        }
        for (listener in typeListeners) {
            try {
                listener.onEvent(event)
            } catch (e: Exception) {
                // Log but don't crash - one listener failure shouldn't break others
                android.util.Log.e("EventBus", "Listener error for ${event.type}", e)
            }
        }
    }
}

/**
 * Application-level event.
 */
data class AppEvent(
    val id: String = java.util.UUID.randomUUID().toString(),
    val type: String,
    val worldId: String? = null,
    val data: Map<String, Any?> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Event type constants.
 */
object EventTypes {
    const val MESSAGE_CREATED = "MESSAGE_CREATED"
    const val AI_GENERATION_STARTED = "AI_GENERATION_STARTED"
    const val AI_GENERATION_COMPLETED = "AI_GENERATION_COMPLETED"
    const val AI_GENERATION_FAILED = "AI_GENERATION_FAILED"
    const val AI_GENERATION_CANCELLED = "AI_GENERATION_CANCELLED"
    const val CHARACTER_CREATED = "CHARACTER_CREATED"
    const val CHARACTER_UPDATED = "CHARACTER_UPDATED"
    const val CHARACTER_DELETED = "CHARACTER_DELETED"
    const val NPC_CREATED = "NPC_CREATED"
    const val NPC_UPDATED = "NPC_UPDATED"
    const val LOCATION_CREATED = "LOCATION_CREATED"
    const val LOCATION_UPDATED = "LOCATION_UPDATED"
    const val ITEM_GAINED = "ITEM_GAINED"
    const val ITEM_LOST = "ITEM_LOST"
    const val CURRENCY_CHANGED = "CURRENCY_CHANGED"
    const val PURCHASE = "PURCHASE"
    const val QUEST_CREATED = "QUEST_CREATED"
    const val QUEST_COMPLETED = "QUEST_COMPLETED"
    const val MOVEMENT = "MOVEMENT"
    const val RELATIONSHIP_CHANGED = "RELATIONSHIP_CHANGED"
    const val WORLD_STATE_CHANGED = "WORLD_STATE_CHANGED"
    const val MODULE_INSTALLED = "MODULE_INSTALLED"
    const val MODULE_UPDATED = "MODULE_UPDATED"
    const val MODULE_UNINSTALLED = "MODULE_UNINSTALLED"
    const val MEMORY_UPDATED = "MEMORY_UPDATED"
    const val WORLD_BRANCH_CREATED = "WORLD_BRANCH_CREATED"
    const val WORLD_VERSION_CREATED = "WORLD_VERSION_CREATED"
    const val VARIABLE_CHANGED = "VARIABLE_CHANGED"
    const val WORLDBOOK_ENTRY_CREATED = "WORLDBOOK_ENTRY_CREATED"
    const val WORLDBOOK_ENTRY_UPDATED = "WORLDBOOK_ENTRY_UPDATED"
}

/**
 * Listener interface for event subscriptions.
 */
fun interface EventListener {
    suspend fun onEvent(event: AppEvent)
}
