package dev.lalogo.psstext.ui.models

import android.text.format.Formatter
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.engine.SPEAKER_PACK_ID
import dev.lalogo.psstext.R
import dev.lalogo.psstext.ui.components.segmentedItems
import dev.lalogo.psstext.ui.components.SegmentedCard
import dev.lalogo.psstext.ui.components.SegmentGap
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.models.DownloadState
import dev.lalogo.psstext.ui.components.ConfirmDialog
import dev.lalogo.psstext.ui.components.PsstextButton
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextTextButton
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.WavyProgress
import dev.lalogo.psstext.ui.settings.DialogTags
import dev.lalogo.psstext.ui.settings.SubScreen
import dev.lalogo.psstext.ui.settings.languageName
import org.koin.compose.viewmodel.koinViewModel
import java.util.Locale

@Composable
fun ModelsScreen(onBack: () -> Unit) {
    val vm: ModelsViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    SubScreen(title = stringResource(R.string.models_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentGap),
        ) {
            items(state.packs, key = { "pack_${it.model.id}" }) { PackCard(it, state.wifiOnly, vm::onAction) }
            item { FilterChips(state, vm::onAction, Modifier.padding(bottom = 10.dp)) }
            if (state.cards.isEmpty()) item { EmptyState(R.drawable.ic_memory, stringResource(R.string.models_empty)) }
            segmentedItems(state.cards, key = { it.model.id }) { seg, card -> ModelCardView(seg, card, state.wifiOnly, vm::onAction) }
        }
    }
    state.confirmDelete?.let { DeleteDialog(it, vm::onAction) }
    state.askMetered?.let { MeteredDialog(it, vm::onAction) }
}

@Composable
private fun FilterChips(state: ModelsUiState, onAction: (ModelsAction) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LanguageChip(state.languages, state.filter.language) { onAction(ModelsAction.SetLanguage(it)) }
        ModelFlag.entries.forEach { flag ->
            FilterChip(
                selected = flag in state.filter.flags,
                onClick = { onAction(ModelsAction.ToggleFlag(flag)) },
                label = { Text(stringResource(flag.label())) },
                modifier = Modifier.testTag("filter_${flag.name}"),
            )
        }
        SizeBucket.entries.forEach { size ->
            FilterChip(
                selected = size in state.filter.sizes,
                onClick = { onAction(ModelsAction.ToggleSize(size)) },
                label = { Text(stringResource(size.label())) },
                modifier = Modifier.testTag("filter_${size.name}"),
            )
        }
    }
}

@Composable
private fun LanguageChip(languages: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(selected?.let(::languageName) ?: stringResource(R.string.models_filter_language)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_language), null, Modifier.size(18.dp)) },
            modifier = Modifier.testTag("filter_language"),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = DialogTags) {
            DropdownMenuItem(text = { Text(stringResource(R.string.models_filter_any_language)) }, onClick = { open = false; onSelect(null) })
            languages.forEach { code ->
                DropdownMenuItem(
                    text = { Text(languageName(code)) },
                    onClick = { open = false; onSelect(code) },
                    modifier = Modifier.testTag("language_$code"),
                )
            }
        }
    }
}

/**
 * An add-on pack: speaker separation (docs/DIARIZATION.md) or note categories (docs/CLASSIFY-FAILURES.md). It sits above
 * the speech models: it is an add-on, not a choice between models.
 */
@Composable
private fun PackCard(card: ModelCard, wifiOnly: Boolean, onAction: (ModelsAction) -> Unit) {
    val speaker = card.model.id == SPEAKER_PACK_ID
    val context = LocalContext.current
    val id = card.model.id
    Surface(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("model_$id"), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(if (speaker) R.drawable.ic_group else R.drawable.ic_label), null)
                Text(stringResource(if (speaker) R.string.speaker_pack_title else R.string.classifier_pack_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (card.installed) {
                    Icon(painterResource(R.drawable.ic_check_circle), stringResource(R.string.models_installed), Modifier.testTag("installed_$id"), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Text(stringResource(if (speaker) R.string.speaker_pack_body else R.string.classifier_pack_body), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.models_download_size, Formatter.formatShortFileSize(context, card.model.downloadBytes)) + " · " + stringResource(R.string.models_license, card.model.license),
                style = MaterialTheme.typography.bodySmall,
            )
            val d = card.download
            when {
                d is DownloadState.Running -> RunningRow(card.model, d, onAction)
                d is DownloadState.Queued -> QueuedRow(id, wifiOnly, onAction)
                card.installed -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { onAction(ModelsAction.AskDelete(id)) }, modifier = Modifier.testTag("delete_$id")) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.models_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
                else -> DownloadRow(card.model, (d as? DownloadState.Failed)?.code, onAction)
            }
        }
    }
}

