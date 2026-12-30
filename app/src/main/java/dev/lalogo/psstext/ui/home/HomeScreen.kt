package dev.lalogo.psstext.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import android.net.Uri
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.SourceGrant
import dev.lalogo.psstext.data.startUri
import dev.lalogo.psstext.ui.components.ActionSheet
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.db.hiddenBy
import dev.lalogo.psstext.data.db.ActionCount
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.search.ParsedQuery
import dev.lalogo.psstext.search.QueryToken
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.SearchResult
import dev.lalogo.psstext.ui.components.ActionSheet
import dev.lalogo.psstext.ui.components.AddFab
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.ChatPicker
import dev.lalogo.psstext.ui.components.ConfirmDialog
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.NoteStatusChip
import dev.lalogo.psstext.ui.components.PsstextButton
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextMenu
import dev.lalogo.psstext.ui.components.PsstextSearchBar
import dev.lalogo.psstext.ui.components.PsstextSnackbarHost
import dev.lalogo.psstext.ui.components.PsstextTextButton
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.SectionHeader
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.SegmentGap
import dev.lalogo.psstext.ui.components.SegmentedChatRow
import dev.lalogo.psstext.ui.components.SheetAction
import dev.lalogo.psstext.ui.components.SmallLoadingIndicator
import dev.lalogo.psstext.ui.components.duration
import dev.lalogo.psstext.ui.components.highlightStyle
import dev.lalogo.psstext.ui.components.highlighted
import dev.lalogo.psstext.ui.components.segmentShape
import dev.lalogo.psstext.ui.components.segmentedItems
import dev.lalogo.psstext.ui.components.shortTime
import dev.lalogo.psstext.ui.components.snippet
import dev.lalogo.psstext.ui.nav.AppDestination
import dev.lalogo.psstext.ui.share.SharePickChatSheet
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import java.io.Serializable
import org.koin.androidx.compose.koinViewModel

private data class MenuEntry(val tag: String, @StringRes val label: Int, @DrawableRes val icon: Int, val destination: AppDestination)

/** Entries of the overflow menu: content screens, then app screens. */
private val menuEntries = listOf(
    MenuEntry("menu_tags", R.string.home_menu_tags, R.drawable.ic_label, AppDestination.Tags),
    MenuEntry("menu_archive", R.string.home_menu_archive, R.drawable.ic_archive, AppDestination.Archive),
    MenuEntry("menu_trash", R.string.home_menu_trash, R.drawable.ic_delete, AppDestination.Trash),
    MenuEntry("menu_stats", R.string.home_menu_stats, R.drawable.ic_bar_chart, AppDestination.Stats),
    MenuEntry("menu_settings", R.string.home_menu_settings, R.drawable.ic_settings, AppDestination.Settings),
)

/** A dialog of Home: the selection bar opens Rename and Merge, the menu of the notes without a chat opens MoveAll. It holds chat IDs, so that it survives a rotation. */
private sealed interface HomeDialog : Serializable {
    data class Rename(val chat: Long) : HomeDialog
    /** The user chooses which of the selected [chats] to keep. */
    data class MergeKeep(val chats: List<Long>) : HomeDialog
    data class MergeConfirm(val sources: List<Long>, val target: Long) : HomeDialog
    data object MoveAll : HomeDialog
}

/**
 * Chat actions of one row. Pin and archive exist as swipe and accessibility custom actions, and in the selection bar.
 * A long press and, in the selection mode, a tap call [toggle]. [deleteAll] trashes the notes of "No chat".
 */
private class RowActions(
    val open: (Long?) -> Unit,
    val toggle: (Long) -> Unit,
    val pin: (Chat, Boolean) -> Unit,
    val archive: (Chat) -> Unit,
    val deleteAll: () -> Unit,
    val dialog: (HomeDialog) -> Unit,
)

