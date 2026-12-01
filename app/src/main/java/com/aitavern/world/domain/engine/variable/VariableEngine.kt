package com.aitavern.world.domain.engine.variable

import com.aitavern.world.data.dao.VariableDao
import com.aitavern.world.data.entity.VariableEntity
import com.aitavern.world.domain.model.VariableValue
import kotlinx.serialization.json.*
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Variable Engine - Manages typed variables scoped to worlds.
 *
 * Variables are world-isolated. Supports:
 * - Scopes: GLOBAL, WORLD, LOCATION, CHARACTER, NPC, MODULE, TEMPORARY
 * - Types: STRING, NUMBER, BOOLEAN, ARRAY, OBJECT
 * - Operations: get, set, increment, decrement, evaluate conditions
 *
 * All mutations should go through WorldStateEngine for proper tracking.
 * This engine provides read access and evaluation utilities.
 */
@Singleton
class VariableEngine @Inject constructor(
    private val variableDao: VariableDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    // ==========================================
    // READ OPERATIONS
    // ==========================================

    /**
     * Get a variable value by name within a world.
     */
    suspend fun get(worldId: String, name: String): VariableValue? {
        val entity = variableDao.getByName(worldId, name) ?: return null
        return toVariableValue(entity)
    }

    /**
     * Get a numeric variable value, defaulting to 0 if not found.
     */
    suspend fun getNumber(worldId: String, name: String): Double {
        val entity = variableDao.getByName(worldId, name)
        return entity?.value?.toDoubleOrNull() ?: 0.0
    }

    /**
     * Get a string variable value, defaulting to empty string if not found.
     */
    suspend fun getString(worldId: String, name: String): String {
        val entity = variableDao.getByName(worldId, name)
        return entity?.value ?: ""
    }

    /**
     * Get a boolean variable value, defaulting to false if not found.
     */
    suspend fun getBoolean(worldId: String, name: String): Boolean {
        val entity = variableDao.getByName(worldId, name)
        return entity?.value?.toBooleanStrictOrNull() ?: false
    }

    /**
     * Get all variables for a world.
     */
    suspend fun getAllForWorld(worldId: String): Map<String, VariableValue> {
        val entities = variableDao.getByScope(worldId, "WORLD", null)
        return entities.associate { it.name to toVariableValue(it) }
    }

    /**
     * Get variables by scope.
     */
    suspend fun getByScope(worldId: String, scope: String, scopeId: String? = null): Map<String, VariableValue> {
        val entities = variableDao.getByScope(worldId, scope, scopeId)
        return entities.associate { it.name to toVariableValue(it) }
    }

    /**
     * Get all variables for a character in a world.
     */
    suspend fun getCharacterVariables(worldId: String, characterId: String): Map<String, VariableValue> {
        return getByScope(worldId, "CHARACTER", characterId)
    }

    // ==========================================
    // CONDITION EVALUATION
    // ==========================================

    /**
     * Evaluate a condition expression against world variables.
     * Supports: ==, !=, >, <, >=, <=
     *
     * Examples:
     * - "player.gold > 500"
     * - "relationship.alice >= 50"
     * - "quest.main.status == COMPLETED"
     * - "player.hasKey == true"
     */
    suspend fun evaluateCondition(worldId: String, condition: String): Boolean {
        val trimmed = condition.trim()

        // Parse the condition
        val operators = listOf(">=", "<=", "!=", "==", ">", "<")
        for (op in operators) {
            val parts = trimmed.split(op, limit = 2)
            if (parts.size == 2) {
                val varName = parts[0].trim()
                val compareValue = parts[1].trim()
                val actualValue = variableDao.getByName(worldId, varName)?.value ?: "0"

                return when (op) {
                    "==" -> actualValue == compareValue ||
                            actualValue.toDoubleOrNull()?.equals(compareValue.toDoubleOrNull()) == true
                    "!=" -> actualValue != compareValue
                    ">" -> (actualValue.toDoubleOrNull() ?: 0.0) > (compareValue.toDoubleOrNull() ?: 0.0)
                    "<" -> (actualValue.toDoubleOrNull() ?: 0.0) < (compareValue.toDoubleOrNull() ?: 0.0)
                    ">=" -> (actualValue.toDoubleOrNull() ?: 0.0) >= (compareValue.toDoubleOrNull() ?: 0.0)
                    "<=" -> (actualValue.toDoubleOrNull() ?: 0.0) <= (compareValue.toDoubleOrNull() ?: 0.0)
                    else -> false
                }
            }
        }

        // If no operator found, check if variable is truthy
        val value = variableDao.getByName(worldId, trimmed)?.value
        return value != null && value != "0" && value != "false" && value != "" && value != "null"
    }

    /**
     * Evaluate multiple conditions with AND/OR logic.
     */
    suspend fun evaluateConditions(
        worldId: String,
        conditions: List<String>,
        operator: String = "AND"
    ): Boolean {
        return when (operator.uppercase()) {
            "AND" -> conditions.all { evaluateCondition(worldId, it) }
            "OR" -> conditions.any { evaluateCondition(worldId, it) }
            else -> false
        }
    }

    // ==========================================
    // FORMAT FOR PROMPT
    // ==========================================

    /**
     * Format variables as a readable string for AI context injection.
     */
    suspend fun formatForPrompt(worldId: String, maxTokens: Int = 500): String {
        val allVars = mutableListOf<VariableEntity>()
        allVars.addAll(variableDao.getByScope(worldId, "WORLD", null))
        allVars.addAll(variableDao.getByScope(worldId, "CHARACTER", "player"))

        if (allVars.isEmpty()) return ""

        val sb = StringBuilder()
        sb.appendLine("[Current World State Variables]")

        var tokenEstimate = 10 // header tokens
        for (variable in allVars.sortedBy { it.name }) {
            val line = "${variable.name}: ${formatValue(variable)}"
            val lineTokens = line.length / 4 + 1
            if (tokenEstimate + lineTokens > maxTokens) break

            sb.appendLine(line)
            tokenEstimate += lineTokens
        }

        return sb.toString()
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private fun toVariableValue(entity: VariableEntity): VariableValue {
        return VariableValue(
            name = entity.name,
            value = parseValue(entity.value, entity.valueType),
            valueType = entity.valueType
        )
    }

    private fun parseValue(value: String, valueType: String): Any {
        return when (valueType) {
            "NUMBER" -> value.toDoubleOrNull() ?: 0.0
            "BOOLEAN" -> value.toBooleanStrictOrNull() ?: false
            "ARRAY" -> try { json.decodeFromString<List<JsonElement>>(value) } catch (e: Exception) { emptyList<Any>() }
            "OBJECT" -> try { json.decodeFromString<Map<String, JsonElement>>(value) } catch (e: Exception) { emptyMap<String, Any>() }
            else -> value
        }
    }

    private fun formatValue(entity: VariableEntity): String {
        return when (entity.valueType) {
            "NUMBER" -> {
                val num = entity.value.toDoubleOrNull() ?: 0.0
                if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()
            }
            "BOOLEAN" -> entity.value
            "ARRAY" -> entity.value // Already JSON
            "OBJECT" -> entity.value // Already JSON
            else -> entity.value
        }
    }
}
