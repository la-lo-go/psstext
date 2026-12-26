package dev.lalogo.psstext.ui.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.TagCount
import dev.lalogo.psstext.ui.components.ConfirmDialog
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextTextButton
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.SegmentGap
import dev.lalogo.psstext.ui.components.SegmentedRow
import dev.lalogo.psstext.ui.components.segmentedItems
import dev.lalogo.psstext.ui.settings.SubScreen
import org.koin.compose.viewmodel.koinViewModel
import java.io.Serializable

/** A null [id] creates a tag. */
private data class TagEdit(val id: Long?, val name: String) : Serializable

@Composable
fun TagsScreen(onBack: () -> Unit, onSearchTag: (String) -> Unit) {
    val vm: TagsViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<TagEdit?>(null) }
    var deleting by remember { mutableStateOf<TagCount?>(null) }
    var configuring by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val takenText = stringResource(R.string.tags_name_taken)
    LaunchedEffect(state.nameTaken) {
        if (!state.nameTaken) return@LaunchedEffect
        snackbar.showSnackbar(takenText)
        vm.onAction(TagsAction.ErrorShown)
    }
    SubScreen(
        title = stringResource(R.string.tags_title),
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { editing = TagEdit(null, "") }, modifier = Modifier.testTag("add_tag")) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.tags_create))
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
            if (state.tags.isEmpty()) item { EmptyState(R.drawable.ic_label, stringResource(R.string.tags_empty)) }
            segmentedItems(state.tags, key = { it.id }) { seg, tag ->
                TagRow(
                    seg,
                    tag,
                    onOpen = { onSearchTag(searchValue(tag.name)) },
                    onRename = { editing = TagEdit(tag.id, tag.name) },
                    onConfigure = { configuring = tag.id },
                    onDelete = { deleting = tag },
                )
            }
        }
    }
    editing?.let { edit ->
        NameDialog(edit, onDismiss = { editing = null }) { name ->
            vm.onAction(edit.id?.let { TagsAction.Rename(it, name) } ?: TagsAction.Create(name))
            editing = null
        }
    }
    configuring?.let { id -> CategorySheet(id) { configuring = null } }
    deleting?.let { tag ->
        ConfirmDialog(
            title = stringResource(R.string.tags_delete_title, tag.name),
            text = stringResource(R.string.tags_delete_body),
            confirmLabel = stringResource(R.string.tags_delete),
            confirmTag = "confirm_delete_tag",
            onConfirm = { vm.onAction(TagsAction.Delete(tag.id)); deleting = null },
            onDismiss = { deleting = null },
            icon = R.drawable.ic_delete,
            destructive = true,
        )
    }
}

/** The search parser reads a quoted value as one term (tag:"two words"). */
private fun searchValue(name: String): String = if (name.any { it.isWhitespace() }) "\"$name\"" else name

@Composable
private fun TagRow(segment: Segment, tag: TagCount, onOpen: () -> Unit, onRename: () -> Unit, onConfigure: () -> Unit, onDelete: () -> Unit) {
    val flags = listOfNotNull(
        stringResource(R.string.tags_auto).takeIf { tag.auto },
        stringResource(R.string.tags_alert).takeIf { tag.auto && tag.alert },
        stringResource(R.string.tags_hide).takeIf { tag.auto && tag.hide },
    )
    SegmentedRow(
        segment,
        tag.name,
        (listOf(pluralStringResource(R.plurals.tags_notes, tag.notes, tag.notes)) + flags).joinToString(" · "),
        "tag_${tag.id}",
        if (tag.auto) R.drawable.ic_auto_awesome else R.drawable.ic_label,
        trailing = {
            Row {
                IconButton(onClick = onConfigure, modifier = Modifier.testTag("configure_tag_${tag.id}")) {
                    Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.category_settings))
                }
                IconButton(onClick = onRename, modifier = Modifier.testTag("rename_tag_${tag.id}")) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.tags_rename))
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_tag_${tag.id}")) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.tags_delete))
                }
            }
        },
        onClick = onOpen,
    )
}

@Composable
private fun NameDialog(edit: TagEdit, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(edit.name) }
    PsstextDialog(
        onDismiss = onDismiss,
        title = stringResource(if (edit.id == null) R.string.tags_create else R.string.tags_rename),
        confirmButton = {
            PsstextTextButton(onClick = { onSave(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("confirm_tag")) {
                Text(stringResource(R.string.tags_save))
            }
        },
        dismissButton = { PsstextTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.tags_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("tag_name_field"),
        )
    }
}