@Composable
fun HomeScreen(initialQuery: String?, selectedChatId: Long?, hasSelection: Boolean, onOpenChat: (Long?) -> Unit, onNavigate: (AppDestination) -> Unit) {
    val vm: HomeViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    LaunchedEffect(initialQuery) { initialQuery?.let(vm::setQuery) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::folderPicked) }
    val filePicker = rememberLauncherForActivityResult(PickAudioFiles(), vm::filesPicked)
    val archived = stringResource(R.string.home_archived)
    val undo = stringResource(R.string.home_undo)
    val resources = LocalResources.current
    var dialog by rememberSaveable { mutableStateOf<HomeDialog?>(null) }
    // The trash job runs in the ViewModel scope. Only the snackbar ends when Home leaves the screen.
    fun <T> undoable(job: Deferred<T>, message: (T) -> String, restore: (T) -> Unit) = scope.launch {
        val result = job.await()
        if (snackbar.showSnackbar(message(result), undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) restore(result)
    }
    val actions = RowActions(
        open = onOpenChat,
        toggle = vm::toggleSelected,
        pin = vm::setPinned,
        archive = { chat ->
            vm.setArchived(chat, true)
            scope.launch {
                if (snackbar.showSnackbar(archived, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.setArchived(chat, false)
            }
        },
        deleteAll = { undoable(vm.deleteUnassigned(), { resources.getQuantityString(R.plurals.home_notes_deleted, it.size, it.size) }, vm::restoreNotes) },
        dialog = { dialog = it },
    )
    val chosen = remember(state.pinned, state.others, state.selected) { (state.pinned + state.others).map(ChatSummary::chat).filter { it.id in state.selected } }
    val selection = SelectionActions(
        close = vm::clearSelection,
        merge = { dialog = HomeDialog.MergeKeep(chosen.map(Chat::id)) },
        pin = vm::pinSelected,
        archive = {
            val chats = vm.archiveSelected()
            scope.launch {
                val message = resources.getQuantityString(R.plurals.home_chats_archived, chats.size, chats.size)
                if (snackbar.showSnackbar(message, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.setArchivedAll(chats, false)
            }
        },
        delete = { undoable(vm.deleteSelected(), { resources.getQuantityString(R.plurals.home_chats_deleted, it.size, it.size) }, vm::restoreChats) },
        mute = { chosen.singleOrNull()?.let { vm.setMuted(it, !it.muted) }; vm.clearSelection() },
        rename = { chosen.singleOrNull()?.let { dialog = HomeDialog.Rename(it.id) } },
    )
    BackHandler(enabled = chosen.isNotEmpty(), onBack = vm::clearSelection)
    val selected = selectedChatId.takeIf { hasSelection }
    val transcribeLabel = stringResource(R.string.home_transcribe_file)
    var choosingSource by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = { if (chosen.isEmpty()) HomeTopBar(query, initialQuery, state.tokens, vm, onNavigate) else HomeSelectionBar(chosen, selection) },
        snackbarHost = { PsstextSnackbarHost(snackbar) },
        floatingActionButton = {
            // A plain "+" imports audio files to transcribe.
            AddFab(transcribeLabel, "transcribe_file") {
                // With 2 or more source folders the user chooses where to start: a call recording and a voice note live in different places.
                val sources = Sources.scanned.filter { it.id in state.grants }
                if (sources.size > 1) choosingSource = true else filePicker.launch(sources.firstOrNull()?.let { state.grants.getValue(it.id).startUri() })
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + FAB_SPACE),
        ) {
            // The item is always there. The list keeps its first visible item in place, so a row that comes later would sit behind the filters.
            item(key = "queue") { if (state.running + state.queued > 0) QueueRow(state.running, state.queued) }
            if (state.needsGrant) item(key = "grant") { GrantBanner { folderPicker.launch(Sources.WHATSAPP.initialUri) } }
            if (query.isBlank()) chatItems(state, selected, hasSelection, actions) else searchItems(state) { onNavigate(AppDestination.Chat(it.note.chatId, it.note.id)) }
        }
    }
    if (choosingSource) {
        SourceStartSheet(Sources.scanned.filter { it.id in state.grants }, state.grants, onPick = filePicker::launch) { choosingSource = false }
    }
    if (state.pickUris.isNotEmpty()) {
        SharePickChatSheet(
            uris = state.pickUris,
            onDone = {
                vm.dismissPick()
                onOpenChat(it)
            },
            onDismiss = vm::dismissPick,
        )
    }
    dialog?.let { HomeDialogs(it, (state.pinned + state.others).map(ChatSummary::chat), vm) { next -> dialog = next } }
}

private fun Source.addLabel() = when {
    isCalls -> R.string.home_add_calls
    this == Sources.BUSINESS -> R.string.home_add_business
    else -> R.string.home_add_whatsapp
}

/** The folders to start the file picker in: one row for each source with a grant, and one for the place the system remembers. */
@Composable
private fun SourceStartSheet(sources: List<Source>, grants: Map<String, SourceGrant>, onPick: (Uri?) -> Unit, onDismiss: () -> Unit) {
    val actions = sources.map { source ->
        SheetAction("add_from_${source.id}", stringResource(source.addLabel()), if (source.isCalls) R.drawable.ic_call else R.drawable.ic_whatsapp) { onPick(grants.getValue(source.id).startUri()) }
    } + SheetAction("add_from_other", stringResource(R.string.home_add_other), R.drawable.ic_file_open) { onPick(null) }
    ActionSheet(stringResource(R.string.home_add_from), actions, onDismiss)
}

/** [onChange] null closes the dialog. */
@Composable
private fun HomeDialogs(dialog: HomeDialog, chats: List<Chat>, vm: HomeViewModel, onChange: (HomeDialog?) -> Unit) {
    val close = { onChange(null) }
    fun chat(id: Long) = chats.firstOrNull { it.id == id }
    when (dialog) {
        is HomeDialog.Rename -> chat(dialog.chat)?.let { chat -> RenameDialog(chat.title, { vm.rename(chat, it); vm.clearSelection(); close() }, close) }
        is HomeDialog.MergeKeep -> ChatPicker(
            stringResource(R.string.home_merge_keep_title),
            dialog.chats.mapNotNull(::chat),
            "merge",
            onPick = { onChange(HomeDialog.MergeConfirm(dialog.chats, it.id)) },
            onDismiss = close,
        )
        is HomeDialog.MergeConfirm -> chat(dialog.target)?.let { target ->
            ConfirmDialog(
                title = stringResource(R.string.home_merge_confirm_title, target.title),
                text = pluralStringResource(R.plurals.home_merge_many_confirm_text, dialog.sources.size - 1, dialog.sources.size - 1, target.title),
                confirmLabel = stringResource(R.string.home_merge),
                confirmTag = "confirm_merge",
                onConfirm = { vm.merge(dialog.sources.mapNotNull(::chat), target); close() },
                onDismiss = close,
                icon = R.drawable.ic_drive_file_move,
            )
        }
        HomeDialog.MoveAll -> ChatPicker(
            stringResource(R.string.home_move_all_title),
            chats,
            "move_all",
            onPick = { vm.moveUnassigned(it.id, null); close() },
            onDismiss = close,
            onCreate = { vm.moveUnassigned(null, it); close() },
        )
    }
}

@Composable
private fun RenameDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(title) }
    val valid = value.isNotBlank() && value.trim() != title
    PsstextDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.home_rename_title),
        confirmButton = {
            PsstextTextButton(onClick = { onSave(value) }, enabled = valid, modifier = Modifier.testTag("rename_save")) { Text(stringResource(R.string.home_save)) }
        },
        dismissButton = { PsstextTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        OutlinedTextField(
            value,
            { value = it },
            Modifier.fillMaxWidth().testTag("rename_field"),
            label = { Text(stringResource(R.string.home_rename_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (valid) onSave(value) }),
        )
    }
}

private val FAB_SPACE = 128.dp

@Composable
private fun HomeTopBar(query: String, initialQuery: String?, tokens: List<QueryToken>, vm: HomeViewModel, onNavigate: (AppDestination) -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PsstextSearchBar(query, vm::setQuery, stringResource(R.string.search_hint), Modifier.weight(1f), openedWith = initialQuery)
            OverflowMenu(onNavigate)
        }
        FilterChips(query, tokens, vm::removeToken, vm::addFilter)
    }
}

