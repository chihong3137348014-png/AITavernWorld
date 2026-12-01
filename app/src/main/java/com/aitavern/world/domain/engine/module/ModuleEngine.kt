package com.aitavern.world.domain.engine.module

import com.aitavern.world.data.dao.ModuleDao
import com.aitavern.world.data.dao.WorldModuleDao
import com.aitavern.world.data.entity.ModuleEntity
import com.aitavern.world.data.entity.WorldModuleEntity
import com.aitavern.world.domain.engine.event.AppEvent
import com.aitavern.world.domain.engine.event.EventBus
import com.aitavern.world.domain.engine.event.EventListener
import com.aitavern.world.domain.engine.event.EventTypes
import com.aitavern.world.domain.model.ModulePromptContribution
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Module Engine - Manages module lifecycle and execution.
 *
 * Modules extend world functionality. They can be:
 * - AI-generated (shop, quest, crafting systems)
 * - User-created via visual editor
 * - Code-written (HTML/CSS/JS)
 *
 * Lifecycle: Install -> Initialize -> Enable -> (runtime) -> Disable -> Destroy
 *
 * Module instances are world-isolated:
 *   ModuleEntity (library prototype) -> WorldModuleEntity (world instance)
 */
@Singleton
class ModuleEngine @Inject constructor(
    private val moduleDao: ModuleDao,
    private val worldModuleDao: WorldModuleDao,
    private val eventBus: EventBus
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val activationMutex = Mutex()

    // Active module event handlers indexed by worldId
    private val activeHandlers = mutableMapOf<String, MutableMap<String, List<EventListener>>>()

    // ============================================================
    // MODULE LIBRARY MANAGEMENT
    // ============================================================

    /** Create a new module in the library. */
    suspend fun createModule(
        name: String,
        description: String,
        moduleType: String,
        version: String = "1.0.0",
        author: String? = null,
        dataSchema: String? = null,
        uiDefinition: String? = null,
        code: String? = null,
        html: String? = null,
        css: String? = null,
        promptContributions: String? = null,
        eventHandlers: String? = null,
        tags: List<String> = emptyList()
    ): ModuleEntity {
        val now = System.currentTimeMillis()
        val manifest = buildJsonObject {
            put("name", JsonPrimitive(name))
            put("version", JsonPrimitive(version))
            put("type", JsonPrimitive(moduleType))
            if (author != null) put("author", JsonPrimitive(author))
        }
        val entity = ModuleEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            description = description,
            moduleType = moduleType,
            version = version,
            author = author,
            manifest = manifest.toString(),
            dataSchema = dataSchema,
            uiDefinition = uiDefinition,
            code = code,
            html = html,
            css = css,
            promptContributions = promptContributions,
            eventHandlers = eventHandlers,
            tags = tags.joinToString(","),
            createdAt = now,
            updatedAt = now
        )
        moduleDao.insert(entity)
        return entity
    }

    /** Get all modules in the library. */
    fun observeLibraryModules(): Flow<List<ModuleEntity>> = moduleDao.observeAll()

    /** Get modules by type. */
    suspend fun getModulesByType(moduleType: String): List<ModuleEntity> =
        moduleDao.getByType(moduleType)

    // ============================================================
    // WORLD MODULE INSTANCE MANAGEMENT
    // ============================================================

    /**
     * Install a module into a world, creating an independent instance.
     * The instance is a full copy - changes do not affect the library prototype.
     */
    suspend fun installModule(worldId: String, moduleId: String, config: JsonObject? = null): WorldModuleEntity = activationMutex.withLock {
        val module = moduleDao.getById(moduleId)
            ?: throw IllegalArgumentException("Module not found: " + moduleId)

        // Check if already installed
        val existing = worldModuleDao.getInstance(worldId, moduleId)
        if (existing != null) {
            throw IllegalStateException("Module already installed in this world")
        }

        requireNoOtherActiveType(worldId, module.moduleType)

        val now = System.currentTimeMillis()
        val instance = WorldModuleEntity(
            id = UUID.randomUUID().toString(),
            worldId = worldId,
            moduleId = moduleId,
            name = module.name,
            version = module.version,
            isEnabled = true,
            state = "{}",
            config = config?.toString() ?: "{}",
            instanceData = buildJsonObject {
                put("moduleType", JsonPrimitive(module.moduleType))
                if (module.dataSchema != null) put("schema", JsonPrimitive(module.dataSchema))
                if (module.code != null) put("code", JsonPrimitive(module.code))
                if (module.html != null) put("html", JsonPrimitive(module.html))
                if (module.css != null) put("css", JsonPrimitive(module.css))
                if (module.promptContributions != null) put("promptContributions", JsonPrimitive(module.promptContributions))
                if (module.eventHandlers != null) put("eventHandlers", JsonPrimitive(module.eventHandlers))
            }.toString(),
            createdAt = now,
            updatedAt = now
        )
        worldModuleDao.insert(instance)

        // Register event handlers if the module defines any
        registerModuleEventHandlers(worldId, instance)

        eventBus.emit(AppEvent(
            type = EventTypes.MODULE_INSTALLED,
            worldId = worldId,
            data = mapOf("moduleId" to moduleId, "instanceId" to instance.id, "name" to module.name)
        ))

        instance
    }

    /** Uninstall a module instance from a world. */
    suspend fun uninstallModule(worldId: String, instanceId: String) {
        val instance = worldModuleDao.getById(instanceId) ?: return
        unregisterModuleEventHandlers(worldId, instanceId)
        worldModuleDao.delete(instance)

        eventBus.emit(AppEvent(
            type = EventTypes.MODULE_UNINSTALLED,
            worldId = worldId,
            data = mapOf("instanceId" to instanceId, "name" to instance.name)
        ))
    }

    /** Enable/disable a module instance. */
    suspend fun setModuleEnabled(instanceId: String, enabled: Boolean) = activationMutex.withLock {
        val instance = worldModuleDao.getById(instanceId) ?: return@withLock
        if (enabled) requireNoOtherActiveType(instance.worldId, moduleDao.getById(instance.moduleId)?.moduleType
            ?: json.parseToJsonElement(instance.instanceData).jsonObject["moduleType"]?.jsonPrimitive?.contentOrNull.orEmpty(), instance.id)
        worldModuleDao.update(instance.copy(
            isEnabled = enabled,
            updatedAt = System.currentTimeMillis()
        ))
    }

    private suspend fun requireNoOtherActiveType(worldId: String, type: String, except: String? = null) {
        if (type !in com.aitavern.world.domain.model.WorkshopDraft.MODULE_TYPES) return
        for (other in worldModuleDao.getEnabled(worldId).filter { it.id != except }) {
            val otherType = moduleDao.getById(other.moduleId)?.moduleType ?: runCatching {
                json.parseToJsonElement(other.instanceData).jsonObject["moduleType"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            require(otherType != type) { "这个世界已启用同类功能，请先停用原版本，再启用新模块" }
        }
    }

    /** Get enabled modules for a world. */
    suspend fun getEnabledModules(worldId: String): List<WorldModuleEntity> =
        worldModuleDao.getEnabled(worldId)

    /** Observe world modules reactively. */
    fun observeWorldModules(worldId: String): Flow<List<WorldModuleEntity>> =
        worldModuleDao.observeByWorld(worldId)

    /** Update a module instance's state (runtime data). */
    suspend fun updateModuleState(instanceId: String, newState: JsonObject) {
        val instance = worldModuleDao.getById(instanceId) ?: return
        worldModuleDao.update(instance.copy(
            state = newState.toString(),
            updatedAt = System.currentTimeMillis()
        ))
    }

    // ============================================================
    // PROMPT CONTRIBUTIONS
    // ============================================================

    /**
     * Get prompt contributions from all enabled modules in a world.
     * These are injected into the AI prompt by the PromptEngine.
     */
    suspend fun getPromptContributions(worldId: String): List<ModulePromptContribution> {
        val enabledModules = worldModuleDao.getEnabled(worldId)
        val contributions = mutableListOf<ModulePromptContribution>()

        for (instance in enabledModules) {
            val instanceData = try {
                json.decodeFromString<JsonObject>(instance.instanceData)
            } catch (e: Exception) { continue }

            val promptData = instanceData["promptContributions"]?.jsonPrimitive?.contentOrNull
                ?: continue

            contributions.add(ModulePromptContribution(
                moduleId = instance.id,
                moduleName = instance.name,
                content = promptData,
                priority = 50,
                tokenCount = promptData.length / 4 + 1
            ))
        }

        return contributions
    }

    // ============================================================
    // MODULE UI
    // ============================================================

    /**
     * Get the HTML content for a module's custom UI.
     * Returns null if the module uses standard UI components.
     */
    suspend fun getModuleHtml(instanceId: String): String? {
        val instance = worldModuleDao.getById(instanceId) ?: return null
        val instanceData = try {
            json.decodeFromString<JsonObject>(instance.instanceData)
        } catch (e: Exception) { return null }

        return instanceData["html"]?.jsonPrimitive?.contentOrNull
    }

    /**
     * Get the CSS for a module's custom UI.
     */
    suspend fun getModuleCss(instanceId: String): String? {
        val instance = worldModuleDao.getById(instanceId) ?: return null
        val instanceData = try {
            json.decodeFromString<JsonObject>(instance.instanceData)
        } catch (e: Exception) { return null }

        return instanceData["css"]?.jsonPrimitive?.contentOrNull
    }

    /**
     * Get the JavaScript code for a module.
     */
    suspend fun getModuleCode(instanceId: String): String? {
        val instance = worldModuleDao.getById(instanceId) ?: return null
        val instanceData = try {
            json.decodeFromString<JsonObject>(instance.instanceData)
        } catch (e: Exception) { return null }

        return instanceData["code"]?.jsonPrimitive?.contentOrNull
    }

    // ============================================================
    // EVENT HANDLERS
    // ============================================================

    private suspend fun registerModuleEventHandlers(worldId: String, instance: WorldModuleEntity) {
        val instanceData = try {
            json.decodeFromString<JsonObject>(instance.instanceData)
        } catch (e: Exception) { return }

        val handlersJson = instanceData["eventHandlers"]?.jsonPrimitive?.contentOrNull ?: return
        val handlers = try {
            json.decodeFromString<Map<String, String>>(handlersJson)
        } catch (e: Exception) { return }

        val worldHandlers = activeHandlers.getOrPut(worldId) { mutableMapOf() }

        for ((eventType, _) in handlers) {
            val listener = EventListener { event ->
                if (event.worldId == worldId) {
                    handleModuleEvent(instance.id, eventType, event)
                }
            }
            val existing = worldHandlers.getOrPut(instance.id) { emptyList() }
            worldHandlers[instance.id] = existing + listener
            eventBus.subscribe(eventType, listener)
        }
    }

    private fun unregisterModuleEventHandlers(worldId: String, instanceId: String) {
        activeHandlers[worldId]?.remove(instanceId)
    }

    private suspend fun handleModuleEvent(instanceId: String, eventType: String, event: AppEvent) {
        // Module event handling - the module's code would process this
        // For now, log and update module state with event data
        val instance = worldModuleDao.getById(instanceId) ?: return
        val currentState = try {
            json.decodeFromString<JsonObject>(instance.state)
        } catch (e: Exception) { buildJsonObject {} }

        val updatedState = buildJsonObject {
            currentState.forEach { (k, v) -> put(k, v) }
            put("lastEvent", JsonPrimitive(eventType))
            put("lastEventTimestamp", JsonPrimitive(event.timestamp))
        }

        worldModuleDao.update(instance.copy(
            state = updatedState.toString(),
            updatedAt = System.currentTimeMillis()
        ))
    }

    // ============================================================
    // MODULE IMPORT / EXPORT
    // ============================================================

    /**
     * Export a module from the library as JSON.
     */
    suspend fun exportModule(moduleId: String): String? {
        val module = moduleDao.getById(moduleId) ?: return null
        return json.encodeToString(module)
    }

    /**
     * Import a module into the library from JSON.
     */
    suspend fun importModule(jsonStr: String): ModuleEntity {
        val module = json.decodeFromString<ModuleEntity>(jsonStr)
        val withNewId = module.copy(
            id = UUID.randomUUID().toString(),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        moduleDao.insert(withNewId)
        return withNewId
    }
}
