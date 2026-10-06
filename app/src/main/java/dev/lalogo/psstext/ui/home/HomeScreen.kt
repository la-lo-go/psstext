package dev.lalogo.psstext.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.data.db.Transcript
import dev.lalogo.psstext.search.ParsedQuery
import dev.lalogo.psstext.search.QueryToken
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.SearchResult
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.NoteStatusChip
import dev.lalogo.psstext.ui.components.PsstextSearchBar
import dev.lalogo.psstext.ui.components.PsstextSnackbarHost
import dev.lalogo.psstext.ui.components.SectionHeader
import dev.lalogo.psstext.ui.components.SmallLoadingIndicator
import dev.lalogo.psstext.ui.components.duration
import dev.lalogo.psstext.ui.components.highlightStyle
import dev.lalogo.psstext.ui.components.highlighted
import dev.lalogo.psstext.ui.components.shortTime
import dev.lalogo.psstext.ui.components.snippet
import dev.lalogo.psstext.ui.components.windowTestTags
import dev.lalogo.psstext.ui.nav.AppDestination
import dev.lalogo.psstext.ui.share.SharePickChatSheet
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private data class MenuEntry(val tag: String, @StringRes val label: Int, @DrawableRes val icon: Int, val destination: AppDestination)

private val menuEntries = listOf(
    MenuEntry("menu_models", R.string.home_menu_models, R.drawable.ic_memory, AppDestination.Models),
    MenuEntry("menu_tags", R.string.home_menu_tags, R.drawable.ic_label, AppDestination.Tags),
    MenuEntry("menu_archive", R.string.home_menu_archive, R.drawable.ic_archive, AppDestination.Archive),
    MenuEntry("menu_trash", R.string.home_menu_trash, R.drawable.ic_delete, AppDestination.Trash),
    MenuEntry("menu_stats", R.string.home_menu_stats, R.drawable.ic_bar_chart, AppDestination.Stats),
    MenuEntry("menu_settings", R.string.home_menu_settings, R.drawable.ic_settings, AppDestination.Settings),
)

/** A dialog that a row menu opens. */
private sealed interface HomeDialog {
    data class Rename(val chat: Chat) : HomeDialog
    data class MergePick(val chat: Chat) : HomeDialog
    data class MergeConfirm(val source: Chat, val target: Chat) : HomeDialog
    data object MoveAll : HomeDialog
}

/**
 * Chat actions of one row. Pin and archive exist as swipe, long-press menu and accessibility custom actions.
 * Rename exists as menu item and custom action. [deleteAll] trashes the notes of "No chat".
 */
private class RowActions(
    val open: (Long?) -> Unit,
    val pin: (Chat, Boolean) -> Unit,
    val archive: (Chat) -> Unit,
    val mute: (Chat, Boolean) -> Unit,
    val delete: (Chat) -> Unit,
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
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), vm::filesPicked)
    val archived = stringResource(R.string.home_archived)
    val undo = stringResource(R.string.home_undo)
    val chatDeleted = stringResource(R.string.home_chat_deleted)
    val resources = LocalResources.current
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    // The trash job runs in the ViewModel scope. Only the snackbar ends when Home leaves the screen.
    fun undoable(job: Deferred<List<Long>>, message: (Int) -> String, restore: (List<Long>) -> Unit) = scope.launch {
        val ids = job.await()
        if (snackbar.showSnackbar(message(ids.size), undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) restore(ids)
    }
    val actions = RowActions(
        open = onOpenChat,
        pin = vm::setPinned,
        archive = { chat ->
            vm.setArchived(chat, true)
            scope.launch {
                if (snackbar.showSnackbar(archived, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.setArchived(chat, false)
            }
        },
        mute = vm::setMuted,
        delete = { chat -> undoable(vm.deleteChat(chat), { chatDeleted }) { vm.restoreChat(chat.id, it) } },
        deleteAll = { undoable(vm.deleteUnassigned(), { resources.getQuantityString(R.plurals.home_notes_deleted, it, it) }, vm::restoreNotes) },
        dialog = { dialog = it },
    )
    val selected = selectedChatId.takeIf { hasSelection }
    val transcribeLabel = stringResource(R.string.home_transcribe_file)
    Scaffold(
        topBar = { HomeTopBar(query, state.tokens, vm, onNavigate) },
        snackbarHost = { PsstextSnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.home_transcribe_file)) },
                icon = { Icon(painterResource(R.drawable.ic_file_open), null) },
                onClick = { filePicker.launch(arrayOf("audio/*", "application/ogg")) },
                // The FAB node needs its own label: the merged text is not exposed on every API level (E2E-A11Y).
                modifier = Modifier.testTag("transcribe_file").semantics { contentDescription = transcribeLabel },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + FAB_SPACE),
        ) {
            if (state.running + state.queued > 0) item(key = "queue") { QueueRow(state.running, state.queued) }
            if (state.needsGrant) item(key = "grant") { GrantBanner { folderPicker.launch(Sources.WHATSAPP.initialUri) } }
            if (query.isBlank()) chatItems(state, selected, hasSelection, actions) else searchItems(state) { onNavigate(AppDestination.Chat(it.note.chatId, it.note.id)) }
        }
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

