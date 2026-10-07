package dev.lalogo.psstext.ui.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.ChatSummary
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.SegmentGap
import dev.lalogo.psstext.ui.components.SegmentedRow
import dev.lalogo.psstext.ui.components.segmentedItems
import dev.lalogo.psstext.ui.settings.SubScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ArchiveScreen(onBack: () -> Unit, onOpenChat: (Long) -> Unit) {
    val vm: ArchiveViewModel = koinViewModel()
    val chats by vm.chats.collectAsStateWithLifecycle()
    SubScreen(title = stringResource(R.string.archive_title), onBack = onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
            if (chats.isEmpty()) item { EmptyState(R.drawable.ic_archive, stringResource(R.string.archive_empty)) }
            segmentedItems(chats, key = { it.chat.id }) { seg, s -> ArchivedRow(seg, s, onOpen = { onOpenChat(s.chat.id) }, onUnarchive = { vm.unarchive(s.chat) }) }
        }
    }
}

@Composable
private fun ArchivedRow(segment: Segment, summary: ChatSummary, onOpen: () -> Unit, onUnarchive: () -> Unit) {
    val chat = summary.chat
    val id = chat.id
    SegmentedRow(
        segment,
        chat.title,
        summary.lastHiddenBy?.let { stringResource(R.string.notify_hidden, it) } ?: summary.lastText ?: pluralStringResource(R.plurals.archive_notes, summary.noteCount, summary.noteCount),
        "archive_item_$id",
        leading = { ChatAvatar(chat.title, chat.avatarPath, isGroup = chat.isGroup) },
        trailing = {
            IconButton(onClick = onUnarchive, modifier = Modifier.testTag("unarchive_$id")) {
                Icon(painterResource(R.drawable.ic_unarchive), stringResource(R.string.archive_unarchive))
            }
        },
        onClick = onOpen,
    )
}