@Composable
private fun OverflowMenu(onNavigate: (AppDestination) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val items = menuEntries.map { e -> SheetAction(e.tag, stringResource(e.label), e.icon) { onNavigate(e.destination) } }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu")) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.home_menu))
        }
        PsstextMenu(expanded = open, onDismiss = { open = false }, items = items)
    }
}

/**
 * Chips and typed operators are the same data (docs/PLAN.md 8.2): a chip edits the query text, the text makes the chips.
 * The usual operators are filter chips that toggle. Other typed operators show as input chips with a remove icon.
 */
@Composable
private fun FilterChips(query: String, tokens: List<QueryToken>, onRemove: (QueryToken) -> Unit, onAdd: (String) -> Unit) {
    val present = remember(query) { query.split(' ').toSet() }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tokens.filter { it.text !in FILTER_SUGGESTIONS }.forEach { TokenChip(it, onRemove) }
        FILTER_SUGGESTIONS.forEach { op ->
            val on = op in present
            FilterChip(
                selected = on,
                onClick = { tokens.firstOrNull { it.text == op }?.let(onRemove) ?: onAdd(op) },
                label = { Text(op) },
                leadingIcon = if (on) ({ Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                modifier = Modifier.testTag(if (on) "filter_$op" else "add_filter_$op"),
            )
        }
    }
}

@Composable
private fun TokenChip(token: QueryToken, onRemove: (QueryToken) -> Unit) {
    val invalid = !token.valid
    val errorMark: (@Composable () -> Unit)? = if (!invalid) null else {
        { Icon(painterResource(R.drawable.ic_error), stringResource(R.string.search_invalid_filter), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
    }
    val colors = if (invalid) {
        InputChipDefaults.inputChipColors(containerColor = MaterialTheme.colorScheme.errorContainer, labelColor = MaterialTheme.colorScheme.onErrorContainer)
    } else {
        InputChipDefaults.inputChipColors()
    }
    InputChip(
        selected = !invalid,
        onClick = { onRemove(token) },
        label = { Text(token.text) },
        leadingIcon = errorMark,
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_remove_filter, token.text), Modifier.size(18.dp)) },
        colors = colors,
        modifier = Modifier.testTag("filter_${token.text}"),
    )
}