@Composable
private fun ModelCardView(segment: Segment, card: ModelCard, wifiOnly: Boolean, onAction: (ModelsAction) -> Unit) {
    val color = if (card.isDefault) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    SegmentedCard(segment, Modifier.testTag("model_${card.model.id}"), color) {
        CardHeader(card)
        ModelTags(card.model)
        CardDetails(card)
        CardActions(card, wifiOnly, onAction)
    }
}

@Composable
private fun CardHeader(card: ModelCard) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(card.model.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (card.isDefault) DefaultBadge(card.model.id)
        if (card.installed) {
            Icon(
                painterResource(R.drawable.ic_check_circle),
                stringResource(R.string.models_installed),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("installed_${card.model.id}"),
            )
        }
    }
    if (card.model.bundled) Text(stringResource(R.string.models_bundled), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun DefaultBadge(id: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("default_badge_$id")) {
        Text(
            stringResource(R.string.models_default),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelTags(model: CatalogModel) {
    val tags = listOfNotNull(
        pluralStringResource(R.plurals.models_languages, model.languages.size, model.languages.size),
        stringResource(R.string.models_tag_detects).takeIf { model.detectsLanguage },
        stringResource(R.string.models_tag_punctuation).takeIf { model.punctuation },
        stringResource(R.string.models_tag_timestamps).takeIf { model.wordTimestamps },
        stringResource(R.string.models_tag_translation).takeIf { model.translates.isNotEmpty() },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { tag ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(tag, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
    if (model.languages.size <= LISTED_LANGUAGES) {
        Text(model.languages.joinToString(", ", transform = ::languageName), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CardDetails(card: ModelCard) {
    val context = LocalContext.current
    val model = card.model
    val lines = listOfNotNull(
        stringResource(R.string.models_download_size, Formatter.formatShortFileSize(context, model.downloadBytes)).takeIf { !model.bundled },
        stringResource(R.string.models_ram, model.ramMb),
        speedText(card),
        stringResource(R.string.models_license, model.license),
    )
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

/** "Speed on this phone" (docs/PLAN.md section 7). The speed factor is 1 / RTF. */
@Composable
private fun speedText(card: ModelCard): String {
    val rtf = card.rtf?.takeIf { it > 0 }
    return when {
        rtf == null && !card.installed -> stringResource(R.string.models_speed_after)
        rtf == null -> stringResource(R.string.models_speed_unknown)
        rtf <= 1.0 -> stringResource(R.string.models_speed_faster, factor(1 / rtf))
        else -> stringResource(R.string.models_speed_slower, factor(rtf))
    }
}

private fun factor(x: Double): String = if (x >= 10) "%.0f".format(Locale.getDefault(), x) else "%.1f".format(Locale.getDefault(), x)

@Composable
private fun CardActions(card: ModelCard, wifiOnly: Boolean, onAction: (ModelsAction) -> Unit) {
    val d = card.download
    when {
        d is DownloadState.Running -> RunningRow(card.model, d, onAction)
        d is DownloadState.Queued -> QueuedRow(card.model.id, wifiOnly, onAction)
        // An old failed job can stay in WorkManager after a later success. The installed row wins.
        card.installed -> InstalledRow(card, onAction)
        else -> DownloadRow(card.model, (d as? DownloadState.Failed)?.code, onAction)
    }
}

@Composable
private fun RunningRow(model: CatalogModel, d: DownloadState.Running, onAction: (ModelsAction) -> Unit) {
    val context = LocalContext.current
    val total = d.total.takeIf { it > 0 } ?: model.downloadBytes
    WavyProgress(
        progress = if (total > 0) (d.done.toFloat() / total).coerceIn(0f, 1f) else null,
        modifier = Modifier.fillMaxWidth().testTag("progress_${model.id}"),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.models_progress, Formatter.formatShortFileSize(context, d.done), Formatter.formatShortFileSize(context, total)),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        PsstextTextButton(onClick = { onAction(ModelsAction.Cancel(model.id)) }, modifier = Modifier.testTag("cancel_${model.id}")) {
            Text(stringResource(R.string.models_cancel))
        }
    }
}

@Composable
private fun QueuedRow(id: String, wifiOnly: Boolean, onAction: (ModelsAction) -> Unit) {
    WavyProgress(progress = null, modifier = Modifier.fillMaxWidth().testTag("progress_$id"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (wifiOnly) R.string.models_waiting_wifi else R.string.models_waiting_network),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        PsstextTextButton(onClick = { onAction(ModelsAction.Cancel(id)) }, modifier = Modifier.testTag("cancel_$id")) {
            Text(stringResource(R.string.models_cancel))
        }
    }
}

@Composable
private fun InstalledRow(card: ModelCard, onAction: (ModelsAction) -> Unit) {
    val id = card.model.id
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!card.isDefault) {
            PsstextTonalButton(onClick = { onAction(ModelsAction.SetDefault(id)) }, modifier = Modifier.testTag("default_$id")) {
                Text(stringResource(R.string.models_set_default))
            }
        }
        Spacer(Modifier.weight(1f))
        if (!card.model.bundled) {
            IconButton(onClick = { onAction(ModelsAction.AskDelete(id)) }, modifier = Modifier.testTag("delete_$id")) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.models_delete), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DownloadRow(model: CatalogModel, error: String?, onAction: (ModelsAction) -> Unit) {
    error?.let {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_error), null, tint = MaterialTheme.colorScheme.error)
            Text(downloadErrorText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
    PsstextButton(onClick = { onAction(ModelsAction.Download(model.id)) }, modifier = Modifier.testTag("download_${model.id}")) {
        Icon(painterResource(R.drawable.ic_download), null, Modifier.size(18.dp))
        Text(stringResource(if (error == null) R.string.models_download else R.string.models_retry), Modifier.padding(start = 8.dp))
    }
}

/** D2 and D3 of docs/DOWNLOAD-FAILURES.md: the user picks mobile data now, or a job that waits for Wi-Fi. */
@Composable
private fun MeteredDialog(model: CatalogModel, onAction: (ModelsAction) -> Unit) {
    val size = Formatter.formatShortFileSize(LocalContext.current, model.downloadBytes)
    PsstextDialog(
        onDismiss = { onAction(ModelsAction.DismissMetered) },
        title = stringResource(R.string.models_metered_title),
        confirmButton = {
            PsstextTextButton(onClick = { onAction(ModelsAction.AnswerMetered(allowMetered = true)) }, modifier = Modifier.testTag("confirm_metered")) {
                Text(stringResource(R.string.models_metered_confirm))
            }
        },
        dismissButton = {
            PsstextTextButton(onClick = { onAction(ModelsAction.AnswerMetered(allowMetered = false)) }, modifier = Modifier.testTag("wait_wifi")) {
                Text(stringResource(R.string.models_metered_wait))
            }
        },
    ) { Text(stringResource(R.string.models_metered_body, size)) }
}

@Composable
private fun DeleteDialog(model: CatalogModel, onAction: (ModelsAction) -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.models_delete_title, model.name),
        text = stringResource(R.string.models_delete_body),
        confirmLabel = stringResource(R.string.models_delete),
        confirmTag = "confirm_delete",
        onConfirm = { onAction(ModelsAction.ConfirmDelete) },
        onDismiss = { onAction(ModelsAction.DismissDelete) },
        icon = R.drawable.ic_delete,
        destructive = true,
    )
}

/** Text for the error codes of docs/DOWNLOAD-FAILURES.md. */
@Composable
fun downloadErrorText(code: String): String = when {
    code == "network" -> stringResource(R.string.download_error_network)
    code == "storage" -> stringResource(R.string.download_error_storage)
    code == "html" -> stringResource(R.string.download_error_html)
    code == "sha" -> stringResource(R.string.download_error_sha)
    code == "length" -> stringResource(R.string.download_error_length)
    code.startsWith("http_") -> stringResource(R.string.download_error_http, code.removePrefix("http_"))
    else -> stringResource(R.string.models_error_unknown)
}

private fun ModelFlag.label(): Int = when (this) {
    ModelFlag.DETECTS -> R.string.models_tag_detects
    ModelFlag.PUNCTUATION -> R.string.models_tag_punctuation
    ModelFlag.TIMESTAMPS -> R.string.models_tag_timestamps
    ModelFlag.TRANSLATION -> R.string.models_tag_translation
    ModelFlag.INSTALLED -> R.string.models_tag_installed
}

private fun SizeBucket.label(): Int = when (this) {
    SizeBucket.SMALL -> R.string.models_size_small
    SizeBucket.MEDIUM -> R.string.models_size_medium
    SizeBucket.LARGE -> R.string.models_size_large
}

private const val LISTED_LANGUAGES = 8
