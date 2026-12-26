package dev.lalogo.psstext.ui.chat

import androidx.compose.foundation.layout.ColumnScope
import dev.lalogo.psstext.data.db.hiddenBy
import dev.lalogo.psstext.data.db.TagSource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.blur
import dev.lalogo.psstext.ui.components.rememberSmartLinks
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.showsSender
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.engine.SPEAKER_PACK_ID
import dev.lalogo.psstext.engine.decodeTurns
import dev.lalogo.psstext.engine.decodeWords
import dev.lalogo.psstext.data.displayText
import dev.lalogo.psstext.data.ownText
import dev.lalogo.psstext.data.speakerLabel
import dev.lalogo.psstext.search.ParsedQuery
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.TextTerm
import dev.lalogo.psstext.ui.components.ActionSheet
import dev.lalogo.psstext.ui.components.PsstextMenu
import dev.lalogo.psstext.ui.components.quickResize
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.NoteStatusChip
import dev.lalogo.psstext.ui.components.PsstextSnackbarHost
import dev.lalogo.psstext.ui.components.SheetAction
import dev.lalogo.psstext.ui.components.WavyProgress
import dev.lalogo.psstext.ui.components.highlightStyle
import dev.lalogo.psstext.ui.components.highlighted
import dev.lalogo.psstext.ui.components.languageName
import dev.lalogo.psstext.ui.components.statusColor
import dev.lalogo.psstext.ui.components.windowTestTags
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class DialogKind { TAGS, EDIT, RETRANSCRIBE, MOVE, EXPORT }

private data class NoteDialog(val kind: DialogKind, val noteId: Long) : Serializable

/** Failure and skip kinds of VoiceNote.detail (docs/ENGINE-FAILURES.md, docs/DECODE-FAILURES.md, ingest/ScanWorker.kt). */
private val detailLabels = mapOf(
    "corrupt" to R.string.chat_detail_corrupt,
    "empty" to R.string.chat_detail_empty,
    "missing" to R.string.chat_detail_missing,
    "too_long" to R.string.chat_detail_too_long,
    "no_decoder" to R.string.chat_detail_no_decoder,
    "memory" to R.string.chat_detail_memory,
    "engine_crash" to R.string.chat_detail_engine_crash,
    "model_files" to R.string.chat_detail_model_files,
    "engine" to R.string.chat_detail_engine,
    "auto_off" to R.string.chat_detail_auto_off,
    "no_notification" to R.string.chat_detail_no_notification,
)

/** Callbacks of one note that need the screen: dialogs, the snackbar, the shared player and the selection. */
private class NoteHost(
    val vm: ChatViewModel,
    val player: ChatPlayer,
    val selected: Set<Long>,
    val dialog: (DialogKind, Long) -> Unit,
    val delete: (Long) -> Unit,
    val toggleSelect: (Long) -> Unit,
    val summarize: (Long) -> Unit,
    /** The open search. Null when no search word was typed. */
    val find: ParsedQuery?,
) {
    val selecting get() = selected.isNotEmpty()
}

private enum class SelectAction { CLOSE, ALL, FAVORITE, TAG, MOVE, DELETE, COPY }

private enum class BulkDialog { TAGS, MOVE }

private enum class ChatAction { SELECT_ALL, SEARCH, RENAME, SETTINGS, EXPORT }

/** One row of the chat list: a day separator or a note. Notes are oldest first. */
private sealed interface Entry {
    val key: Any
}

private data class DayEntry(val day: LocalDate, val at: Long) : Entry {
    override val key get() = "day_$day"
}

private data class NoteEntry(val item: NoteItem) : Entry {
    override val key get() = item.note.id
}

private fun entries(notes: List<NoteItem>, zone: ZoneId): List<Entry> = buildList {
    var last: LocalDate? = null
    notes.forEach { item ->
        val day = Instant.ofEpochMilli(item.note.receivedAt).atZone(zone).toLocalDate()
        if (day != last) add(DayEntry(day, item.note.receivedAt))
        last = day
        add(NoteEntry(item))
    }
}

