package dev.lalogo.psstext.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.search.Normalizer

/** Optional "No chat" target. [marked]: the item already is in "No chat". */
class NoChatTarget(val hint: String?, val marked: Boolean = false, val onPick: () -> Unit)

/**
 * The one chat picker of the app: share-in, move one or more notes, move all notes of "No chat", merge a chat.
 * The field filters the list. With [onCreate], a name with no exact match also offers a new chat of that name.
 * Tags: [tagPrefix] + "_new_name", "_create", "_no_chat", "_chat_" + [chatTag].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPicker(
    title: String,
    chats: List<Chat>,
    tagPrefix: String,
    onPick: (Chat) -> Unit,
    onDismiss: () -> Unit,
    marked: Long? = null,
    noChat: NoChatTarget? = null,
    onCreate: ((String) -> Unit)? = null,
    busy: Boolean = false,
    chatTag: (Chat) -> String = { it.id.toString() },
) {
    var name by rememberSaveable { mutableStateOf("") }
    val key = Normalizer.normalize(name.trim())
    val shown = if (key.isEmpty()) chats else chats.filter { key in Normalizer.normalize(it.title) }
    val canCreate = onCreate != null && key.isNotEmpty() && chats.none { Normalizer.normalize(it.title) == key }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.windowTestTags().testTag("${tagPrefix}_sheet"),
    ) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            PickerField(name, { name = it }, onCreate != null, "${tagPrefix}_new_name", enabled = !busy) { if (canCreate) onCreate?.invoke(name.trim()) }
            if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SmallLoadingIndicator() }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val top = listOfNotNull(
                    onCreate?.takeIf { canCreate }?.let { create -> createRow(name.trim(), "${tagPrefix}_create", !busy) { create(name.trim()) } },
                    noChat?.takeIf { key.isEmpty() }?.let { noChatRow(it, "${tagPrefix}_no_chat", !busy) },
                )
                if (top.isNotEmpty()) SegmentedGroup(null, top)
                if (shown.isEmpty() && !canCreate) {
                    Text(stringResource(R.string.picker_none), Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (shown.isNotEmpty()) {
                    SegmentedGroup(null, shown.map { chat -> { seg: Segment -> ChatRow(seg, chat, chat.id == marked, "${tagPrefix}_chat_${chatTag(chat)}", !busy) { onPick(chat) } } })
                }
            }
        }
    }
}

@Composable
private fun PickerField(value: String, onChange: (String) -> Unit, creates: Boolean, tag: String, enabled: Boolean, onDone: () -> Unit) {
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        enabled = enabled,
        singleLine = true,
        placeholder = { Text(stringResource(if (creates) R.string.picker_search_or_create else R.string.picker_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

private fun createRow(name: String, tag: String, enabled: Boolean, onClick: () -> Unit): @Composable (Segment) -> Unit = { seg ->
    SegmentedRow(seg, stringResource(R.string.picker_create, name), null, tag, enabled = enabled, leading = { IconDisc(R.drawable.ic_add, primary = true) }, onClick = onClick)
}

private fun noChatRow(target: NoChatTarget, tag: String, enabled: Boolean): @Composable (Segment) -> Unit = { seg ->
    SegmentedRow(
        seg, stringResource(R.string.no_chat), target.hint, tag, enabled = enabled,
        leading = { IconDisc(R.drawable.ic_chat, primary = false) },
        trailing = if (target.marked) ({ Icon(painterResource(R.drawable.ic_check), stringResource(R.string.picker_current)) }) else null,
        onClick = target.onPick,
    )
}

@Composable
private fun ChatRow(segment: Segment, chat: Chat, marked: Boolean, tag: String, enabled: Boolean, onClick: () -> Unit) {
    SegmentedRow(
        segment, chat.title, null, tag, enabled = enabled,
        leading = { ChatAvatar(chat.title, chat.avatarPath, isGroup = chat.isGroup) },
        trailing = if (marked) ({ Icon(painterResource(R.drawable.ic_check), stringResource(R.string.picker_current), tint = MaterialTheme.colorScheme.primary) }) else null,
        onClick = onClick,
    )
}

/** Same 40 dp circle as a chat avatar, so all rows of the picker line up. */
@Composable
private fun IconDisc(icon: Int, primary: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(if (primary) colors.primaryContainer else colors.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = if (primary) colors.onPrimaryContainer else colors.onSecondaryContainer) }
}

/** Merging moves every note of [source] into [target] and removes [source]: the user confirms once more. */
@Composable
fun MergeConfirmDialog(source: String, target: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.home_merge_confirm_title, target),
        text = stringResource(R.string.home_merge_confirm_text, source, target),
        confirmLabel = stringResource(R.string.home_merge),
        confirmTag = "confirm_merge",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = R.drawable.ic_drive_file_move,
    )
}
