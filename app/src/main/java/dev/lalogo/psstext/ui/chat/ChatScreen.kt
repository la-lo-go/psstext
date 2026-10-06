package dev.lalogo.psstext.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Attribution
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.data.db.VoiceNote
import dev.lalogo.psstext.engine.TimedWord
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.NoteStatusChip
import dev.lalogo.psstext.ui.components.PsstextSnackbarHost
import dev.lalogo.psstext.ui.components.WavyProgress
import dev.lalogo.psstext.ui.components.duration
import dev.lalogo.psstext.ui.components.fullTime
import dev.lalogo.psstext.ui.components.languageName
import dev.lalogo.psstext.ui.components.statusColor
import dev.lalogo.psstext.ui.components.windowTestTags
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class DialogKind { TAGS, EDIT, RETRANSCRIBE, MOVE }

private data class NoteDialog(val kind: DialogKind, val noteId: Long)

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
) {
    val selecting get() = selected.isNotEmpty()
}

private enum class SelectAction { CLOSE, ALL, FAVORITE, TAG, MOVE, DELETE, COPY }

private enum class BulkDialog { TAGS, MOVE }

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
    var dialog by remember { mutableStateOf<NoteDialog?>(null) }
    var bulk by remember { mutableStateOf<BulkDialog?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable(chatId) { mutableStateOf(emptySet<Long>()) }
    // Notes that leave the list (moved or deleted elsewhere) leave the selection. The order is the list order.
    val chosen = remember(selection, state.notes) { state.notes.mapNotNullTo(LinkedHashSet()) { it.note.id.takeIf(selection::contains) } }
    val chosenItems = state.notes.filter { it.note.id in chosen }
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
    )
    val onSelectAction: (SelectAction) -> Unit = { action ->
        when (action) {
            SelectAction.CLOSE -> selection = emptySet()
            SelectAction.ALL -> selection = state.notes.mapTo(LinkedHashSet()) { it.note.id }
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
                copy(context, chosenItems.mapNotNull { it.transcript?.let { t -> t.translation ?: t.text } }.joinToString("\n\n"))
                selection = emptySet()
            }
        }
    }
    val languages = remember(state.notes) { state.notes.mapNotNullTo(HashSet()) { it.transcript?.language } }
    LaunchedEffect(languages) { vm.checkSummaryLanguages(languages) }
    BackHandler(enabled = chosen.isNotEmpty()) { selection = emptySet() }
    ScrollOnLoad(state, focusNoteId, list)
    Scaffold(
        topBar = {
            if (chosen.isNotEmpty()) {
                SelectionBar(chosen.size, chosenItems.all { it.note.favorite }, onSelectAction)
            } else {
                TopAppBar(
                    title = { ChatTitle(state, chatId) },
                    navigationIcon = {
                        if (showBack) IconButton(onClick = onBack, modifier = Modifier.testTag("back")) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
                    },
                    actions = {
                        if (state.chat != null) {
                            IconButton(onClick = { settingsOpen = true }, modifier = Modifier.testTag("chat_settings")) {
                                Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.chat_settings))
                            }
                        }
                    },
                )
            }
        },
        snackbarHost = { PsstextSnackbarHost(snackbar) },
    ) { padding ->
        if (state.loaded && state.notes.isEmpty()) {
            EmptyState(R.drawable.ic_chat, stringResource(R.string.chat_empty), Modifier.padding(padding))
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.notes, key = { it.note.id }) { NoteBubble(it, state, host) }
        }
    }
    state.chat?.takeIf { settingsOpen }?.let {
        ChatSettingsSheet(it, state, vm, onMerged = { settingsOpen = false; onBack() }) { settingsOpen = false }
    }
    dialog?.let { d -> state.notes.firstOrNull { it.note.id == d.noteId }?.let { NoteDialogs(d.kind, it, state, vm) { dialog = null } } }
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
            BulkDialog.MOVE -> MoveDialog(state.chats, chatId, { vm.moveAll(chosen, it); close() }, close)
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

