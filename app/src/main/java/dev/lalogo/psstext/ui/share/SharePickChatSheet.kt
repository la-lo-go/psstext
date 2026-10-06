package dev.lalogo.psstext.ui.share

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.SmallLoadingIndicator
import dev.lalogo.psstext.ui.components.windowTestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** [picked] is set once all notes exist. Its value is the chosen chat (null: "No chat"). */
data class ShareUiState(val chats: List<Chat> = emptyList(), val busy: Boolean = false, val picked: Picked? = null)

/** [skipped]: shared files that were already notes. */
data class Picked(val chatId: Long?, val skipped: Int = 0)

class ShareViewModel(private val repo: NoteRepository) : ViewModel() {
    private val progress = MutableStateFlow(ShareUiState())

    val state: StateFlow<ShareUiState> = combine(repo.chats.observeAll(), progress) { chats, p -> p.copy(chats = chats.filter { !it.archived }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShareUiState())

    /** A non-blank [newName] wins over [chatId]. The job runs in the ViewModel scope, so a closed sheet does not cancel it. */
    fun pick(uris: List<Uri>, chatId: Long?, newName: String?) {
        if (progress.value.busy) return
        progress.update { it.copy(busy = true) }
        viewModelScope.launch {
            val target = newName?.takeIf { it.isNotBlank() }?.let { repo.createChat(it) } ?: chatId
            val result = repo.addSharedAll(uris, target)
            progress.update { it.copy(busy = false, picked = Picked(target, result.skipped)) }
        }
    }

    fun consumed() = progress.update { it.copy(picked = null) }
}

val shareModule = module {
    viewModelOf(::ShareViewModel)
}

/** Share-in (docs/PLAN.md 6.7): the user picks a known chat, a new chat name, or "No chat". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePickChatSheet(uris: List<Uri>, onDone: (chatId: Long?) -> Unit, onDismiss: () -> Unit) {
    val vm: ShareViewModel = koinViewModel(key = "share-${uris.hashCode()}")
    val state by vm.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.picked) {
        state.picked?.let {
            vm.consumed()
            onDone(it.chatId)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.windowTestTags().testTag("share_sheet")) {
        Text(if (uris.size > 1) stringResource(R.string.share_title_many, uris.size) else stringResource(R.string.share_title), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.weight(1f).testTag("share_new_name"),
                label = { Text(stringResource(R.string.share_new_chat)) },
                singleLine = true,
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) vm.pick(uris, null, name) }),
            )
            PsstextTonalButton(onClick = { vm.pick(uris, null, name) }, enabled = name.isNotBlank() && !state.busy, modifier = Modifier.testTag("share_create")) {
                Text(stringResource(R.string.share_create))
            }
        }
        if (state.busy) Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { SmallLoadingIndicator() }
        LazyColumn(Modifier.navigationBarsPadding()) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.no_chat)) },
                    supportingContent = { Text(stringResource(R.string.share_no_chat_hint)) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_chat), null) },
                    modifier = Modifier.clickable(enabled = !state.busy) { vm.pick(uris, null, null) }.testTag("share_no_chat"),
                )
                HorizontalDivider()
            }
            items(state.chats, key = { it.id }) { chat ->
                ListItem(
                    headlineContent = { Text(chat.title) },
                    leadingContent = { ChatAvatar(chat.title, chat.avatarPath, isGroup = chat.isGroup) },
                    modifier = Modifier.clickable(enabled = !state.busy) { vm.pick(uris, chat.id, null) }.testTag("share_chat_${chat.title}"),
                )
            }
        }
    }
}
