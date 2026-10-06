package dev.lalogo.psstext.ui.lists

import android.text.format.DateUtils
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.NoteItem
import dev.lalogo.psstext.ui.settings.DialogTags
import dev.lalogo.psstext.ui.settings.SubScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun TrashScreen(onBack: () -> Unit) {
    val vm: TrashViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    SubScreen(
        title = stringResource(R.string.trash_title),
        onBack = onBack,
        actions = {
            TextButton(
                onClick = { vm.onAction(TrashAction.AskEmpty) },
                enabled = state.items.isNotEmpty(),
                modifier = Modifier.testTag("empty_trash"),
            ) { Text(stringResource(R.string.trash_empty_action)) }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (state.items.isEmpty()) item { Text(stringResource(R.string.trash_empty), Modifier.padding(16.dp)) }
            items(state.items, key = { it.note.id }) { item ->
                TrashRow(item, item.note.chatId?.let(state.chatTitles::get)) { vm.onAction(TrashAction.Restore(item.note.id)) }
            }
        }
    }
    if (state.confirmEmpty) {
        AlertDialog(
            onDismissRequest = { vm.onAction(TrashAction.DismissEmpty) },
            modifier = DialogTags,
            title = { Text(stringResource(R.string.trash_confirm_title)) },
            text = { Text(pluralStringResource(R.plurals.trash_confirm_body, state.items.size, state.items.size)) },
            confirmButton = {
                TextButton(onClick = { vm.onAction(TrashAction.ConfirmEmpty) }, modifier = Modifier.testTag("confirm_empty")) {
                    Text(stringResource(R.string.trash_confirm))
                }
            },
            dismissButton = { TextButton(onClick = { vm.onAction(TrashAction.DismissEmpty) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun TrashRow(item: NoteItem, chatTitle: String?, onRestore: () -> Unit) {
    val id = item.note.id
    val trashed = item.note.trashedAt?.let { DateUtils.getRelativeTimeSpanString(it).toString() }.orEmpty()
    ListItem(
        overlineContent = { Text(listOf(chatTitle ?: stringResource(R.string.no_chat), trashed).filter { it.isNotEmpty() }.joinToString(" · ")) },
        headlineContent = {
            Text(item.transcript?.text?.ifBlank { null } ?: stringResource(R.string.trash_no_text), maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            IconButton(onClick = onRestore, modifier = Modifier.testTag("restore_$id")) {
                Icon(painterResource(R.drawable.ic_restore_from_trash), stringResource(R.string.trash_restore))
            }
        },
        modifier = Modifier.testTag("trash_item_$id"),
    )
}