/** Scrolls once per focus to the focused note, else to the newest note. A new note scrolls into view when the list is at the end. */
@Composable
private fun ScrollOnLoad(state: ChatUiState, focusNoteId: Long?, list: LazyListState) {
    var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.loaded, focusNoteId) {
        if (!state.loaded) return@LaunchedEffect
        val index = state.notes.indexOfFirst { it.note.id == focusNoteId }.takeIf { it >= 0 } ?: state.notes.lastIndex
        if (index >= 0) list.scrollToItem(index)
    }
    LaunchedEffect(state.notes.size) {
        val atEnd = (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= count - 1
        if (count > 0 && state.notes.size > count && atEnd) list.animateScrollToItem(state.notes.lastIndex)
        count = state.notes.size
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
private fun NoteDialogs(kind: DialogKind, item: NoteItem, state: ChatUiState, vm: ChatViewModel, onDismiss: () -> Unit) {
    val id = item.note.id
    when (kind) {
        DialogKind.TAGS -> TagsDialog(item.tags.map { it.id }.toSet(), state.tags, { vm.addTag(id, it) }, { vm.removeTag(id, it) }, onDismiss)
        DialogKind.EDIT -> EditDialog(item.transcript?.text.orEmpty(), { vm.edit(id, it); onDismiss() }, onDismiss)
        DialogKind.RETRANSCRIBE -> RetranscribeDialog(state.models, state.languages, { model, lang -> vm.retranscribe(id, model, lang); onDismiss() }, onDismiss)
        DialogKind.MOVE -> MoveDialog(state.chats, item.note.chatId, { vm.move(id, it); onDismiss() }, onDismiss)
    }
}

/**
 * A long press selects the note. In the selection mode a tap toggles it. The Initial pass sees the touch before the word
 * links, the buttons and the text of the bubble, and the consumed events stop them, so a selection gesture does not also seek or play.
 */
private fun Modifier.selectGestures(selecting: Boolean, onToggle: () -> Unit) = pointerInput(selecting) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (selecting) {
            waitForUpOrCancellation(PointerEventPass.Initial)?.let {
                it.consume()
                onToggle()
            }
            return@awaitEachGesture
        }
        var held = true
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            waitForUpOrCancellation(PointerEventPass.Initial)
            held = false
        }
        if (!held) return@awaitEachGesture
        onToggle()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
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
    val fold = rememberFold("note_expand_${note.id}")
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
            t?.let { tr -> CustomAccessibilityAction(copyLabel) { copy(context, tr.translation ?: tr.text); true } },
            CustomAccessibilityAction(favoriteLabel) { host.vm.setFavorite(note.id, !note.favorite); true },
            CustomAccessibilityAction(deleteLabel) { host.delete(note.id); true },
        )
    }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).testTag("note_${note.id}").then(a11y).selectGestures(host.selecting) { toggle() },
            shape = MaterialTheme.shapes.medium,
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val canSummarize = t != null && t.language in state.summaryLanguages && note.id !in state.summarizing
                NoteHeader(item, state.chat?.isGroup == true, host, canSummarize)
                if (note.attribution == Attribution.UNCONFIRMED) ConfirmBanner(note.id, state.chat?.title ?: stringResource(R.string.no_chat), host)
                StatusAction(note, state, host)
                Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NoteText(item, words, host.player, fold)
                    if (note.id in state.summarizing) Summarizing(note.id)
                    t?.summary?.let { Summary(note.id, it) }
                    if (note.usedFallbackModel && t != null) {
                        Text(stringResource(R.string.chat_used_model, state.modelNames[t.modelId] ?: t.modelId), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (item.tags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.tags.forEach { tag -> SuggestionChip(onClick = { host.dialog(DialogKind.TAGS, note.id) }, label = { Text(tag.name) }) }
                        }
                    }
                }
                PlayerBar(note, host.player) { FoldButton(fold) }
            }
        }
    }
}

@Composable
private fun NoteHeader(item: NoteItem, isGroup: Boolean, host: NoteHost, canSummarize: Boolean) {
    val note = item.note
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            if (isGroup && note.sender != null) Text(note.sender, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${fullTime(context, note.receivedAt)} · ${duration(note.durationMs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NoteStatusChip(note.status, Modifier.testTag("note_status_${note.id}"))
                if (note.favorite) Icon(painterResource(R.drawable.ic_star_filled), stringResource(R.string.chat_favorite), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
        }
        if (host.selecting) {
            Checkbox(checked = note.id in host.selected, onCheckedChange = null, modifier = Modifier.padding(14.dp).testTag("select_note_${note.id}"))
        } else {
            NoteMenu(item, host, canSummarize)
        }
    }
}

@Composable
private fun NoteMenu(item: NoteItem, host: NoteHost, canSummarize: Boolean) {
    val note = item.note
    val t = item.transcript
    val text = t?.let { it.translation ?: it.text }
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("note_menu_${note.id}")) { Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.chat_note_actions)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.windowTestTags()) {
            val pick: (() -> Unit) -> Unit = { action ->
                open = false
                action()
            }
            if (text != null) {
                MenuItem("action_copy", R.string.chat_action_copy, R.drawable.ic_content_copy) { pick { copy(context, text) } }
                MenuItem("action_share", R.string.chat_action_share, R.drawable.ic_share) { pick { share(context, text) } }
            }
            val favorite = if (note.favorite) R.string.chat_action_unfavorite else R.string.chat_action_favorite
            MenuItem("action_favorite", favorite, if (note.favorite) R.drawable.ic_star_filled else R.drawable.ic_star) { pick { host.vm.setFavorite(note.id, !note.favorite) } }
            MenuItem("action_tags", R.string.chat_action_tags, R.drawable.ic_label) { pick { host.dialog(DialogKind.TAGS, note.id) } }
            if (canSummarize) MenuItem("action_summarize", R.string.chat_action_summarize, R.drawable.ic_auto_awesome) { pick { host.summarize(note.id) } }
            if (t != null) MenuItem("action_edit", R.string.chat_action_edit, R.drawable.ic_edit) { pick { host.dialog(DialogKind.EDIT, note.id) } }
            if (t?.previousText != null) MenuItem("action_undo_edit", R.string.chat_action_undo_edit, R.drawable.ic_undo) { pick { host.vm.undoEdit(note.id) } }
            MenuItem("action_retranscribe", R.string.chat_action_retranscribe, R.drawable.ic_refresh) { pick { host.dialog(DialogKind.RETRANSCRIBE, note.id) } }
            MenuItem("action_move", R.string.chat_action_move, R.drawable.ic_drive_file_move) { pick { host.dialog(DialogKind.MOVE, note.id) } }
            MenuItem("action_delete", R.string.chat_action_delete, R.drawable.ic_delete) { pick { host.delete(note.id) } }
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
                TextButton(onClick = { host.vm.retranscribe(note.id, null, null) }, modifier = Modifier.testTag("retry_${note.id}")) { Text(stringResource(R.string.chat_retry)) }
            }
            else -> Unit
        }
    }
}

