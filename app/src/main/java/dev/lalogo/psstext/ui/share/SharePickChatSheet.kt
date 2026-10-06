package dev.lalogo.psstext.ui.share

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.ui.components.ChatPicker
import dev.lalogo.psstext.ui.components.NoChatTarget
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

/** Share-in (docs/PLAN.md 6.7): the user picks a known chat, a new chat name, or "No chat". Tags keep the chat title for E2E. */
@Composable
fun SharePickChatSheet(uris: List<Uri>, onDone: (chatId: Long?) -> Unit, onDismiss: () -> Unit) {
    val vm: ShareViewModel = koinViewModel(key = "share-${uris.hashCode()}")
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.picked) {
        state.picked?.let {
            vm.consumed()
            onDone(it.chatId)
        }
    }
    ChatPicker(
        title = if (uris.size > 1) stringResource(R.string.share_title_many, uris.size) else stringResource(R.string.share_title),
        chats = state.chats,
        tagPrefix = "share",
        onPick = { vm.pick(uris, it.id, null) },
        onDismiss = onDismiss,
        noChat = NoChatTarget(stringResource(R.string.share_no_chat_hint)) { vm.pick(uris, null, null) },
        onCreate = { vm.pick(uris, null, it) },
        busy = state.busy,
        chatTag = { it.title },
    )
}
