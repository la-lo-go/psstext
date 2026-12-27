package dev.lalogo.psstext.ui.home

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.SourceGrant
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.db.ActionCount
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.data.db.QueueCount
import dev.lalogo.psstext.ingest.ScanScheduler
import dev.lalogo.psstext.search.QueryParser
import dev.lalogo.psstext.search.QueryToken
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.SearchResult
import dev.lalogo.psstext.R
import dev.lalogo.psstext.ui.onboarding.Access
import dev.lalogo.psstext.ui.share.shareModule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** [result] belongs to [query]. Null [result]: the search failed. */
data class Found(val query: String, val result: SearchResult?)

data class HomeUiState(
    val loaded: Boolean = false,
    val query: String = "",
    val tokens: List<QueryToken> = emptyList(),
    val pinned: List<ChatSummary> = emptyList(),
    val others: List<ChatSummary> = emptyList(),
    val unassigned: Int = 0,
    val unassignedActions: ActionCount = ActionCount(0, 0),
    val needsGrant: Boolean = false,
    val grants: Map<String, SourceGrant> = emptyMap(),
    val found: Found? = null,
    val pickUris: List<Uri> = emptyList(),
    val running: Int = 0,
    val queued: Int = 0,
    /** IDs of the chats that the user selected. Only chats that are in the list. */
    val selected: Set<Long> = emptySet(),
) {
    val searching: Boolean get() = query.isNotBlank() && found?.query != query
}

private data class ChatsPart(val summaries: List<ChatSummary>, val unassigned: Int, val actions: ActionCount, val needsGrant: Boolean, val grants: Map<String, SourceGrant>, val queue: QueueCount)

