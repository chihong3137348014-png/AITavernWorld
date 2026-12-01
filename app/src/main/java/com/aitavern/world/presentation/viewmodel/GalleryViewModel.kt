package com.aitavern.world.presentation.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aitavern.world.data.database.AppDatabase
import com.aitavern.world.data.entity.*
import com.aitavern.world.data.repository.GalleryRepository
import com.aitavern.world.data.repository.StoryMemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    val gallery: GalleryRepository,
    private val database: AppDatabase,
    private val stories: StoryMemoryRepository,
    val chat: com.aitavern.world.presentation.ui.chat.GalleryChatPipeline,
) : ViewModel() {
    val categories = gallery.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val images = gallery.images.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags = gallery.tags.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val imageTags = gallery.imageTags.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val bindings = gallery.bindings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val unlocks = gallery.unlocks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val worlds = database.worldDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val busy = MutableStateFlow(false)
    val status = MutableStateFlow<String?>(null)

    init { run { gallery.ensureBuiltIns() } }

    fun run(onSuccess: () -> Unit = {}, action: suspend () -> Unit) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        try { action(); onSuccess() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = e.message ?: "图库操作失败" }
        finally { busy.value = false }
    }

    fun importUris(uris: List<Uri>, category: String, world: String?, publicPool: Boolean = false) = run {
        var failed = 0
        for (uri in uris.take(300)) try { gallery.importImage(uri, category, world, publicPool = publicPool) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed++ }
        status.value = "已导入 ${uris.take(300).size - failed} 张，失败 $failed 张"
    }

    fun importFolder(uri: Uri, category: String, world: String?, publicPool: Boolean = false) = run {
        val (done, failed) = gallery.importDirectory(uri, category, world, publicPool = publicPool)
        status.value = "已导入 $done 张，失败 $failed 张"
    }

    fun importZip(uri: Uri, category: String, world: String?, publicPool: Boolean = false) = run {
        val (done, failed) = gallery.importZip(uri, category, world, publicPool = publicPool)
        status.value = "已从图包导入 $done 张，失败 $failed 张"
    }

    suspend fun targets(world: String?, kind: GalleryTarget): List<Pair<String, String>> {
        if (kind == GalleryTarget.WORLD) return database.worldDao().getAll().map { it.id to it.name }
        if (world == null) return if (kind == GalleryTarget.CHARACTER) database.characterDao().getAll().map { it.id to it.name } else emptyList()
        val branch = database.chatBranchDao().getActive(world)
        val story = branch?.let { stories.load(world, it.id) }
        return when (kind) {
            GalleryTarget.CHARACTER -> database.worldCharacterDao().getByWorld(world).mapNotNull { row ->
                database.characterDao().getById(row.characterId)?.let { it.id to it.name }
            }
            GalleryTarget.NPC -> database.npcDao().getByWorld(world).map { it.id to it.name } +
                story?.people.orEmpty().mapNotNull { (id, person) -> person.name?.let { id to it } }
            GalleryTarget.LOCATION -> database.locationDao().getByWorld(world).map { it.id to it.name } +
                story?.locations.orEmpty().mapNotNull { (id, place) -> place.name?.let { id to it } }
            else -> emptyList()
        }
    }
}
