package dev.lalogo.psstext.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.SPEAKER_PACK_ID
import dev.lalogo.psstext.ui.components.languageName
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.offerFor
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.models.DownloadState
import dev.lalogo.psstext.models.ModelManager
import dev.lalogo.psstext.search.Normalizer
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.summary.Summarizer
import dev.lalogo.psstext.translate.Translator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

enum class TranslationPrep { IDLE, RUNNING, READY, FAILED }

data class ChatUiState(
    val loaded: Boolean = false,
    val chat: Chat? = null,
    val notes: List<NoteItem> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val tags: List<Tag> = emptyList(),
    /** Bundled and installed models: the choices for re-transcribe and the model lock. */
    val models: List<CatalogModel> = emptyList(),
    val languages: List<String> = emptyList(),
    val modelNames: Map<String, String> = emptyMap(),
    /** Needed language (VoiceNote.detail of NEEDS_MODEL) to the smallest model to download for it. */
    val offers: Map<String, CatalogModel> = emptyMap(),
    /** Models with a queued or running download. The speaker pack is one of them. */
    val downloading: Set<String> = emptySet(),
    /** The speaker model pack is installed (docs/DIARIZATION.md S1). */
    val speakerInstalled: Boolean = false,
    val translation: TranslationPrep = TranslationPrep.IDLE,
    /** Languages that the on-device summary supports on this phone. */
    val summaryLanguages: Set<String> = emptySet(),
    /** Notes with a summary in progress. */
    val summarizing: Set<Long> = emptySet(),
    /** Null when the search is closed. */
    val query: String? = null,
    /** Normalized words of [query]. */
    val queryWords: List<String> = emptyList(),
    /** The notes that the list shows: all [notes], or the search hits. */
    val shown: List<NoteItem> = emptyList(),
)

/** Each query word must start a word of the transcript, the translation or the summary. */
private fun ChatUiState.search(q: String?): ChatUiState {
    val words = q?.let(Normalizer::words).orEmpty()
    val hits = if (words.isEmpty()) notes else notes.filter { item ->
        val t = item.transcript ?: return@filter false
        val have = listOfNotNull(t.normText, t.normTranslation, t.normSummary).flatMap { it.split(' ') }
        words.all { w -> have.any { it.startsWith(w) } }
    }
    return copy(query = q, queryWords = words, shown = hits)
}

private data class SummaryState(val languages: Set<String> = emptySet(), val running: Set<Long> = emptySet())

private data class Content(val chat: Chat?, val notes: List<NoteItem>, val chats: List<Chat>, val tags: List<Tag>)

