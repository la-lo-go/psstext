package dev.lalogo.psstext.ui.lists

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.Sensitivity
import dev.lalogo.psstext.data.db.Tag
import dev.lalogo.psstext.data.db.TagExample
import dev.lalogo.psstext.ui.components.ChoiceOption
import dev.lalogo.psstext.ui.components.ConnectedChoice
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.SegmentedGroup
import dev.lalogo.psstext.ui.components.SegmentedSwitchRow
import dev.lalogo.psstext.ui.components.windowTestTags
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Settings of one category (docs/CLASSIFY-FAILURES.md). Each change is saved at once; closing the sheet classifies the notes again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategorySheet(tagId: Long, onDismiss: () -> Unit) {
    val vm: CategoryViewModel = koinViewModel(key = "category_$tagId") { parametersOf(tagId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val close = { vm.close(context); onDismiss() }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.windowTestTags().testTag("category_sheet"),
    ) {
        val tag = state.tag ?: return@ModalBottomSheet
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(tag.name, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            if (!state.packInstalled) PackBanner(state, vm::download)
            SegmentedGroup(null, listOf { seg -> SegmentedSwitchRow(seg, stringResource(R.string.category_auto), stringResource(R.string.category_auto_hint), "category_auto", tag.auto, R.drawable.ic_auto_awesome) { on -> vm.update { it.copy(auto = on) } } })
            if (tag.auto) CategoryFields(tag, state, vm)
        }
    }
}

@Composable
private fun CategoryFields(tag: Tag, state: CategoryUiState, vm: CategoryViewModel) {
    var description by rememberSaveable(tag.id) { mutableStateOf(tag.description) }
    // Saved when the user stops typing: the editor writes the row directly.
    LaunchedEffect(description) {
        delay(SAVE_DELAY_MS)
        if (description != tag.description) vm.update { it.copy(description = description) }
    }
    OutlinedTextField(
        description,
        { description = it },
        Modifier.fillMaxWidth().testTag("category_description"),
        label = { Text(stringResource(R.string.category_description)) },
        supportingText = { Text(stringResource(R.string.category_description_hint)) },
        minLines = 2,
    )
    Examples(state.examples, vm)
    Text(stringResource(R.string.category_sensitivity), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
    ConnectedChoice(
        listOf(
            ChoiceOption(Sensitivity.LOW, stringResource(R.string.category_sensitivity_low), null, "sensitivity_LOW"),
            ChoiceOption(Sensitivity.MEDIUM, stringResource(R.string.category_sensitivity_medium), null, "sensitivity_MEDIUM"),
            ChoiceOption(Sensitivity.HIGH, stringResource(R.string.category_sensitivity_high), null, "sensitivity_HIGH"),
        ),
        tag.sensitivity,
        { s -> vm.update { it.copy(sensitivity = s) } },
    )
    SegmentedGroup(
        stringResource(R.string.category_actions),
        listOf(
            { seg -> SegmentedSwitchRow(seg, stringResource(R.string.category_alert), stringResource(R.string.category_alert_hint), "category_alert", tag.alert, R.drawable.ic_notifications) { on -> vm.update { it.copy(alert = on) } } },
            { seg -> SegmentedSwitchRow(seg, stringResource(R.string.category_hide), stringResource(R.string.category_hide_hint), "category_hide", tag.hide, R.drawable.ic_visibility) { on -> vm.update { it.copy(hide = on) } } },
        ),
    )
    TestField(state.test, state.packInstalled) { vm.test(it, description) }
}

/** Positive examples first. Corrections (negative examples) come from notes where the user removed the category (K25). */
@Composable
private fun Examples(examples: List<TagExample>, vm: CategoryViewModel) {
    var draft by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.category_examples), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
    examples.sortedByDescending { it.positive }.forEach { e ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(if (e.positive) R.drawable.ic_check else R.drawable.ic_close), null, Modifier.padding(horizontal = 8.dp).size(18.dp))
            Text(e.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            IconButton(onClick = { vm.deleteExample(e.id) }, modifier = Modifier.testTag("example_delete_${e.id}")) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.category_example_delete))
            }
        }
    }
    OutlinedTextField(
        draft,
        { draft = it },
        Modifier.fillMaxWidth().testTag("category_example_field"),
        label = { Text(stringResource(R.string.category_example_add)) },
        trailingIcon = {
            IconButton(onClick = { vm.addExample(draft); draft = "" }, enabled = draft.isNotBlank(), modifier = Modifier.testTag("category_example_add")) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.category_example_add))
            }
        },
        singleLine = true,
    )
}

/** Type a phrase and see at once if it matches: the fastest way to tune a category. */
@Composable
private fun TestField(result: Pair<Float, Float>?, ready: Boolean, onTest: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(text) {
        delay(TEST_DELAY_MS)
        if (text.isNotBlank()) onTest(text)
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.category_test), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("category_test_field"), enabled = ready, label = { Text(stringResource(R.string.category_test_hint)) })
            result?.takeIf { text.isNotBlank() }?.let { (score, threshold) ->
                val match = score >= threshold
                // The bar shows the score from far below the threshold (0) to far above it (1): the threshold is the middle.
                LinearProgressIndicator({ ((score - threshold) / (2 * TEST_RANGE) + 0.5f).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                Text(
                    stringResource(if (match) R.string.category_test_match else R.string.category_test_no_match),
                    Modifier.testTag("category_test_result"),
                    color = if (match) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun PackBanner(state: CategoryUiState, onDownload: () -> Unit) {
    val size = Formatter.formatShortFileSize(LocalContext.current, state.packBytes)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.classifier_pack_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.category_pack_needed, size), style = MaterialTheme.typography.bodyMedium)
            if (state.packDownloading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                PsstextTonalButton(onClick = onDownload, modifier = Modifier.testTag("category_pack_download")) { Text(stringResource(R.string.models_download)) }
            }
        }
    }
}

private const val SAVE_DELAY_MS = 600L
private const val TEST_DELAY_MS = 350L

/** Half the width of the test bar in score units. */
private const val TEST_RANGE = 0.03f
