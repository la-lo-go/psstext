package dev.lalogo.psstext.ui.models

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.IconButton
import dev.lalogo.psstext.ui.components.quickResize
import dev.lalogo.psstext.ui.components.segmentShape
import dev.lalogo.psstext.engine.SPEAKER_PACK_ID
import dev.lalogo.psstext.engine.CLASSIFIER_PACK_ID
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.annotation.StringRes
import android.text.format.Formatter
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.ui.components.segmentedItems
import dev.lalogo.psstext.ui.components.SegmentGap
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.EmptyState
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.models.DownloadState
import dev.lalogo.psstext.ui.components.ConfirmDialog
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
            item(key = "h_speech") { GroupTitle(R.string.models_section_speech) }
            item(key = "filters") { FilterChips(state, vm::onAction, Modifier.padding(bottom = 8.dp)) }
            if (state.cards.isEmpty()) item { EmptyState(R.drawable.ic_memory, stringResource(R.string.models_empty)) }
            segmentedItems(state.cards, key = { it.model.id }) { seg, card -> ModelRow(seg, card, state.wifiOnly, vm::onAction) }
            // Add-ons are not a choice between models: each one adds a feature to every speech model.
            item(key = "h_addons") { GroupTitle(R.string.models_section_addons, Modifier.padding(top = 16.dp)) }
            segmentedItems(state.packs, key = { "pack_${it.model.id}" }) { seg, card -> ModelRow(seg, card, state.wifiOnly, vm::onAction) }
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
    // The language count is in the summary line of the row.
    val tags = listOfNotNull(
        stringResource(R.string.models_tag_detects).takeIf { model.detectsLanguage },
        stringResource(R.string.models_tag_punctuation).takeIf { model.punctuation },
        stringResource(R.string.models_tag_timestamps).takeIf { model.wordTimestamps },
        stringResource(R.string.models_tag_translation).takeIf { model.translates.isNotEmpty() },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { tag ->
            // Outlined, not filled: a filled tag disappears on the selected container of the default model.
            Surface(shape = MaterialTheme.shapes.small, color = Color.Transparent, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Text(tag, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
    if (model.languages.size <= LISTED_LANGUAGES) {
        Text(model.languages.joinToString(", ", transform = ::languageName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
private fun GroupTitle(@StringRes title: Int, modifier: Modifier = Modifier) {
    Text(stringResource(title), modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

/**
 * One model as a row of a segmented group, like the Settings rows: state icon, name, one summary line, and the main
 * action. A tap opens the details and the less common actions. The default model has the selected container.
 */
@Composable
private fun ModelRow(segment: Segment, card: ModelCard, wifiOnly: Boolean, onAction: (ModelsAction) -> Unit) {
    val id = card.model.id
    var open by rememberSaveable(id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // Only the header takes the tap: its size never changes, so the ripple does not stretch while the details open.
    // The Surface clips the ripple to the segment shape.
    Surface(
        shape = segmentShape(segment),
        color = if (card.isDefault) colors.secondaryContainer else colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag("model_$id"),
    ) {
        Column(Modifier.quickResize()) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ModelIcon(card)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title(card), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.isDefault) DefaultBadge(id)
                    }
                    Text(summary(card), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Trailing(card, onAction)
            }
            val d = card.download
            val below = open || d is DownloadState.Running || d is DownloadState.Queued || (d is DownloadState.Failed && !card.installed)
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = if (below) 14.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (d) {
                    is DownloadState.Running -> RunningRow(card.model, d, onAction)
                    is DownloadState.Queued -> QueuedRow(id, wifiOnly, onAction)
                    is DownloadState.Failed -> if (!card.installed) ErrorLine(d.code)
                    else -> Unit
                }
                AnimatedVisibility(open) { Details(card, onAction) }
            }
        }
    }
}

private val ModelCard.addon get() = model.id == SPEAKER_PACK_ID || model.id == CLASSIFIER_PACK_ID

/** An add-on has a name in the UI language; a speech model keeps its own name. */
@Composable
private fun title(card: ModelCard): String = when (card.model.id) {
    SPEAKER_PACK_ID -> stringResource(R.string.speaker_pack_title)
    CLASSIFIER_PACK_ID -> stringResource(R.string.classifier_pack_title)
    else -> card.model.name
}

/** The state shows in the icon: the default model has a filled check, an installed one a tonal circle. */
@Composable
private fun ModelIcon(card: ModelCard) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        card.isDefault -> colors.primary to colors.onPrimary
        card.installed -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    val icon = when {
        card.isDefault -> R.drawable.ic_check
        card.model.id == SPEAKER_PACK_ID -> R.drawable.ic_group
        card.model.id == CLASSIFIER_PACK_ID -> R.drawable.ic_label
        else -> R.drawable.ic_memory
    }
    Box(Modifier.size(40.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = content)
    }
}

/** Speech model: "25 languages · 670 MB" before the download, "25 languages · 20× faster" after it. Add-on: what it does. */
@Composable
private fun summary(card: ModelCard): String {
    when (card.model.id) {
        SPEAKER_PACK_ID -> return stringResource(R.string.speaker_pack_body)
        CLASSIFIER_PACK_ID -> return stringResource(R.string.classifier_pack_body)
    }
    val context = LocalContext.current
    val model = card.model
    return listOfNotNull(
        pluralStringResource(R.plurals.models_languages, model.languages.size, model.languages.size),
        // On the phone, the speed matters more than the download size. The size stays in the details.
        if (card.installed) shortSpeed(card) else Formatter.formatShortFileSize(context, model.downloadBytes),
    ).joinToString(" · ")
}

@Composable
private fun shortSpeed(card: ModelCard): String? {
    val rtf = card.rtf?.takeIf { it > 0 } ?: return null
    return if (rtf <= 1.0) stringResource(R.string.models_speed_short_faster, factor(1 / rtf)) else stringResource(R.string.models_speed_short_slower, factor(rtf))
}

/** The main action: download, nothing while the progress row shows, or a check when the model is on the phone. */
@Composable
private fun Trailing(card: ModelCard, onAction: (ModelsAction) -> Unit) {
    val id = card.model.id
    val d = card.download
    when {
        d is DownloadState.Running || d is DownloadState.Queued -> Unit
        // An old failed job can stay in WorkManager after a later success. The installed row wins.
        // The check uses the same 48 dp slot as the download button. A fixed padding rounds differently and moves the check 1 px.
        card.installed -> Icon(painterResource(R.drawable.ic_check_circle), stringResource(R.string.models_installed), Modifier.testTag("installed_$id").minimumInteractiveComponentSize(), tint = MaterialTheme.colorScheme.primary)
        else -> FilledTonalIconButton(onClick = { onAction(ModelsAction.Download(id)) }, modifier = Modifier.testTag("download_$id")) {
            val retry = d is DownloadState.Failed
            Icon(painterResource(if (retry) R.drawable.ic_refresh else R.drawable.ic_download), stringResource(if (retry) R.string.models_retry else R.string.models_download))
        }
    }
}

@Composable
private fun ErrorLine(code: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(R.drawable.ic_error), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
        Text(downloadErrorText(code), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The details and the less common actions, under the row, in line with the text after the icon. */
@Composable
private fun Details(card: ModelCard, onAction: (ModelsAction) -> Unit) {
    val model = card.model
    val id = model.id
    val context = LocalContext.current
    Column(Modifier.padding(start = 56.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!card.addon) ModelTags(model)
        val lines = listOfNotNull(
            stringResource(R.string.models_download_size, Formatter.formatShortFileSize(context, model.downloadBytes)).takeIf { !model.bundled },
            stringResource(R.string.models_ram, model.ramMb),
            speedText(card).takeIf { !card.addon },
            stringResource(R.string.models_license, model.license),
        )
        // Delete sits next to the details: a row of its own would be empty space when it is the only action.
        Row(verticalAlignment = Alignment.Bottom) {
            Text(lines.joinToString("\n"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (card.installed && !model.bundled) {
                IconButton(onClick = { onAction(ModelsAction.AskDelete(id)) }, modifier = Modifier.testTag("delete_$id")) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.models_delete), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (card.installed && !card.isDefault && !card.addon) {
            PsstextTonalButton(onClick = { onAction(ModelsAction.SetDefault(id)) }, modifier = Modifier.testTag("default_$id")) { Text(stringResource(R.string.models_set_default)) }
        }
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
