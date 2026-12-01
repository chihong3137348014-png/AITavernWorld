package com.aitavern.world.domain.engine.regex

import com.aitavern.world.data.dao.CharacterDao
import com.aitavern.world.data.dao.WorldCharacterDao
import com.aitavern.world.domain.model.StRegexReader
import com.aitavern.world.domain.model.StRegexScript
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Supplies the regex rules that belong to a world.
 *
 * Rules live inside the character card's original JSON
 * (CharacterEntity.sourceJson -> data.extensions.regex_scripts), so no schema
 * change and no extra table are required to support imported cards.
 *
 * Rules are collected from every character placed in the world, in a stable
 * order. Rule identifiers belong to their source card.
 */
@Singleton
class StRegexRuleProvider @Inject constructor(
    private val characterDao: CharacterDao,
    private val worldCharacterDao: WorldCharacterDao
) {

    /**
     * All rules for a world, ordered by character placement then script order.
     * Characters without a card, or cards without regex scripts, are skipped.
     */
    suspend fun rulesForWorld(worldId: String): List<StRegexScript> {
        val placements = worldCharacterDao.getByWorld(worldId).filter { it.isActive }
            .sortedWith(compareBy({ it.createdAt }, { it.id })).distinctBy { it.characterId }
        val out = mutableListOf<StRegexScript>()
        for (placement in placements) {
            val character = characterDao.getById(placement.characterId) ?: continue
            out += StRegexReader.readScripts(character.sourceJson)
        }
        return out
    }

    /**
     * Rules that apply to a single character's own messages.
     * Used when the reply belongs to a specific character.
     */
    suspend fun rulesForCharacter(characterId: String): List<StRegexScript> {
        val character = characterDao.getById(characterId) ?: return emptyList()
        return StRegexReader.readScripts(character.sourceJson)
    }
}