/** One AND group with one prefix term for each word: the same match as the filter in ChatViewModel. */
private fun findQuery(words: List<String>): ParsedQuery? =
    words.takeIf { it.isNotEmpty() }?.let { w -> ParsedQuery(w.map { listOf(TextTerm(listOf(it), phrase = false)) }, emptyList(), emptyList(), emptyList()) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(chatId: Long?, focusNoteId: Long?, showBack: Boolean, onBack: () -> Unit) {
    val vm: ChatViewModel = koinViewModel(key = "chat-$chatId") { parametersOf(chatId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val context = LocalContext.current
    val player = rememberChatPlayer(chatId) { vm.fileMissing(it) }
    // Saved, because the dialogs hold typed text: a rotation must not close them.
    var dialog by rememberSaveable { mutableStateOf<NoteDialog?>(null) }
    var bulk by rememberSaveable { mutableStateOf<BulkDialog?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    val exported = stringResource(R.string.chat_export_done)
    val exportFailed = stringResource(R.string.chat_export_failed)
    val exportResult: (Boolean?) -> Unit = { ok ->
        ok?.let { scope.launch { snackbar.showSnackbar(if (it) exported else exportFailed) } }
    }
    var selection by rememberSaveable(chatId) { mutableStateOf(emptySet<Long>()) }
    // Notes that leave the list (moved or deleted elsewhere) leave the selection. The order is the list order.
    val chosen = remember(selection, state.notes) { state.notes.mapNotNullTo(LinkedHashSet()) { it.note.id.takeIf(selection::contains) } }
    val chosenItems = state.notes.filter { it.note.id in chosen }
    val find = remember(state.queryWords) { findQuery(state.queryWords) }
    val rows = remember(state.shown) { entries(state.shown, ZoneId.systemDefault()).asReversed() }
    val trashed = stringResource(R.string.chat_trashed)
    val undo = stringResource(R.string.chat_undo)
    val summaryFailed = stringResource(R.string.chat_summary_failed)
    val trashWithUndo: (Set<Long>, String) -> Unit = { ids, message ->
        vm.trashAll(ids)
        scope.launch {
            if (snackbar.showSnackbar(message, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.restoreAll(ids)
        }
    }
    val host = NoteHost(
        vm = vm,
        player = player,
        selected = chosen,
        dialog = { kind, id -> dialog = NoteDialog(kind, id) },
        delete = { id -> trashWithUndo(setOf(id), trashed) },
        toggleSelect = { id -> selection = if (id in chosen) chosen - id else chosen + id },
        summarize = { id -> vm.summarize(id) { ok -> if (!ok) scope.launch { snackbar.showSnackbar(summaryFailed) } } },
        find = find,
    )
    val onSelectAction: (SelectAction) -> Unit = { action ->
        when (action) {
            SelectAction.CLOSE -> selection = emptySet()
            SelectAction.ALL -> selection = state.shown.mapTo(LinkedHashSet()) { it.note.id }
            SelectAction.TAG -> bulk = BulkDialog.TAGS
            SelectAction.MOVE -> bulk = BulkDialog.MOVE
            SelectAction.FAVORITE -> {
                vm.setFavoriteAll(chosen, !chosenItems.all { it.note.favorite })
                selection = emptySet()
            }
            SelectAction.DELETE -> {
                trashWithUndo(chosen, context.getString(R.string.chat_trashed_many, chosen.size))
                selection = emptySet()
            }
            SelectAction.COPY -> {
                copy(context, chosenItems.mapNotNull { it.transcript?.displayText(context) }.joinToString("\n\n"))
                selection = emptySet()
            }
        }
    }
    val languages = remember(state.notes) { state.notes.mapNotNullTo(HashSet()) { it.transcript?.language } }
    LaunchedEffect(languages) { vm.checkSummaryLanguages(languages) }
    val onChatAction: (ChatAction) -> Unit = { action ->
        when (action) {
            ChatAction.SELECT_ALL -> onSelectAction(SelectAction.ALL)
            ChatAction.SEARCH -> vm.openSearch()
            ChatAction.RENAME -> renaming = true
            ChatAction.SETTINGS -> settingsOpen = true
            ChatAction.EXPORT -> exporting = true
        }
    }
    // The handler registered last runs first: back closes the selection before the search.
    BackHandler(enabled = state.query != null) { vm.closeSearch() }
    BackHandler(enabled = chosen.isNotEmpty()) { selection = emptySet() }
    ScrollOnLoad(state, rows, focusNoteId, list)
    Scaffold(
        topBar = {
            val query = state.query
            when {
                chosen.isNotEmpty() -> SelectionBar(chosen.size, chosenItems.all { it.note.favorite }, onSelectAction)
                query != null -> ChatSearchBar(query, vm)
                else -> ChatBar(state, chatId, showBack, onBack, onChatAction)
            }
        },
        snackbarHost = { PsstextSnackbarHost(snackbar) },
    ) { padding ->
        when {
            !state.loaded -> Unit
            state.notes.isEmpty() -> EmptyState(R.drawable.ic_chat, stringResource(R.string.chat_empty), Modifier.padding(padding))
            state.shown.isEmpty() -> EmptyState(R.drawable.ic_search, stringResource(R.string.search_no_results), Modifier.padding(padding).testTag("chat_search_empty"))
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            // The newest row is item 0 at the bottom, so the chat opens at its end with no scroll and no layout guess.
            reverseLayout = true,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is DayEntry -> DayChip(row)
                    is NoteEntry -> NoteBubble(row.item, state, host)
                }
            }
            if (state.loaded && (state.chat?.speakers ?: 0) != 0 && !state.speakerInstalled) {
                item(key = "speaker_banner") { SpeakerBanner(vm.speakerPack, SPEAKER_PACK_ID in state.downloading) { vm.download(SPEAKER_PACK_ID) } }
            }
        }
    }
    state.chat?.takeIf { settingsOpen }?.let {
        ChatSettingsSheet(it, state, vm, onMerged = { settingsOpen = false; onBack() }) { settingsOpen = false }
    }
    state.chat?.takeIf { renaming }?.let { chat ->
        RenameDialog(chat.title, onSave = { vm.rename(it); renaming = false }) { renaming = false }
    }
    dialog?.let { d -> state.notes.firstOrNull { it.note.id == d.noteId }?.let { NoteDialogs(d.kind, it, state, vm, exportResult) { dialog = null } } }
    if (exporting) ChatExport(state.chat?.title ?: stringResource(R.string.no_chat), state.notes, null) { exporting = false; exportResult(it) }
    bulk?.let { kind ->
        val close = {
            bulk = null
            selection = emptySet()
        }
        when (kind) {
            BulkDialog.TAGS -> {
                val common = chosenItems.map { item -> item.tags.map { it.id }.toSet() }.reduceOrNull { a, b -> a intersect b }.orEmpty()
                TagsDialog(common, state.tags, { vm.addTagAll(chosen, it) }, { vm.removeTagAll(chosen, it) }, close)
            }
            BulkDialog.MOVE -> MovePicker(state.chats, chatId, { id, name -> vm.moveAll(chosen, id, name); close() }, close)
        }
    }
}

/** Contextual top bar of the selection mode. The title is only the count, so that all the actions fit on a phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(count: Int, allFavorite: Boolean, onAction: (SelectAction) -> Unit) {
    val label = stringResource(R.string.chat_selected_count, count)
    TopAppBar(
        modifier = Modifier.testTag("select_bar"),
        title = { Text("$count", Modifier.semantics { contentDescription = label }) },
        navigationIcon = { BarAction("select_close", R.string.chat_select_close, R.drawable.ic_close) { onAction(SelectAction.CLOSE) } },
        actions = {
            BarAction("select_all", R.string.chat_select_all, R.drawable.ic_done_all) { onAction(SelectAction.ALL) }
            BarAction("select_copy", R.string.chat_action_copy, R.drawable.ic_content_copy) { onAction(SelectAction.COPY) }
            BarAction(
                "select_favorite",
                if (allFavorite) R.string.chat_action_unfavorite else R.string.chat_action_favorite,
                if (allFavorite) R.drawable.ic_star_filled else R.drawable.ic_star,
            ) { onAction(SelectAction.FAVORITE) }
            BarAction("select_tag", R.string.chat_action_tags, R.drawable.ic_label) { onAction(SelectAction.TAG) }
            BarAction("select_move", R.string.chat_action_move, R.drawable.ic_drive_file_move) { onAction(SelectAction.MOVE) }
            BarAction("select_delete", R.string.chat_action_delete, R.drawable.ic_delete) { onAction(SelectAction.DELETE) }
        },
    )
}

@Composable
private fun BarAction(tag: String, @StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Icon(painterResource(icon), stringResource(label)) }
}

/**
 * [rows] are newest first, so index 0 is the end of the chat. The list starts there. A focused note or a search scrolls to its row.
 * A new row scrolls into view when the list is at the end. [rows] come from the same state as [state], so the indexes match.
 */
@Composable
private fun ScrollOnLoad(state: ChatUiState, rows: List<Entry>, focusNoteId: Long?, list: LazyListState) {
    var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.loaded, focusNoteId, state.queryWords) {
        if (!state.loaded) return@LaunchedEffect
        val index = rows.indexOfFirst { it is NoteEntry && it.item.note.id == focusNoteId }.coerceAtLeast(0)
        if (index > 0 || list.firstVisibleItemIndex > 0) list.scrollToItem(index)
    }
    LaunchedEffect(rows.size) {
        // A new note can bring a day chip: the old newest row is then at index 2.
        if (count > 0 && rows.size > count && list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0)
        count = rows.size
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatBar(state: ChatUiState, chatId: Long?, showBack: Boolean, onBack: () -> Unit, onAction: (ChatAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Search has its own button in the bar, so the menu does not repeat it.
    val items = listOfNotNull(
        SheetAction("chat_select_all", stringResource(R.string.chat_select_all), R.drawable.ic_done_all) { onAction(ChatAction.SELECT_ALL) }.takeIf { state.notes.isNotEmpty() },
        state.chat?.let { SheetAction("chat_rename", stringResource(R.string.chat_rename), R.drawable.ic_edit) { onAction(ChatAction.RENAME) } },
        state.chat?.let { SheetAction("chat_settings", stringResource(R.string.chat_settings), R.drawable.ic_tune) { onAction(ChatAction.SETTINGS) } },
        SheetAction("chat_export", stringResource(R.string.chat_export), R.drawable.ic_upload_file) { onAction(ChatAction.EXPORT) }.takeIf { state.notes.isNotEmpty() },
    )
    TopAppBar(
        title = { ChatTitle(state, chatId) },
        navigationIcon = { if (showBack) BarAction("back", R.string.back, R.drawable.ic_arrow_back, onBack) },
        actions = {
            BarAction("chat_search", R.string.chat_search, R.drawable.ic_search) { onAction(ChatAction.SEARCH) }
            if (items.isNotEmpty()) {
                Box {
                    BarAction("chat_menu", R.string.chat_more, R.drawable.ic_more_vert) { open = true }
                    PsstextMenu(expanded = open, onDismiss = { open = false }, items = items)
                }
            }
        },
    )
}

/** The field keeps its own text: a round trip through the state flow of the ViewModel can move the cursor while the user types. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatSearchBar(query: String, vm: ChatViewModel) {
    var text by rememberSaveable { mutableStateOf(query) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    val change: (String) -> Unit = {
        text = it
        vm.search(it)
    }
    val none = Color.Transparent
    TopAppBar(
        title = {
            TextField(
                text,
                change,
                Modifier.fillMaxWidth().focusRequester(focus).testTag("chat_search_field"),
                placeholder = { Text(stringResource(R.string.chat_search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = none,
                    unfocusedContainerColor = none,
                    focusedIndicatorColor = none,
                    unfocusedIndicatorColor = none,
                ),
            )
        },
        navigationIcon = { BarAction("chat_search_close", R.string.chat_search_close, R.drawable.ic_arrow_back, vm::closeSearch) },
        actions = { if (text.isNotEmpty()) BarAction("chat_search_clear", R.string.search_clear, R.drawable.ic_close) { change("") } },
    )
}

/** Today, Yesterday, else the weekday and the date in the user locale. DateUtils adds the year only for a different year. */
@Composable
private fun DayChip(entry: DayEntry) {
    val today = LocalDate.now()
    val label = when (entry.day) {
        today -> stringResource(R.string.chat_today)
        today.minusDays(1) -> stringResource(R.string.chat_yesterday)
        else -> DateUtils.formatDateTime(LocalContext.current, entry.at, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE)
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("day_${entry.day}"), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Text(label, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChatTitle(state: ChatUiState, chatId: Long?) {
    val chat = state.chat
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (chat != null) ChatAvatar(chat.title, chat.avatarPath, isGroup = chat.isGroup, size = 32.dp)
        val title = chat?.title ?: if (chatId == null) stringResource(R.string.no_chat) else ""
        Text(title, Modifier.testTag("chat_title"), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoteDialogs(kind: DialogKind, item: NoteItem, state: ChatUiState, vm: ChatViewModel, onExport: (Boolean?) -> Unit, onDismiss: () -> Unit) {
    val id = item.note.id
    when (kind) {
        DialogKind.TAGS -> TagsDialog(item.tags.map { it.id }.toSet(), state.tags, { vm.addTag(id, it) }, { vm.removeTag(id, it) }, onDismiss)
        DialogKind.EDIT -> EditDialog(item.transcript?.ownText(LocalContext.current::speakerLabel).orEmpty(), { vm.edit(id, it); onDismiss() }, onDismiss)
        DialogKind.RETRANSCRIBE -> RetranscribeDialog(state.models, state.languages, { model, lang, people -> vm.retranscribe(id, model, lang, people); onDismiss() }, onDismiss)
        DialogKind.MOVE -> MovePicker(state.chats, item.note.chatId, { to, name -> vm.moveAll(setOf(id), to, name); onDismiss() }, onDismiss)
        DialogKind.EXPORT -> ChatExport(state.chat?.title ?: stringResource(R.string.no_chat), state.notes, id) { onDismiss(); onExport(it) }
    }
}

/**
 * A long press selects the note. In the selection mode a tap toggles it. The Initial pass sees the touch before the word
 * text, the buttons and the seek bar. The gesture consumes the up of a selection tap and every event after a long press,
 * so these children cancel their own tap: a selection gesture does not also play or seek.
 * The key is constant: a restart when the selection starts dropped the rest of the long press, and the play button got its up.
 */
private fun Modifier.selectGestures(selecting: () -> Boolean, onToggle: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (selecting()) {
            awaitStillUp(down)?.let {
                it.consume()
                onToggle()
            }
            return@awaitEachGesture
        }
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            awaitStillUp(down)
            true
        }
        if (ended == true) return@awaitEachGesture
        onToggle()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/** The up of a touch that stayed still. Null when the touch moved past the touch slop: that is a scroll of the list. */
private suspend fun AwaitPointerEventScope.awaitStillUp(down: PointerInputChange): PointerInputChange? {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed) return change
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteBubble(item: NoteItem, state: ChatUiState, host: NoteHost) {
    val note = item.note
    val t = item.transcript
    val words = remember(t?.wordsJson, t?.edited) { decodeWords(t?.wordsJson).takeIf { t?.edited == false } }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val selected = note.id in host.selected
    val selecting by rememberUpdatedState(host.selecting)
    val toggle by rememberUpdatedState {
        if (!host.selecting) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        host.toggleSelect(note.id)
    }
    val copyLabel = stringResource(R.string.chat_action_copy)
    val favoriteLabel = stringResource(if (note.favorite) R.string.chat_action_unfavorite else R.string.chat_action_favorite)
    val deleteLabel = stringResource(R.string.chat_action_delete)
    // The note menu actions also exist as TalkBack custom actions (docs/PLAN.md section 10).
    val a11y = Modifier.semantics {
        this.selected = selected
        customActions = listOfNotNull(
            t?.let { tr -> CustomAccessibilityAction(copyLabel) { copy(context, tr.displayText(context)); true } },
            CustomAccessibilityAction(favoriteLabel) { host.vm.setFavorite(note.id, !note.favorite); true },
            CustomAccessibilityAction(deleteLabel) { host.delete(note.id); true },
        )
    }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).testTag("note_${note.id}").then(a11y).selectGestures({ selecting }) { toggle() },
            shape = MaterialTheme.shapes.medium,
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val canSummarize = t != null && t.language in state.summaryLanguages && note.id !in state.summarizing
                val menu = @Composable { NoteCorner(item, host, canSummarize) }
                // With no text, the status row is the first line: the menu sits beside it, so no empty row stays under it.
                if (t == null) {
                    Row {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { NoteStatusBlock(item, state, host) }
                        menu()
                    }
                } else {
                    NoteStatusBlock(item, state, host)
                }
                // The menu button floats in the top-right corner. The first line of the text stops before it and the
                // other lines use the full width, under the button.
                Box(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HiddenText(item) {
                            NoteText(item, words, host.player, host.find, MENU_GAP)
                            if (note.id in state.summarizing) Summarizing(note.id)
                            t?.summary?.let { Summary(note.id, it, host.find) }
                        }
                        if (note.usedFallbackModel && t != null) {
                            Text(stringResource(R.string.chat_used_model, state.modelNames[t.modelId] ?: t.modelId), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (item.tags.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item.tags.forEach { tag ->
                                    // An automatic category has a mark. The tags dialog removes it, and that teaches the category (K25).
                                    val auto = item.tagLinks.any { it.tagId == tag.id && it.source != TagSource.USER }
                                    SuggestionChip(
                                        onClick = { host.dialog(DialogKind.TAGS, note.id) },
                                        label = { Text(tag.name) },
                                        icon = if (auto) ({ Icon(painterResource(R.drawable.ic_auto_awesome), stringResource(R.string.chat_tag_auto), Modifier.size(16.dp)) }) else null,
                                        modifier = Modifier.testTag("note_tag_${note.id}_${tag.id}"),
                                    )
                                }
                            }
                        }
                    }
                    if (t != null) Box(Modifier.align(Alignment.TopEnd)) { menu() }
                }
                PlayerBar(note, host.player) { TimeChip(note) }
            }
        }
    }
}

/**
 * A note with a hiding category shows its text blurred under "<category>: tap to show" (docs/CLASSIFY-FAILURES.md K54).
 * The text shows for this screen visit only. The cover takes the taps, so links do not open before (docs/LINKS-FAILURES.md L9).
 */
@Composable
private fun HiddenText(item: NoteItem, content: @Composable ColumnScope.() -> Unit) {
    val hidden = item.hiddenBy
    var shown by remember(item.note.id) { mutableStateOf(false) }
    if (hidden == null || shown) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        return
    }
    Box {
        Column(Modifier.blur(HIDE_BLUR).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        Surface(
            onClick = { shown = true },
            modifier = Modifier.align(Alignment.Center).testTag("note_reveal_${item.note.id}"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_visibility), null, Modifier.size(18.dp))
                Text(stringResource(R.string.chat_hidden_reveal, hidden.name), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private val HIDE_BLUR = 10.dp

@Composable
private fun NoteStatusBlock(item: NoteItem, state: ChatUiState, host: NoteHost) {
    NoteHeader(item, state.chat?.showsSender == true)
    if (item.note.attribution == Attribution.UNCONFIRMED) ConfirmBanner(item.note.id, state.chat?.title ?: stringResource(R.string.no_chat), host)
    StatusAction(item.note, state, host)
}

/** The selection checkbox or the menu button. They keep their drawn size: the 48 dp touch minimum would make the first row taller than the text. */
@Composable
private fun NoteCorner(item: NoteItem, host: NoteHost, canSummarize: Boolean) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        // Centered on the first text line. Its right edge is the right edge of the player pill under it.
        Box(Modifier.offset(y = (-6).dp)) {
            if (host.selecting) {
                Checkbox(checked = item.note.id in host.selected, onCheckedChange = null, modifier = Modifier.size(32.dp).testTag("select_note_${item.note.id}"))
            } else {
                NoteMenu(item, host, canSummarize)
            }
        }
    }
}

/** Sender and status. It draws nothing for a done note of a private chat: no empty row. */
@Composable
private fun NoteHeader(item: NoteItem, showSender: Boolean) {
    val note = item.note
    val sender = note.sender?.takeIf { showSender }
    if (sender == null && note.status == NoteStatus.DONE) return
    Column {
        sender?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        // The text shows that a note is done, so only the other states need a chip.
        if (note.status != NoteStatus.DONE) NoteStatusChip(note.status, Modifier.testTag("note_status_${note.id}"))
    }
}

@Composable
private fun NoteMenu(item: NoteItem, host: NoteHost, canSummarize: Boolean) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    // A quiet upright pill in the color of the player: it must not pull the eye away from the text. It stays short so
    // the second line of the text, which uses the full width, passes under it.
    // The touch target is 48 dp. It reaches past the pill, but the layout keeps the size of the pill, so the text does not move.
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier.size(28.dp, 36.dp).requiredSize(48.dp)
            .clickable(interactions, indication = null, role = Role.Button) { open = true }
            .testTag("note_menu_${item.note.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(28.dp, 36.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Box(Modifier.indication(interactions, ripple()), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.chat_note_actions), Modifier.size(20.dp))
            }
        }
    }
    if (open) ActionSheet(null, noteActions(context, item, host, canSummarize), onDismiss = { open = false })
}

private fun noteActions(context: Context, item: NoteItem, host: NoteHost, canSummarize: Boolean): List<SheetAction> {
    val note = item.note
    val t = item.transcript
    val text = t?.displayText(context)
    // Groups by intent: give the text away, organize the note, redo it, delete it.
    fun action(tag: String, @StringRes label: Int, @DrawableRes icon: Int, group: Int, run: () -> Unit) = SheetAction(tag, context.getString(label), icon, group = group, onClick = run)
    val favorite = if (note.favorite) {
        action("action_favorite", R.string.chat_action_unfavorite, R.drawable.ic_star_filled, 1) { host.vm.setFavorite(note.id, false) }
    } else {
        action("action_favorite", R.string.chat_action_favorite, R.drawable.ic_star, 1) { host.vm.setFavorite(note.id, true) }
    }
    return listOfNotNull(
        text?.let { action("action_copy", R.string.chat_action_copy, R.drawable.ic_content_copy, 0) { copy(context, it) } },
        text?.let { action("action_share", R.string.chat_action_share, R.drawable.ic_share, 0) { share(context, it) } },
        text?.let { action("action_export", R.string.chat_export, R.drawable.ic_upload_file, 0) { host.dialog(DialogKind.EXPORT, note.id) } },
        favorite,
        action("action_tags", R.string.chat_action_tags, R.drawable.ic_label, 1) { host.dialog(DialogKind.TAGS, note.id) },
        action("action_summarize", R.string.chat_action_summarize, R.drawable.ic_auto_awesome, 1) { host.summarize(note.id) }.takeIf { canSummarize },
        t?.let { action("action_edit", R.string.chat_action_edit, R.drawable.ic_edit, 1) { host.dialog(DialogKind.EDIT, note.id) } },
        t?.previousText?.let { action("action_undo_edit", R.string.chat_action_undo_edit, R.drawable.ic_undo, 1) { host.vm.undoEdit(note.id) } },
        action("action_retranscribe", R.string.chat_action_retranscribe, R.drawable.ic_refresh, 2) { host.dialog(DialogKind.RETRANSCRIBE, note.id) },
        action("action_move", R.string.chat_action_move, R.drawable.ic_drive_file_move, 2) { host.dialog(DialogKind.MOVE, note.id) },
        SheetAction("action_delete", context.getString(R.string.chat_action_delete), R.drawable.ic_delete, destructive = true) { host.delete(note.id) },
    )
}

/** Favorite star and time of the note at the bottom end of the bubble, like a chat message. The star here adds no row to the bubble. */
@Composable
private fun TimeChip(note: VoiceNote) {
    val time = DateUtils.formatDateTime(LocalContext.current, note.receivedAt, DateUtils.FORMAT_SHOW_TIME)
    Surface(Modifier.testTag("note_time_${note.id}"), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (note.favorite) Icon(painterResource(R.drawable.ic_star_filled), stringResource(R.string.chat_favorite), Modifier.size(12.dp), tint = MaterialTheme.colorScheme.tertiary)
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MenuItem(tag: String, @StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), null) },
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
private fun ConfirmBanner(noteId: Long, chatTitle: String, host: NoteHost) {
    Surface(Modifier.padding(end = 12.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chat_from_chat, chatTitle), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { host.vm.confirm(noteId) }, modifier = Modifier.testTag("confirm_$noteId")) { Text(stringResource(R.string.chat_confirm)) }
            TextButton(onClick = { host.dialog(DialogKind.MOVE, noteId) }, modifier = Modifier.testTag("change_$noteId")) { Text(stringResource(R.string.chat_change)) }
        }
    }
}

/** Detail text and the one action that fixes the status, if any. */
@Composable
private fun StatusAction(note: VoiceNote, state: ChatUiState, host: NoteHost) {
    val detail = detailText(note) ?: return
    Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(detail, Modifier.testTag("note_detail_${note.id}"), style = MaterialTheme.typography.bodySmall, color = statusColor(note.status))
        when (note.status) {
            NoteStatus.NEEDS_MODEL -> note.detail?.let { state.offers[it] }?.let { offer ->
                val busy = offer.id in state.downloading
                FilledTonalButton(onClick = { host.vm.download(offer.id) }, enabled = !busy, modifier = Modifier.testTag("download_model_${note.id}")) {
                    Text(if (busy) stringResource(R.string.chat_downloading) else stringResource(R.string.chat_download_model, offer.name))
                }
            }
            NoteStatus.SKIPPED -> FilledTonalButton(onClick = { host.vm.transcribeSkipped(note.id) }, modifier = Modifier.testTag("transcribe_${note.id}")) {
                Text(stringResource(R.string.chat_transcribe))
            }
            NoteStatus.FAILED -> if (!note.fileMissing) {
                PsstextTonalButton(onClick = { host.vm.retranscribe(note.id, null, null) }, modifier = Modifier.testTag("retry_${note.id}")) {
                    Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.chat_retry), Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun detailText(note: VoiceNote): String? = when (note.status) {
    NoteStatus.NEEDS_MODEL -> note.detail?.let { stringResource(R.string.chat_detail_needs_model, languageName(it)) } ?: stringResource(R.string.chat_detail_needs_model_any)
    NoteStatus.FAILED, NoteStatus.SKIPPED -> stringResource(detailLabels[note.detail] ?: R.string.chat_detail_unknown)
    else -> null
}

/** [text] with the hits of [find] highlighted. */
@Composable
private fun found(text: String, find: ParsedQuery?): AnnotatedString {
    val style = highlightStyle()
    return remember(text, find, style) { highlighted(text, find?.let { SearchEngine.highlights(text, it) }.orEmpty(), style) }
}

/**
 * Translation first, the original folded below it (docs/PLAN.md 3). With word times, the original is the seek control.
 * A search unfolds the texts, so a hit is never in the hidden part.
 */
@Composable
private fun NoteText(item: NoteItem, words: List<TimedWord>?, player: ChatPlayer, find: ParsedQuery?, gap: Dp) {
    val t = item.transcript ?: return
    val note = item.note
    val id = note.id
    val bodyLarge = MaterialTheme.typography.bodyLarge
    val searching = find != null
    val turns = remember(t.turnsJson) { decodeTurns(t.turnsJson) }
    val original = @Composable { firstGap: Dp ->
        if (turns != null) TurnsBody(note, turns, words, player, find, firstGap, searching) else PlainBody(note, t.text, words, player, find, firstGap, searching)
    }
    val translation = t.translation
    if (translation == null) {
        original(gap)
        return
    }
    var open by rememberSaveable(id) { mutableStateOf(false) }
    Collapsible("translation_expand_$id", force = searching) { onLayout ->
        GapText(found(translation, find), gap, Modifier.testTag("note_translation_$id"), bodyLarge, onLayout, rememberSmartLinks(translation))
    }
    TextButton(onClick = { open = !open }, modifier = Modifier.testTag("note_original_$id")) {
        Icon(painterResource(R.drawable.ic_translate), null, Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        val language = t.language?.let(::languageName)
        Text(
            when {
                open -> stringResource(R.string.chat_hide_original)
                language != null -> stringResource(R.string.chat_show_original_from, language)
                else -> stringResource(R.string.chat_show_original)
            },
        )
    }
    AnimatedVisibility(open) { original(0.dp) }
}

/** The text of a note with no speaker turns: with word times the word that plays is highlighted. */
@Composable
private fun PlainBody(note: VoiceNote, text: String, words: List<TimedWord>?, player: ChatPlayer, find: ParsedQuery?, firstGap: Dp, searching: Boolean) {
    val id = note.id
    val starts = remember(text, words) { words?.let { alignWords(text, it) } }
    // Changes once for each word, not at each tick of the player.
    val focus by remember(words, player, id) { derivedStateOf { words?.let { starts?.getOrNull(currentWord(it, player.positionOf(id)))?.first } ?: -1 } }
    val links = rememberSmartLinks(text)
    Collapsible("note_expand_$id", force = searching, focus = focus) { onLayout ->
        val tag = Modifier.testTag("note_text_$id")
        if (words != null) {
            val position by rememberPosition(player, id)
            WordText(text, words, position, { player.seekTo(note, it, play = true) }, tag, find, firstGap, onLayout, links = links)
        } else {
            GapText(found(text, find), firstGap, tag, MaterialTheme.typography.bodyLarge, onLayout, links)
        }
    }
}

/**
 * Text that shows at most [COLLAPSED_LINES] lines when it is closed. The closed text is a fixed viewport over the full
 * layout: the last line fades out under the expand button, so the cut is clear. [focus] is the character offset of the
 * word that plays: the viewport scrolls to its line, so the text does not open while the note plays. [force] opens the
 * text and removes the button. The text is plain (no SelectionContainer), because a long press on the bubble selects the note.
 */
@Composable
internal fun Collapsible(tag: String, force: Boolean = false, focus: Int = -1, text: @Composable ((TextLayoutResult) -> Unit) -> Unit) {
    var open by rememberSaveable(tag) { mutableStateOf(false) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val cut = !force && (layout?.lineCount ?: 0) > COLLAPSED_LINES
    val folded = cut && !open
    val line = layout?.takeIf { focus in 0..it.layoutInput.text.length }?.getLineForOffset(focus) ?: -1
    LaunchedEffect(folded, line) { layout?.takeIf { folded }?.let { scroll.follow(it, line) } }
    val density = LocalDensity.current
    val button = 32.dp
    // The open text keeps the button on its last line when that line leaves room, else the button goes under the text.
    val roomAtEnd = layout?.let { it.getLineRight(it.lineCount - 1) + with(density) { button.toPx() } < it.size.width } == true
    val viewport = layout?.takeIf { folded }?.let { l ->
        Modifier.height(with(density) { l.getLineBottom(COLLAPSED_LINES - 1).toDp() })
            .fadeLastLine(l, scroll)
            .verticalScroll(scroll, enabled = false)
    } ?: when {
        // Before the first layout the line count is not known: the estimate stops a jump from the full height.
        layout == null && !force && !open -> Modifier.heightIn(max = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() } * COLLAPSED_LINES).clipToBounds()
        else -> Modifier.padding(bottom = if (cut && !roomAtEnd) button else 0.dp)
    }
    // The resize animation joins after the first text layout: the jump from the height estimate must not animate, or
    // the list moves while it scrolls. A modifier that joins measures its first size without an animation.
    // The clip goes WORD_PILL_PAD past the text on each side, so the pill of a word at a line edge is not cut.
    Box(Modifier.bleed(WORD_PILL_PAD).then(if (layout != null) Modifier.quickResize() else Modifier)) {
        Box(viewport.padding(horizontal = WORD_PILL_PAD)) { text { layout = it } }
        if (cut) {
            FilledTonalIconButton(onClick = { open = !open }, modifier = Modifier.align(Alignment.BottomEnd).padding(end = WORD_PILL_PAD).size(button).testTag(tag)) {
                Icon(
                    painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                    stringResource(if (open) R.string.chat_collapse else R.string.chat_expand),
                    Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Widens the box by [x] on each side, past the bounds that the parent gives. The content must pad itself by [x]. */
private fun Modifier.bleed(x: Dp) = layout { measurable, constraints ->
    val px = x.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + 2 * px, maxWidth = constraints.maxWidth + 2 * px))
    layout(placeable.width - 2 * px, placeable.height) { placeable.place(-px, 0) }
}

/** Fades the last visible line to transparent. At the end of the text nothing is cut, so nothing fades. */
private fun Modifier.fadeLastLine(layout: TextLayoutResult, scroll: ScrollState) =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        if (scroll.canScrollForward) {
            val fade = layout.getLineBottom(COLLAPSED_LINES - 1) - layout.getLineTop(COLLAPSED_LINES - 1)
            drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - fade, endY = size.height), blendMode = BlendMode.DstIn)
        }
    }

/**
 * Keeps [line] in the clear part of the viewport: when it goes above the top or into the faded last line, it becomes the
 * second visible line. Line -1 (no word plays) goes back to the top.
 */
private suspend fun ScrollState.follow(layout: TextLayoutResult, line: Int) {
    if (line < 0) {
        animateScrollTo(0)
        return
    }
    val clearEnd = value + layout.getLineTop(COLLAPSED_LINES - 1)
    if (layout.getLineTop(line) < value || layout.getLineBottom(line) > clearEnd) animateScrollTo(layout.getLineTop((line - 1).coerceAtLeast(0)).roundToInt())
}

private const val COLLAPSED_LINES = 6

/** Width that the first line of the text leaves free for the menu button (28 dp and an 8 dp gap). */
private val MENU_GAP = 36.dp

@Composable
private fun Summarizing(noteId: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.chat_summarizing), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WavyProgress(null, Modifier.fillMaxWidth().testTag("summarizing_$noteId"))
    }
}

@Composable
private fun Summary(noteId: Long, summary: String, find: ParsedQuery?) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.chat_summary), style = MaterialTheme.typography.labelLarge)
            Text(found(summary, find), Modifier.testTag("note_summary_$noteId"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
