package dev.lalogo.psstext.ui.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.ui.components.PsstextMenu
import dev.lalogo.psstext.ui.components.SheetAction

/** What the selection bar does with the selected chats. [mute] and [rename] work on one chat. */
internal class SelectionActions(
    val close: () -> Unit,
    val merge: () -> Unit,
    val pin: () -> Unit,
    val archive: () -> Unit,
    val delete: () -> Unit,
    val mute: () -> Unit,
    val rename: () -> Unit,
)

/** Replaces the Home top bar while chats are selected. The title is only the count, so that the actions fit on a phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeSelectionBar(chats: List<Chat>, actions: SelectionActions) {
    val label = stringResource(R.string.chat_selected_count, chats.size)
    val allPinned = chats.all { it.pinned }
    TopAppBar(
        modifier = Modifier.testTag("select_bar"),
        title = { Text("${chats.size}", Modifier.semantics { contentDescription = label }) },
        navigationIcon = { BarAction("select_close", R.string.chat_select_close, R.drawable.ic_close, actions.close) },
        actions = {
            if (chats.size > 1) BarAction("select_merge", R.string.home_merge, R.drawable.ic_drive_file_move, actions.merge)
            BarAction("select_pin", if (allPinned) R.string.home_unpin else R.string.home_pin, R.drawable.ic_push_pin, actions.pin)
            BarAction("select_archive", R.string.home_archive, R.drawable.ic_archive, actions.archive)
            BarAction("select_delete", R.string.home_delete_chat, R.drawable.ic_delete, actions.delete)
            chats.singleOrNull()?.let { SingleChatMenu(it, actions) }
        },
    )
}

@Composable
private fun BarAction(tag: String, @StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Icon(painterResource(icon), stringResource(label)) }
}

/** The actions that need one chat: rename and mute. They were in the long-press menu before the selection mode took the long press. */
@Composable
private fun SingleChatMenu(chat: Chat, actions: SelectionActions) {
    var open by remember { mutableStateOf(false) }
    val items = listOf(
        SheetAction("select_rename", stringResource(R.string.home_rename), R.drawable.ic_edit, onClick = actions.rename),
        SheetAction(
            "select_mute",
            stringResource(if (chat.muted) R.string.home_unmute else R.string.home_mute),
            if (chat.muted) R.drawable.ic_notifications else R.drawable.ic_notifications_off,
            onClick = actions.mute,
        ),
    )
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("select_more")) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.home_menu))
        }
        PsstextMenu(expanded = open, onDismiss = { open = false }, items = items)
    }
}

/** The avatar of a selected row: a check on the primary color. */
@Composable
internal fun SelectedAvatar(size: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_check), null, tint = colors.onPrimary)
    }
}
