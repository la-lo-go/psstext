package dev.lalogo.psstext.ui.lists

import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagCount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val listsModule = module {
    viewModelOf(::TagsViewModel)
    viewModelOf(::ArchiveViewModel)
    viewModelOf(::TrashViewModel)
}

private const val STOP_MS = 5_000L

data class TagsUiState(val tags: List<TagCount> = emptyList(), val nameTaken: Boolean = false)

sealed interface TagsAction {
    data class Create(val name: String) : TagsAction
    data class Rename(val id: Long, val name: String) : TagsAction
    data class Delete(val id: Long) : TagsAction
    data object ErrorShown : TagsAction
}

class TagsViewModel(private val repo: NoteRepository) : ViewModel() {
    private val nameTaken = MutableStateFlow(false)

    val state: StateFlow<TagsUiState> = combine(repo.tags.observeCounts(), nameTaken) { tags, taken -> TagsUiState(tags, taken) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), TagsUiState())

    fun onAction(action: TagsAction) {
        when (action) {
            is TagsAction.Create -> save { action.name.trim().takeIf { it.isNotEmpty() }?.let { repo.tags.insert(Tag(name = it)) != -1L } ?: true }
            is TagsAction.Rename -> save { action.name.trim().takeIf { it.isNotEmpty() }?.let { repo.tags.rename(action.id, it) }; true }
            is TagsAction.Delete -> viewModelScope.launch { repo.tags.delete(action.id) }
            TagsAction.ErrorShown -> nameTaken.value = false
        }
    }

    /** The tag name is unique. Insert ignores a duplicate (returns -1). Rename to a used name breaks the unique index. */
    private fun save(block: suspend () -> Boolean) {
        viewModelScope.launch {
            val ok = try {
                block()
            } catch (e: SQLiteConstraintException) {
                false
            }
            nameTaken.value = !ok
        }
    }
}

class ArchiveViewModel(private val repo: NoteRepository) : ViewModel() {
    val chats: StateFlow<List<ChatSummary>> = repo.chats.observeSummaries(archived = true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    fun unarchive(chat: Chat) {
        viewModelScope.launch { repo.updateChat(chat.copy(archived = false)) }
    }
}

data class TrashUiState(val items: List<NoteItem> = emptyList(), val chatTitles: Map<Long, String> = emptyMap(), val confirmEmpty: Boolean = false)

sealed interface TrashAction {
    data class Restore(val noteId: Long) : TrashAction
    data object AskEmpty : TrashAction
    data object ConfirmEmpty : TrashAction
    data object DismissEmpty : TrashAction
}

class TrashViewModel(private val repo: NoteRepository) : ViewModel() {
    private val confirm = MutableStateFlow(false)

    val state: StateFlow<TrashUiState> = combine(repo.notes.observeTrash(), repo.chats.observeAll().map { all -> all.associate { it.id to it.title } }, confirm) { items, titles, ask ->
        TrashUiState(items, titles, ask)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), TrashUiState())

    fun onAction(action: TrashAction) {
        when (action) {
            is TrashAction.Restore -> viewModelScope.launch { repo.restore(action.noteId) }
            TrashAction.AskEmpty -> confirm.value = true
            TrashAction.DismissEmpty -> confirm.value = false
            TrashAction.ConfirmEmpty -> {
                confirm.value = false
                viewModelScope.launch { repo.emptyTrash() }
            }
        }
    }
}
