package dev.lalogo.psstext.ui.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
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
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.ui.settings.SubScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ArchiveScreen(onBack: () -> Unit, onOpenChat: (Long) -> Unit) {
    val vm: ArchiveViewModel = koinViewModel()
    val chats by vm.chats.collectAsStateWithLifecycle()
    SubScreen(title = stringResource(R.string.archive_title), onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (chats.isEmpty()) item { Text(stringResource(R.string.archive_empty), Modifier.padding(16.dp)) }
            items(chats, key = { it.chat.id }) { s -> ArchivedRow(s, onOpen = { onOpenChat(s.chat.id) }, onUnarchive = { vm.unarchive(s.chat) }) }
        }
    }
}

@Composable
private fun ArchivedRow(summary: ChatSummary, onOpen: () -> Unit, onUnarchive: () -> Unit) {
    val id = summary.chat.id
    ListItem(
        headlineContent = { Text(summary.chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(summary.lastText ?: pluralStringResource(R.plurals.archive_notes, summary.noteCount, summary.noteCount), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            IconButton(onClick = onUnarchive, modifier = Modifier.testTag("unarchive_$id")) {
                Icon(painterResource(R.drawable.ic_unarchive), stringResource(R.string.archive_unarchive))
            }
        },
        modifier = Modifier.clickable(onClick = onOpen).testTag("archive_item_$id"),
    )
}