@Composable
private fun GrantBanner(onGrant: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("grant_banner"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_folder_open), null)
                Text(stringResource(R.string.home_grant_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(R.string.home_grant_body), style = MaterialTheme.typography.bodyMedium)
            // The button takes the tertiary role of the card: a primary button on a tertiary container clashes.
            PsstextButton(
                onClick = onGrant,
                modifier = Modifier.testTag("grant_folder"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
            ) { Text(stringResource(R.string.home_grant_button)) }
        }
    }
}

private fun LazyListScope.chatItems(state: HomeUiState, selected: Long?, hasSelection: Boolean, actions: RowActions) {
    if (state.loaded && state.pinned.isEmpty() && state.others.isEmpty() && state.unassigned == 0) {
        item(key = "empty") { EmptyState(R.drawable.ic_mic, stringResource(R.string.home_empty)) }
        return
    }
    if (state.pinned.isNotEmpty()) {
        item(key = "h_pinned") { SectionHeader(stringResource(R.string.home_pinned)) }
        segmentedItems(state.pinned, key = { it.chat.id }) { seg, it -> ChatRow(it, seg, selected == it.chat.id, state.selected, actions) }
        item(key = "h_chats") { SectionHeader(stringResource(R.string.home_chats)) }
    }
    // "Unassigned" is the last row of the chats group, so it reads as one more chat and not as a loose row.
    val count = state.others.size + if (state.unassigned > 0) 1 else 0
    itemsIndexed(state.others, key = { _, it -> it.chat.id }) { i, it -> ChatRow(it, Segment(i, count), selected == it.chat.id, state.selected, actions) }
    if (state.unassigned > 0) item(key = "none") { NoChatRow(Segment(count - 1, count), state.unassigned, state.unassignedActions, hasSelection && selected == null, state.selected.isNotEmpty(), actions) }
}

/** Rows of a group sit 16 dp from the screen edges, as the search bar, with the segmented gap between them. */
private val RowPadding = Modifier.padding(horizontal = 16.dp).padding(bottom = SegmentGap)

