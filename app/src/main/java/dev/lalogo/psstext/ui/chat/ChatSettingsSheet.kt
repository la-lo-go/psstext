package dev.lalogo.psstext.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.ui.components.ChatAvatar
import dev.lalogo.psstext.ui.components.SmallLoadingIndicator
import dev.lalogo.psstext.ui.components.languageName
import dev.lalogo.psstext.ui.components.windowTestTags

/** Per-chat settings (docs/PLAN.md 10). The sheet edits the chat row directly; no draft state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSettingsSheet(chat: Chat, state: ChatUiState, vm: ChatViewModel, onMerged: () -> Unit, onDismiss: () -> Unit) {
    val auto = stringResource(R.string.chat_language_auto)
    val defaultModel = stringResource(R.string.chat_model_default)
    var merging by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Chat?>(null) }
    val others = state.chats.filter { it.id != chat.id }
    // Fully expanded: in a half sheet the last rows sit under the navigation bar on small screens.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.windowTestTags().testTag("chat_settings_sheet"),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Text(chat.title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            ListItem(
                headlineContent = { Text(stringResource(R.string.chat_rename)) },
                supportingContent = { Text(chat.title) },
                modifier = Modifier.clickable { renaming = true }.testTag("setting_rename"),
            )
            SwitchRow("setting_auto", R.string.chat_setting_auto, R.string.chat_setting_auto_hint, chat.autoOn) { on -> vm.updateChat { it.copy(autoOn = on) } }
            SwitchRow("setting_mute", R.string.chat_setting_mute, R.string.chat_setting_mute_hint, chat.muted) { on -> vm.updateChat { it.copy(muted = on) } }
            ChoiceRow(
                tag = "setting_language",
                label = R.string.chat_setting_language,
                value = chat.languageLock?.let(::languageName) ?: auto,
                options = listOf(Option("language_option_auto", auto, null)) + state.languages.map { Option("language_option_$it", languageName(it), it) },
            ) { lang -> vm.updateChat { it.copy(languageLock = lang) } }
            ChoiceRow(
                tag = "setting_model",
                label = R.string.chat_setting_model,
                value = chat.modelLock?.let { state.modelNames[it] ?: it } ?: defaultModel,
                options = listOf(Option("model_option_none", defaultModel, null)) + state.models.map { Option("model_option_${it.id}", it.name, it.id) },
            ) { id -> vm.updateChat { it.copy(modelLock = id) } }
            SwitchRow("setting_translate", R.string.chat_setting_translate, R.string.chat_setting_translate_hint, chat.translateOn, vm::setTranslate)
            TranslationStatus(state.translation, vm::prepareTranslation)
            SwitchRow("setting_pin", R.string.chat_setting_pin, null, chat.pinned) { on -> vm.updateChat { it.copy(pinned = on) } }
            SwitchRow("setting_archive", R.string.chat_setting_archive, R.string.chat_setting_archive_hint, chat.archived) { on -> vm.updateChat { it.copy(archived = on) } }
            if (others.isNotEmpty()) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.chat_setting_merge)) },
                    supportingContent = { Text(stringResource(R.string.chat_setting_merge_hint)) },
                    modifier = Modifier.clickable { merging = true }.testTag("setting_merge"),
                )
            }
        }
    }
    if (renaming) {
        RenameDialog(chat.title, onSave = { vm.rename(it); renaming = false }) { renaming = false }
    }
    if (merging) {
        MergePickDialog(others, onPick = { target = it; merging = false }) { merging = false }
    }
    target?.let { to ->
        MergeConfirmDialog(chat.title, to.title, onConfirm = { target = null; vm.mergeInto(to.id, onMerged) }) { target = null }
    }
}

@Composable
private fun MergePickDialog(chats: List<Chat>, onPick: (Chat) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_merge_pick_title)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                chats.forEach { c ->
                    ListItem(
                        headlineContent = { Text(c.title) },
                        leadingContent = { ChatAvatar(c.title, c.avatarPath, isGroup = c.isGroup, size = 32.dp) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onPick(c) }.testTag("merge_chat_${c.id}"),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MergeConfirmDialog(from: String, to: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_merge_confirm_title, to)) },
        text = { Text(stringResource(R.string.chat_merge_confirm_text, from, to)) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm_merge")) { Text(stringResource(R.string.chat_merge)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SwitchRow(tag: String, @StringRes label: Int, @StringRes hint: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val supporting: (@Composable () -> Unit)? = hint?.let { res -> { Text(stringResource(res)) } }
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        supportingContent = supporting,
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange).testTag(tag),
    )
}

@Composable
private fun <T> ChoiceRow(tag: String, @StringRes label: Int, value: String, options: List<Option<T>>, onPick: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(stringResource(label)) },
            supportingContent = { Text(value) },
            modifier = Modifier.clickable { open = true }.testTag(tag),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.windowTestTags()) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.label) },
                    onClick = {
                        open = false
                        onPick(o.value)
                    },
                    modifier = Modifier.testTag(o.tag),
                )
            }
        }
    }
}

@Composable
private fun TranslationStatus(prep: TranslationPrep, onRetry: () -> Unit) {
    val modifier = Modifier.padding(horizontal = 16.dp).testTag("translation_status")
    when (prep) {
        TranslationPrep.IDLE -> Unit
        TranslationPrep.RUNNING -> Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallLoadingIndicator()
            Text(stringResource(R.string.chat_translation_preparing), style = MaterialTheme.typography.bodyMedium)
        }
        TranslationPrep.READY -> Text(stringResource(R.string.chat_translation_ready), modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        TranslationPrep.FAILED -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chat_translation_failed), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry, modifier = Modifier.testTag("translation_retry")) { Text(stringResource(R.string.chat_retry)) }
        }
    }
}
