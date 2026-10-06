package dev.lalogo.psstext.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Chat
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.ui.components.SectionHeader
import dev.lalogo.psstext.ui.components.languageName
import dev.lalogo.psstext.ui.components.windowTestTags

/** One choice of a radio list. [value] null is the "Automatic" or "Default" choice. */
data class Option<out T>(val tag: String, val label: String, val value: T?)

@Composable
fun <T> RadioList(options: List<Option<T>>, selected: T?, onSelect: (T?) -> Unit) {
    options.forEach { o ->
        Row(
            Modifier.fillMaxWidth()
                .selectable(selected = o.value == selected, role = Role.RadioButton, onClick = { onSelect(o.value) })
                .padding(vertical = 4.dp)
                .testTag(o.tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = o.value == selected, onClick = null)
            Text(o.label, Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
fun EditDialog(text: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_edit_title)) },
        text = { OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().testTag("edit_field")) },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = value.isNotBlank() && value != text, modifier = Modifier.testTag("edit_save")) {
                Text(stringResource(R.string.chat_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun RenameDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_rename)) },
        text = {
            OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().testTag("rename_field"), singleLine = true, label = { Text(stringResource(R.string.chat_rename_label)) })
        },
        confirmButton = {
            TextButton(onClick = { onSave(value.trim()) }, enabled = value.isNotBlank() && value.trim() != title, modifier = Modifier.testTag("rename_save")) {
                Text(stringResource(R.string.chat_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** [mine] holds the tags that the note has. For several notes, the tags that all of them have. */
@Composable
fun TagsDialog(mine: Set<Long>, tags: List<Tag>, onAdd: (String) -> Unit, onRemove: (Long) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_tags_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                tags.forEach { tag ->
                    val on = tag.id in mine
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(on, role = Role.Checkbox) { if (it) onAdd(tag.name) else onRemove(tag.id) }
                            .testTag("tag_${tag.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Text(tag.name, Modifier.padding(start = 12.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        name,
                        { name = it },
                        Modifier.weight(1f).testTag("tag_new"),
                        label = { Text(stringResource(R.string.chat_tag_new)) },
                        singleLine = true,
                    )
                    TextButton(
                        onClick = {
                            onAdd(name)
                            name = ""
                        },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.testTag("tag_add"),
                    ) { Text(stringResource(R.string.chat_tag_add)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("tags_done")) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
fun RetranscribeDialog(models: List<CatalogModel>, languages: List<String>, onConfirm: (String?, String?) -> Unit, onDismiss: () -> Unit) {
    var model by rememberSaveable { mutableStateOf<String?>(null) }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = models.firstOrNull { it.id == model }
    // A chosen model offers only its own languages. "Automatic" lets the resolution of docs/PLAN.md 6.4 and 6.5 decide.
    val shown = chosen?.languages ?: languages
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_retranscribe_title)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                SectionHeader(stringResource(R.string.chat_model))
                RadioList(
                    listOf(Option("retranscribe_model_default", stringResource(R.string.chat_model_default), null)) +
                        models.map { Option("retranscribe_model_${it.id}", it.name, it.id) },
                    model,
                ) {
                    model = it
                    val lang = language
                    if (lang != null && models.firstOrNull { m -> m.id == it }?.supports(lang) == false) language = null
                }
                SectionHeader(stringResource(R.string.chat_language))
                RadioList(
                    listOf(Option("retranscribe_language_auto", stringResource(R.string.chat_language_auto), null)) +
                        shown.map { Option("retranscribe_language_$it", languageName(it), it) },
                    language,
                ) { language = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(model, language) }, modifier = Modifier.testTag("retranscribe_confirm")) { Text(stringResource(R.string.chat_retranscribe)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun MoveDialog(chats: List<Chat>, current: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        title = { Text(stringResource(R.string.chat_move_title)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                val options = listOf(Option("move_no_chat", stringResource(R.string.no_chat), null)) +
                    chats.map { Option("move_chat_${it.id}", it.title, it.id) }
                RadioList(options, current, onPick)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.primary) } },
    )
}