@Composable
private fun ChatRow(s: ChatSummary, segment: Segment, open: Boolean, picked: Set<Long>, actions: RowActions) {
    val chat by rememberUpdatedState(s.chat)
    val swipe = rememberSwipeToDismissBoxState()
    val checked = s.chat.id in picked
    val selecting = picked.isNotEmpty()
    val selectedLabel = stringResource(R.string.home_row_selected)
    // The swipe runs the action and returns to rest. An archived chat leaves the list anyway.
    LaunchedEffect(swipe.currentValue) {
        when (swipe.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> actions.pin(chat, !chat.pinned)
            SwipeToDismissBoxValue.EndToStart -> actions.archive(chat)
            SwipeToDismissBoxValue.Settled -> return@LaunchedEffect
        }
        swipe.reset()
    }
    val pinLabel = stringResource(if (s.chat.pinned) R.string.home_unpin else R.string.home_pin)
    val archiveLabel = stringResource(R.string.home_archive)
    val renameLabel = stringResource(R.string.home_rename)
    val context = LocalContext.current
    // The swipe background takes the shape of the row, so a swipe shows a colored card and not a square strip.
    SwipeToDismissBox(
        state = swipe,
        modifier = RowPadding.clip(segmentShape(segment)),
        enableDismissFromStartToEnd = !selecting,
        enableDismissFromEndToStart = !selecting,
        backgroundContent = { SwipeBackground(swipe.dismissDirection, pinLabel, archiveLabel) },
    ) {
        SegmentedChatRow(
            segment,
            s.chat.title,
            s.lastHiddenBy?.let { stringResource(R.string.notify_hidden, it) } ?: s.lastText ?: stringResource(R.string.home_no_text),
            open || checked,
            leading = { if (checked) SelectedAvatar(AVATAR_SIZE) else ChatAvatar(s.chat.title, s.chat.avatarPath, isGroup = s.chat.isGroup, size = AVATAR_SIZE) },
            trailing = { RowTrailing(s.lastAt?.let { shortTime(context, it) }, ActionCount(s.actionCount, s.failedCount), s.chat.pinned) },
            onClick = { if (selecting) actions.toggle(s.chat.id) else actions.open(s.chat.id) },
            onLongClick = { actions.toggle(s.chat.id) },
            modifier = Modifier
                .semantics {
                    if (selecting) selected = checked
                    if (checked) stateDescription = selectedLabel
                    customActions = listOf(
                        CustomAccessibilityAction(renameLabel) { actions.dialog(HomeDialog.Rename(chat.id)); true },
                        CustomAccessibilityAction(pinLabel) { actions.pin(chat, !chat.pinned); true },
                        CustomAccessibilityAction(archiveLabel) { actions.archive(chat); true },
                    )
                }
                .testTag("chat_row_${s.chat.id}"),
        )
    }
}

/** Avatar and title on top of a long-press sheet, so the user sees which chat the actions change. */
@Composable
private fun SheetHeader(title: String, avatar: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        avatar()
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue, pinLabel: String, archiveLabel: String) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val pin = direction == SwipeToDismissBoxValue.StartToEnd
    Row(
        Modifier.fillMaxSize().background(if (pin) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (pin) Arrangement.Start else Arrangement.End,
    ) {
        Icon(painterResource(if (pin) R.drawable.ic_push_pin else R.drawable.ic_archive), null)
        Text(if (pin) pinLabel else archiveLabel, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun RowTrailing(time: String?, count: ActionCount, pinned: Boolean) {
    val actionCount = count.actions
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        time?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pinned) Icon(painterResource(R.drawable.ic_push_pin), stringResource(R.string.home_pinned), Modifier.size(16.dp))
            if (actionCount > 0) {
                val description = pluralStringResource(R.plurals.home_needs_action, actionCount, actionCount)
                // Red only when a note failed. Notes to confirm or that wait for a model are not errors.
                val colors = MaterialTheme.colorScheme
                Badge(
                    Modifier.semantics { contentDescription = description },
                    containerColor = if (count.failed > 0) colors.error else colors.tertiary,
                    contentColor = if (count.failed > 0) colors.onError else colors.onTertiary,
                ) { Text("$actionCount") }
            }
        }
    }
}