/** [onChange] null closes the dialog. */
@Composable
private fun HomeDialogs(dialog: HomeDialog, chats: List<Chat>, vm: HomeViewModel, onChange: (HomeDialog?) -> Unit) {
    val close = { onChange(null) }
    when (dialog) {
        is HomeDialog.Rename -> RenameDialog(dialog.chat.title, { vm.rename(dialog.chat, it); close() }, close)
        is HomeDialog.MergePick -> PickChatDialog(
            stringResource(R.string.home_merge_title),
            chats.filter { it.id != dialog.chat.id },
            "merge_chat_",
            onPick = { onChange(HomeDialog.MergeConfirm(dialog.chat, it)) },
            onDismiss = close,
        )
        is HomeDialog.MergeConfirm -> MergeConfirmDialog(dialog.source, dialog.target, { vm.merge(dialog.source, dialog.target); close() }, close)
        HomeDialog.MoveAll -> PickChatDialog(
            stringResource(R.string.home_move_all_title),
            chats,
            "move_all_chat_",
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
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.home_rename_title)) },
        text = {
            OutlinedTextField(
                value,
                { value = it },
                Modifier.fillMaxWidth().testTag("rename_field"),
                label = { Text(stringResource(R.string.home_rename_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onSave(value) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = valid, modifier = Modifier.testTag("rename_save")) { Text(stringResource(R.string.home_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * A list of chats. Each row has the tag [tagPrefix] + chat ID.
 * With [onCreate], a text field also gives a chat by name: the repository finds it or makes it.
 */
@Composable
private fun PickChatDialog(
    title: String,
    chats: List<Chat>,
    tagPrefix: String,
    onPick: (Chat) -> Unit,
    onDismiss: () -> Unit,
    onCreate: ((String) -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (onCreate != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            name,
                            { name = it },
                            Modifier.weight(1f).testTag("move_all_new_name"),
                            label = { Text(stringResource(R.string.home_new_chat)) },
                            singleLine = true,
                        )
                        TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("move_all_create")) {
                            Text(stringResource(R.string.home_create))
                        }
                    }
                }
                chats.forEach { chat ->
                    ListItem(
                        headlineContent = { Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { ChatAvatar(chat.title, chat.avatarPath, isGroup = chat.isGroup) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onPick(chat) }.testTag("$tagPrefix${chat.id}"),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MergeConfirmDialog(source: Chat, target: Chat, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.home_merge_confirm_title, target.title)) },
        text = { Text(stringResource(R.string.home_merge_confirm_text, source.title, target.title)) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm_merge")) { Text(stringResource(R.string.home_merge)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private val FAB_SPACE = 88.dp

@Composable
private fun HomeTopBar(query: String, tokens: List<QueryToken>, vm: HomeViewModel, onNavigate: (AppDestination) -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PsstextSearchBar(query, vm::setQuery, stringResource(R.string.search_hint), Modifier.weight(1f))
            OverflowMenu(onNavigate)
        }
        FilterChips(query, tokens, vm::removeToken, vm::addFilter)
    }
}

@Composable
private fun OverflowMenu(onNavigate: (AppDestination) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("menu")) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.home_menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.windowTestTags()) {
            menuEntries.forEach { e ->
                DropdownMenuItem(
                    text = { Text(stringResource(e.label)) },
                    leadingIcon = { Icon(painterResource(e.icon), null) },
                    onClick = {
                        open = false
                        onNavigate(e.destination)
                    },
                    modifier = Modifier.testTag(e.tag),
                )
            }
        }
    }
}

/** Chips and typed operators are the same data (docs/PLAN.md 8.2): a chip edits the query text, the text makes the chips. */
@Composable
private fun FilterChips(query: String, tokens: List<QueryToken>, onRemove: (QueryToken) -> Unit, onAdd: (String) -> Unit) {
    val present = remember(query) { query.split(' ').toSet() }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tokens.forEach { TokenChip(it, onRemove) }
        FILTER_SUGGESTIONS.filter { it !in present }.forEach { op ->
            AssistChip(
                onClick = { onAdd(op) },
                label = { Text(op) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.search_add_filter), Modifier.size(18.dp)) },
                modifier = Modifier.testTag("add_filter_$op"),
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
            Button(onClick = onGrant, modifier = Modifier.testTag("grant_folder")) { Text(stringResource(R.string.home_grant_button)) }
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
        items(state.pinned, key = { it.chat.id }) { ChatRow(it, selected == it.chat.id, actions) }
        item(key = "h_chats") { SectionHeader(stringResource(R.string.home_chats)) }
    }
    items(state.others, key = { it.chat.id }) { ChatRow(it, selected == it.chat.id, actions) }
    if (state.unassigned > 0) item(key = "none") { NoChatRow(state.unassignedActions, hasSelection && selected == null, actions) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(s: ChatSummary, selected: Boolean, actions: RowActions) {
    val chat by rememberUpdatedState(s.chat)
    val swipe = rememberSwipeToDismissBoxState()
    var menu by remember { mutableStateOf(false) }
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
    SwipeToDismissBox(state = swipe, backgroundContent = { SwipeBackground(swipe.dismissDirection, pinLabel, archiveLabel) }) {
        Box {
            ListItem(
                headlineContent = { Text(s.chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(s.lastText ?: stringResource(R.string.home_no_text), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { ChatAvatar(s.chat.title, s.chat.avatarPath, isGroup = s.chat.isGroup) },
                trailingContent = { RowTrailing(s.lastAt?.let { shortTime(context, it) }, s.actionCount, s.chat.pinned) },
                colors = rowColors(selected),
                modifier = Modifier
                    .combinedClickable(onClick = { actions.open(s.chat.id) }, onLongClick = { menu = true })
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(renameLabel) { actions.dialog(HomeDialog.Rename(chat)); true },
                            CustomAccessibilityAction(pinLabel) { actions.pin(chat, !chat.pinned); true },
                            CustomAccessibilityAction(archiveLabel) { actions.archive(chat); true },
                        )
                    }
                    .testTag("chat_row_${s.chat.id}"),
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.windowTestTags()) {
                val pick: (() -> Unit) -> Unit = { action -> menu = false; action() }
                MenuAction("row_menu_rename", renameLabel, R.drawable.ic_edit) { pick { actions.dialog(HomeDialog.Rename(chat)) } }
                MenuAction("row_pin", pinLabel, R.drawable.ic_push_pin) { pick { actions.pin(chat, !chat.pinned) } }
                MenuAction("row_archive", archiveLabel, R.drawable.ic_archive) { pick { actions.archive(chat) } }
                MenuAction(
                    "row_mute",
                    stringResource(if (s.chat.muted) R.string.home_unmute else R.string.home_mute),
                    if (s.chat.muted) R.drawable.ic_notifications else R.drawable.ic_notifications_off,
                ) { pick { actions.mute(chat, !chat.muted) } }
                MenuAction("row_merge", stringResource(R.string.home_merge_with), R.drawable.ic_drive_file_move) { pick { actions.dialog(HomeDialog.MergePick(chat)) } }
                MenuAction("row_delete", stringResource(R.string.home_delete_chat), R.drawable.ic_delete) { pick { actions.delete(chat) } }
            }
        }
    }
}

@Composable
private fun MenuAction(tag: String, label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(painterResource(icon), null) }, onClick = onClick, modifier = Modifier.testTag(tag))
}

@Composable
private fun rowColors(selected: Boolean) =
    if (selected) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors()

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
private fun RowTrailing(time: String?, actionCount: Int, pinned: Boolean) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        time?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pinned) Icon(painterResource(R.drawable.ic_push_pin), stringResource(R.string.home_pinned), Modifier.size(16.dp))
            if (actionCount > 0) {
                val description = pluralStringResource(R.plurals.home_needs_action, actionCount, actionCount)
                Badge(Modifier.semantics { contentDescription = description }) { Text("$actionCount") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoChatRow(actionCount: Int, selected: Boolean, actions: RowActions) {
    var menu by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(stringResource(R.string.no_chat)) },
            supportingContent = { Text(stringResource(R.string.home_no_chat_hint)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_chat), null, Modifier.size(40.dp).padding(8.dp)) },
            trailingContent = { RowTrailing(null, actionCount, pinned = false) },
            colors = rowColors(selected),
            modifier = Modifier.combinedClickable(onClick = { actions.open(null) }, onLongClick = { menu = true }).testTag("chat_row_none"),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.windowTestTags()) {
            val pick: (() -> Unit) -> Unit = { action -> menu = false; action() }
            MenuAction("none_move_all", stringResource(R.string.home_move_all), R.drawable.ic_drive_file_move) { pick { actions.dialog(HomeDialog.MoveAll) } }
            MenuAction("none_delete_all", stringResource(R.string.home_delete_all), R.drawable.ic_delete) { pick(actions.deleteAll) }
        }
    }
}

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
    val text = remember(item.transcript, parsed) { item.transcript?.let { resultText(it, parsed) } }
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
