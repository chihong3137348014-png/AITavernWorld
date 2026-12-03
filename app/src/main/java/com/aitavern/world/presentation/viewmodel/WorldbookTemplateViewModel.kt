package com.aitavern.world.presentation.viewmodel

import androidx.lifecycle.ViewModel
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.WorldbookEntryEntity
import com.aitavern.world.data.importexport.sillytavern.STCharacterBookConverter
import com.aitavern.world.domain.engine.worldbook.WorldbookTemplates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

@HiltViewModel
class WorldbookTemplateViewModel @Inject constructor(
    private val database: AppDatabase,
    internal val templates: WorldbookTemplates,
) : ViewModel() {
    internal fun statusEntries(worldId: String) = combine(
        database.worldbookEntryDao().observeByWorld(worldId),
        database.worldCharacterDao().observeByWorld(worldId),
    ) { entries, bindings ->
        STCharacterBookConverter.visibleEntries(entries, STCharacterBookConverter.activeEditableBooks(bindings))
            .filter(WorldbookTemplates::supports)
            .sortedBy { it.name }
    }.distinctUntilChanged()

    internal suspend fun preview(entry: WorldbookEntryEntity): String {
        val branch = database.chatBranchDao().getActive(entry.worldId)
        val variables = branch?.let {
            database.messageDao().getByBranch(it.id).asReversed().firstNotNullOfOrNull(WorldbookTemplates::variables)
        }
        val result = templates.render(entry, variables)
        return result.text?.ifBlank { "此模板当前没有输出。" } ?: result.error.orEmpty()
    }
}