@Composable
private fun detailText(note: VoiceNote): String? = when (note.status) {
    NoteStatus.NEEDS_MODEL -> stringResource(R.string.chat_detail_needs_model, note.detail?.let(::languageName) ?: "?")
    NoteStatus.FAILED, NoteStatus.SKIPPED -> stringResource(detailLabels[note.detail] ?: R.string.chat_detail_unknown)
    else -> null
}

/** Translation first, the original folded below it (docs/PLAN.md 3). With word times, the original is the seek control. */
@Composable
private fun NoteText(item: NoteItem, words: List<TimedWord>?, player: ChatPlayer, fold: Fold) {
    val t = item.transcript ?: return
    val note = item.note
    val id = note.id
    val bodyLarge = MaterialTheme.typography.bodyLarge
    val original = @Composable {
        Collapsible(fold, expandOn = words != null && player.isPlaying(id)) { lines, onLayout ->
            val tag = Modifier.testTag("note_text_$id")
            if (words != null) {
                val position by rememberPosition(player, id)
                WordText(words, position, { player.seekTo(note, it, play = true) }, tag, lines, onLayout)
            } else {
                Text(t.text, tag, style = bodyLarge, maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = onLayout)
            }
        }
    }
    val translation = t.translation
    if (translation == null) {
        original()
        return
    }
    var open by rememberSaveable(id) { mutableStateOf(false) }
    val translationFold = rememberFold("translation_expand_$id")
    Column {
        Collapsible(translationFold) { lines, onLayout ->
            Text(translation, Modifier.testTag("note_translation_$id"), style = bodyLarge, maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = onLayout)
        }
        FoldButton(translationFold, Modifier.align(Alignment.End))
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
    AnimatedVisibility(open) { original() }
}

/**
 * Fold state of one text. The button can live away from the text (the original's button is in the player row), so the
 * text reports whether it is cut and whether it is on screen: a hidden original must not show a button.
 */
@Stable
private class Fold(val tag: String, openState: MutableState<Boolean>) {
    var open by openState
    var cut by mutableStateOf(false)
    var shown by mutableStateOf(false)
    val canToggle get() = shown && (open || cut)
}

@Composable
private fun rememberFold(tag: String): Fold {
    val open = rememberSaveable(tag) { mutableStateOf(false) }
    return remember(tag) { Fold(tag, open) }
}

/**
 * Text of at most [COLLAPSED_LINES] lines. [expandOn] opens it: while the note plays, the highlighted word must stay
 * visible. The text is plain (no SelectionContainer), because a long press on the bubble selects the note.
 */
@Composable
private fun Collapsible(fold: Fold, expandOn: Boolean = false, text: @Composable (Int, (TextLayoutResult) -> Unit) -> Unit) {
    LaunchedEffect(expandOn) { if (expandOn) fold.open = true }
    DisposableEffect(fold) {
        fold.shown = true
        onDispose { fold.shown = false }
    }
    text(if (fold.open) Int.MAX_VALUE else COLLAPSED_LINES) { fold.cut = it.hasVisualOverflow }
}

@Composable
private fun FoldButton(fold: Fold, modifier: Modifier = Modifier) {
    if (!fold.canToggle) return
    IconButton(onClick = { fold.open = !fold.open }, modifier = modifier.size(40.dp).testTag(fold.tag)) {
        Icon(
            painterResource(if (fold.open) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
            stringResource(if (fold.open) R.string.chat_collapse else R.string.chat_expand),
        )
    }
}

private const val COLLAPSED_LINES = 6

@Composable
private fun Summarizing(noteId: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.chat_summarizing), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WavyProgress(null, Modifier.fillMaxWidth().testTag("summarizing_$noteId"))
    }
}

@Composable
private fun Summary(noteId: Long, summary: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.chat_summary), style = MaterialTheme.typography.labelLarge)
            Text(summary, Modifier.testTag("note_summary_$noteId"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