/** Operators the "add filter" chips offer, the most used first: date and length. Operator names stay English in all UI languages (docs/PLAN.md 8.2). */
val FILTER_SUGGESTIONS = listOf("since:today", "since:7d", "dur:>60", "dur:<30", "is:fav", "is:unconfirmed", "is:failed", "is:translated", "is:edited")

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val app: Application,
    private val repo: NoteRepository,
    private val settings: SettingsRepository,
    private val search: SearchEngine,
) : ViewModel() {
    private val queryFlow = MutableStateFlow("")
    private val pick = MutableStateFlow<List<Uri>>(emptyList())
    private val selection = MutableStateFlow<Set<Long>>(emptySet())

    /** The text field reads this flow directly: the combined state comes one dispatch later. */
    val query: StateFlow<String> = queryFlow.asStateFlow()

    private val found: Flow<Found?> = queryFlow.debounce(SEARCH_DEBOUNCE_MS)
        .mapLatest { q -> if (q.isBlank()) null else Found(q, runCatching { search.search(q) }.getOrNull()) }
        .onStart { emit(null) }

    private val chats: Flow<ChatsPart> = combine(
        repo.chats.observeSummaries(archived = false),
        repo.chats.observeUnassignedCount(),
        repo.chats.observeUnassignedActionCount(),
        settings.settings,
        repo.notes.observeQueue(),
    ) { summaries, unassigned, actions, s, queue -> ChatsPart(summaries, unassigned, actions, s.onboardingDone && s.grants.isEmpty(), s.grants, queue) }
        // An ID that left the list (deleted, archived or merged elsewhere) leaves the selection for good.
        .onEach { c -> selection.update { it intersect c.summaries.mapTo(HashSet()) { chat -> chat.chat.id } } }

    val state: StateFlow<HomeUiState> = combine(chats, queryFlow, found, pick, selection) { c, q, f, p, sel ->
        HomeUiState(
            loaded = true,
            tokens = QueryParser.parse(q).tokens.filter { it.operator != null || !it.valid },
            pinned = c.summaries.filter { it.chat.pinned },
            others = c.summaries.filter { !it.chat.pinned },
            unassigned = c.unassigned,
            unassignedActions = c.actions,
            needsGrant = c.needsGrant,
            grants = c.grants,
            query = q,
            found = f.takeIf { q.isNotBlank() },
            pickUris = p,
            running = c.queue.running,
            queued = c.queue.queued,
            selected = sel intersect c.summaries.mapTo(HashSet()) { it.chat.id },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setQuery(q: String) {
        queryFlow.value = q
    }

    fun removeToken(token: QueryToken) = setQuery(QueryParser.remove(queryFlow.value, token))

    fun addFilter(operator: String) = setQuery(QueryParser.add(queryFlow.value, operator))

    fun setPinned(chat: Chat, on: Boolean) {
        viewModelScope.launch { repo.updateChat(chat.copy(pinned = on)) }
    }

    fun setArchived(chat: Chat, on: Boolean) {
        viewModelScope.launch { repo.updateChat(chat.copy(archived = on)) }
    }

    fun setMuted(chat: Chat, on: Boolean) {
        viewModelScope.launch { repo.updateChat(chat.copy(muted = on)) }
    }

    fun rename(chat: Chat, title: String) {
        viewModelScope.launch { repo.renameChat(chat.id, title) }
    }

    fun toggleSelected(chatId: Long) = selection.update { if (chatId in it) it - chatId else it + chatId }

    fun clearSelection() {
        selection.value = emptySet()
    }

    private fun chosen(): List<Chat> = state.value.let { s -> (s.pinned + s.others).map { it.chat }.filter { it.id in s.selected } }

    /** Unpins when all the selected chats are pinned, else pins them. */
    fun pinSelected() {
        val chats = chosen()
        val on = !chats.all { it.pinned }
        clearSelection()
        viewModelScope.launch { chats.forEach { repo.updateChat(it.copy(pinned = on)) } }
    }

    /** Returns the archived chats for the Undo of the screen. */
    fun archiveSelected(): List<Chat> = chosen().also {
        clearSelection()
        setArchivedAll(it, true)
    }

    fun setArchivedAll(chats: List<Chat>, on: Boolean) {
        viewModelScope.launch { chats.forEach { repo.updateChat(it.copy(archived = on)) } }
    }

    /** Moves the notes of every chat in [sources] to [target]. */
    fun merge(sources: List<Chat>, target: Chat) {
        clearSelection()
        viewModelScope.launch { sources.filter { it.id != target.id }.forEach { repo.mergeChats(it.id, target.id) } }
    }

    /** The job runs in the ViewModel scope. The screen awaits the trashed note IDs of each chat for its Undo. */
    fun deleteSelected(): Deferred<Map<Long, List<Long>>> {
        val chats = chosen()
        clearSelection()
        return viewModelScope.async { chats.associate { it.id to repo.trashChat(it.id) } }
    }

    fun restoreChats(trashed: Map<Long, List<Long>>) {
        viewModelScope.launch { trashed.forEach { (chatId, noteIds) -> repo.restoreChat(chatId, noteIds) } }
    }

    fun deleteUnassigned(): Deferred<List<Long>> = viewModelScope.async { repo.trashUnassigned() }

    fun restoreNotes(noteIds: List<Long>) {
        viewModelScope.launch { repo.restoreAll(noteIds) }
    }

    /** A non-blank [newName] wins over [chatId]: the chat is found or created by name. */
    fun moveUnassigned(chatId: Long?, newName: String?) {
        viewModelScope.launch {
            val target = newName?.takeIf { it.isNotBlank() }?.let { repo.createChat(it) } ?: chatId ?: return@launch
            repo.moveUnassigned(target)
        }
    }

    /** The scan ignores files older than the grant time, so the first grant does not transcribe the full history. */
    fun folderPicked(uri: Uri) {
        if (runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isFailure) return
        viewModelScope.launch {
            settings.setGrant(Sources.WHATSAPP.id, SourceGrant(uri.toString(), System.currentTimeMillis()))
            ScanScheduler.enqueue(app)
            if (Access.looksWrong(app, settings, Sources.WHATSAPP, uri)) Toast.makeText(app, R.string.folder_looks_wrong, Toast.LENGTH_LONG).show()
        }
    }

    /** Best effort: some providers give no persistable grant. The note then keeps the URI until the grant ends. */
    fun filesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        uris.forEach { runCatching { app.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        pick.value = uris
    }

    fun dismissPick() {
        pick.value = emptyList()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}

val homeModule = module {
    includes(shareModule)
    viewModelOf(::HomeViewModel)
}