/** [chatId] null shows the notes with no chat. */
class ChatViewModel(
    private val chatId: Long?,
    private val repo: NoteRepository,
    private val settings: SettingsRepository,
    private val catalog: Catalog,
    private val models: ModelManager,
    private val translator: Translator,
    private val summarizer: Summarizer,
    private val vocabulary: Vocabulary,
    private val db: AppDatabase,
) : ViewModel() {
    private val prep = MutableStateFlow(TranslationPrep.IDLE)
    private val summaries = MutableStateFlow(SummaryState())
    private val query = MutableStateFlow<String?>(null)
    private val checkedLanguages = HashSet<String>()

    private val content: Flow<Content> = combine(
        chatId?.let(repo.chats::observe) ?: flowOf(null),
        chatId?.let(repo.notes::observeChat) ?: repo.notes.observeUnassigned(),
        repo.chats.observeAll(),
        repo.tags.observeAll(),
    ) { chat, notes, chats, tags -> Content(chat, notes, chats, tags) }

    private val base = ChatUiState(
        languages = catalog.models.flatMap { it.languages }.distinct().let { all ->
            val preferred = catalog.models.filter { it.bundled }.flatMap { it.languages }.toSet() + phoneLanguage()
            all.sortedWith(compareBy({ it !in preferred }, ::languageName))
        },
        modelNames = catalog.models.associate { it.id to it.name },
    )

    private val full: Flow<ChatUiState> = combine(content, db.models().observe(), models.observe(), prep, summaries) { c, installed, downloads, p, sum ->
        val ids = installed.mapTo(HashSet()) { it.modelId }
        base.copy(
            loaded = true,
            chat = c.chat,
            notes = c.notes,
            chats = c.chats,
            tags = c.tags,
            models = catalog.models.filter { it.bundled || it.id in ids },
            offers = neededLanguages(c.notes).mapNotNull { lang -> offerFor(catalog.models, ids, lang)?.let { lang to it } }.toMap(),
            downloading = downloads.filterValues { it !is DownloadState.Failed }.keys,
            speakerInstalled = SPEAKER_PACK_ID in ids,
            translation = p,
            summaryLanguages = sum.languages,
            summarizing = sum.running,
        )
    }

    // The search filter splits every transcript of the chat: off the main thread, so a long chat does not stop the UI.
    val state: StateFlow<ChatUiState> = combine(full, query) { s, q -> s.search(q) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), base)

    /** The speaker model pack, for the banner of a chat that asks for separation (docs/DIARIZATION.md S1). */
    val speakerPack: CatalogModel get() = catalog.speaker

    fun openSearch() = query.update { it ?: "" }
    fun search(q: String) = query.update { q }
    fun closeSearch() = query.update { null }

    fun rename(title: String) = act { repo.renameChat(chatId ?: return@act, title) }

    private fun neededLanguages(notes: List<NoteItem>): Set<String> =
        notes.mapNotNullTo(HashSet()) { item -> item.note.detail?.takeIf { item.note.status == NoteStatus.NEEDS_MODEL } }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    fun setFavorite(noteId: Long, on: Boolean) = act { repo.setFavorite(noteId, on) }
    fun addTag(noteId: Long, name: String) = act { repo.addTag(noteId, name) }
    fun removeTag(noteId: Long, tagId: Long) = act { repo.removeTag(noteId, tagId) }
    fun edit(noteId: Long, text: String) = act { repo.editText(noteId, text) }
    fun undoEdit(noteId: Long) = act { repo.undoEdit(noteId) }
    fun retranscribe(noteId: Long, modelId: String?, language: String?, speakers: Int? = null) = repo.retranscribe(noteId, modelId, language, speakers)
    fun confirm(noteId: Long) = act { repo.confirm(noteId) }
    fun trash(noteId: Long) = act { repo.trash(noteId) }
    fun restore(noteId: Long) = act { repo.restore(noteId) }
    fun transcribeSkipped(noteId: Long) = act { repo.transcribeSkipped(noteId) }
    fun download(modelId: String) = act { models.download(modelId, allowMetered = false) }

    /** A non-blank [newName] wins over [toChatId]: the repository finds that chat or makes it. */
    fun moveAll(ids: Set<Long>, toChatId: Long?, newName: String? = null) = act {
        val target = newName?.takeIf { it.isNotBlank() }?.let { repo.createChat(it) } ?: toChatId
        ids.forEach { repo.move(it, target) }
    }
    fun setFavoriteAll(ids: Set<Long>, on: Boolean) = act { ids.forEach { repo.setFavorite(it, on) } }
    fun addTagAll(ids: Set<Long>, name: String) = act { ids.forEach { repo.addTag(it, name) } }
    fun removeTagAll(ids: Set<Long>, tagId: Long) = act { ids.forEach { repo.removeTag(it, tagId) } }
    fun trashAll(ids: Set<Long>) = act { ids.forEach { repo.trash(it) } }
    fun restoreAll(ids: Set<Long>) = act { ids.forEach { repo.restore(it) } }

    /** Asks AICore once per language. The answer does not change while the screen is open. */
    fun checkSummaryLanguages(languages: Set<String>) = act {
        languages.filter(checkedLanguages::add).filter { summarizer.available(it) }.takeIf { it.isNotEmpty() }?.let { found ->
            summaries.update { it.copy(languages = it.languages + found) }
        }
    }

    /** Summary on request, for notes of any length. It can download the feature first. [onDone] gets false when no summary came. */
    fun summarize(noteId: Long, onDone: (Boolean) -> Unit) = act {
        val t = db.transcripts().get(noteId) ?: return@act
        summaries.update { it.copy(running = it.running + noteId) }
        val summary = try {
            summarizer.summarize(t.text, t.language, download = true)
        } finally {
            summaries.update { it.copy(running = it.running - noteId) }
        }
        // Read the transcript again: an edit or a translation can come while the model runs.
        val fresh = summary?.let { db.transcripts().get(noteId) }
        if (summary != null && fresh != null) {
            val norm = Normalizer.normalize(summary)
            db.transcripts().upsert(fresh.copy(summary = summary, normSummary = norm))
            vocabulary.add(norm)
        }
        onDone(summary != null && fresh != null)
    }

    /**
     * Moves all notes and the future notes of this chat to [targetId]. [onDone] runs after the merge: leaving the
     * screen earlier clears this ViewModel and cancels the merge.
     */
    fun mergeInto(targetId: Long, onDone: () -> Unit) = act {
        repo.mergeChats(sourceId = chatId ?: return@act, targetId = targetId)
        onDone()
    }

    /** Play failed or the file is gone: keep the text, disable play. */
    fun fileMissing(noteId: Long) = act { repo.notes.setFileMissing(noteId, true) }

    /** Reads the chat again from the database, so two fast changes do not overwrite each other. */
    fun updateChat(change: (Chat) -> Chat) = act {
        val id = chatId ?: return@act
        repo.chats.get(id)?.let { repo.updateChat(change(it)) }
    }

    fun setTranslate(on: Boolean) {
        updateChat { it.copy(translateOn = on) }
        if (on) prepareTranslation() else prep.value = TranslationPrep.IDLE
    }

    /** Jobs never download language models (Translator.translate), so the switch downloads them now. */
    fun prepareTranslation() = act {
        prep.value = TranslationPrep.RUNNING
        val s = settings.current()
        // Source languages: the chat lock, else the languages found in the notes of this chat, else the global or phone language.
        val found = state.value.notes.mapNotNull { it.transcript?.language }.distinct()
        val sources = listOfNotNull(state.value.chat?.languageLock).ifEmpty { found }.ifEmpty { listOf(s.globalLanguage ?: phoneLanguage()) }
        val to = s.translateTarget ?: phoneLanguage()
        prep.value = if (sources.all { translator.prepare(it, to, s.wifiOnly) }) TranslationPrep.READY else TranslationPrep.FAILED
    }
}

val chatModule = module {
    viewModel { (chatId: Long?) -> ChatViewModel(chatId, get(), get(), get(), get(), get(), get(), get(), get()) }
}