@Composable
private fun NoChatRow(segment: Segment, notes: Int, actionCount: ActionCount, selected: Boolean, selecting: Boolean, actions: RowActions) {
    var menu by remember { mutableStateOf(false) }
    val noChat = stringResource(R.string.no_chat)
    SegmentedChatRow(
        segment,
        noChat,
        pluralStringResource(R.plurals.home_note_count, notes, notes),
        selected,
        leading = { NoChatIcon() },
        trailing = { RowTrailing(null, actionCount, pinned = false) },
        // "No chat" cannot join a selection: a tap does nothing while chats are selected.
        onClick = { if (!selecting) actions.open(null) },
        onLongClick = { if (!selecting) menu = true },
        modifier = RowPadding.testTag("chat_row_none"),
    )
    if (!menu) return
    ActionSheet(
        title = null,
        actions = listOf(
            SheetAction("none_move_all", stringResource(R.string.home_move_all), R.drawable.ic_drive_file_move) { actions.dialog(HomeDialog.MoveAll) },
            SheetAction("none_delete_all", stringResource(R.string.home_delete_all), R.drawable.ic_delete, destructive = true, onClick = actions.deleteAll),
        ),
        onDismiss = { menu = false },
        header = { SheetHeader(noChat) { NoChatIcon(40.dp) } },
    )
}

@Composable
private fun NoChatIcon(size: Dp = AVATAR_SIZE) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_chat), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val AVATAR_SIZE = 48.dp

private fun LazyListScope.searchItems(state: HomeUiState, onOpen: (NoteItem) -> Unit) {
    if (state.searching) item(key = "searching") { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { SmallLoadingIndicator() } }
    val found = state.found ?: return
    val result = found.result
    if (result == null) {
        item(key = "failed") { EmptyState(R.drawable.ic_error, stringResource(R.string.search_failed)) }
        return
    }
    if (result.notes.isEmpty() && result.similar.isEmpty()) {
        item(key = "no_results") { EmptyState(R.drawable.ic_search, stringResource(R.string.search_no_results)) }
        return
    }
    result.notes.groupBy { it.note.chatId }.forEach { (chatId, notes) ->
        item(key = "h_$chatId") { SectionHeader(chatId?.let { result.chats[it]?.title } ?: stringResource(R.string.no_chat)) }
        items(notes, key = { "r_${it.note.id}" }) { ResultRow(it, result.parsed, null, onOpen) }
    }
    if (result.similar.isNotEmpty()) similarItems(result, onOpen)
}

private fun LazyListScope.similarItems(result: SearchResult, onOpen: (NoteItem) -> Unit) {
    item(key = "h_similar") {
        Column {
            SectionHeader(stringResource(R.string.search_similar))
            Text(
                stringResource(R.string.search_similar_words, result.similarWords.joinToString(", ")),
                Modifier.padding(horizontal = 16.dp).testTag("similar_words"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    items(result.similar, key = { "s_${it.note.id}" }) { item ->
        ResultRow(item, result.parsed, item.note.chatId?.let { result.chats[it]?.title } ?: stringResource(R.string.no_chat), onOpen)
    }
}

@Composable
private fun ResultRow(item: NoteItem, parsed: ParsedQuery, chatTitle: String?, onOpen: (NoteItem) -> Unit) {
    val context = LocalContext.current
    val style = highlightStyle()
    val hidden = item.hiddenBy?.let { stringResource(R.string.notify_hidden, it.name) }
    val text = remember(item.transcript, parsed, hidden) { hidden?.let { it to emptyList() } ?: item.transcript?.let { resultText(it, parsed) } }
    val meta = listOfNotNull(chatTitle, item.note.sender, shortTime(context, item.note.receivedAt), duration(item.note.durationMs)).joinToString(" · ")
    ListItem(
        headlineContent = {
            if (text == null) NoteStatusChip(item.note.status) else Text(highlighted(text.first, text.second, style), maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = { Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.clickable { onOpen(item) }.testTag("result_${item.note.id}"),
    )
}

/** The first field with a hit (translation, text, summary), cut to start near the hit. */
private fun resultText(t: Transcript, parsed: ParsedQuery): Pair<String, List<IntRange>> {
    val hit = listOfNotNull(t.translation, t.text, t.summary)
        .map { it to SearchEngine.highlights(it, parsed) }
        .firstOrNull { it.second.isNotEmpty() } ?: (t.text to emptyList())
    return snippet(hit.first, hit.second)
}

/** Progress of the transcription queue, for example after a batch import. */
@Composable
private fun QueueRow(running: Int, queued: Int) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("queue_status"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SmallLoadingIndicator()
        Text(stringResource(R.string.home_queue, running, queued), style = MaterialTheme.typography.bodyMedium)
    }
}
