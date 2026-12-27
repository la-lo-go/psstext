package dev.lalogo.psstext.ui.settings

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.AUTO_DELETE_DAYS
import dev.lalogo.psstext.data.BatteryMode
import dev.lalogo.psstext.data.NotifyText
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.ui.components.ConfirmDialog
import dev.lalogo.psstext.ui.components.ChoiceOption
import dev.lalogo.psstext.ui.components.ConnectedChoice
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextTextButton
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.SegmentedBox
import dev.lalogo.psstext.ui.components.SegmentedGroup
import dev.lalogo.psstext.ui.components.SegmentedRow
import dev.lalogo.psstext.ui.components.SegmentedSwitchRow
import dev.lalogo.psstext.ui.nav.AppDestination
import dev.lalogo.psstext.ui.onboarding.Access
import org.koin.compose.viewmodel.koinViewModel
import java.time.LocalDate

/** Google Play requires this link in the app and in Play Console. Both must open the same public page (docs/RELEASE.md). */
private const val PRIVACY_POLICY_URL = "https://github.com/la-lo-go/psstext/blob/main/docs/PRIVACY.md"

private enum class SettingsDialog { LANGUAGE, TARGET, BATTERY, AUTO_DELETE, RESTORE, DELETE_ALL }

@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (AppDestination) -> Unit) {
    val vm: SettingsViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val onAction = vm::onAction
    val uriHandler = LocalUriHandler.current
    val snackbar = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    LifecycleResumeEffect(Unit) {
        onAction(SettingsAction.Refresh)
        onPauseOrDispose {}
    }
    val messageText = state.message?.let { stringResource(it.text()) }
    LaunchedEffect(state.message) {
        messageText ?: return@LaunchedEffect
        val stays = state.message == SettingsMessage.FOLDER_LOOKS_WRONG
        snackbar.showSnackbar(messageText, withDismissAction = stays, duration = if (stays) SnackbarDuration.Indefinite else SnackbarDuration.Short)
        onAction(SettingsAction.MessageShown)
    }
    SubScreen(title = stringResource(R.string.settings_title), onBack = onBack, snackbar = snackbar, large = true) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            TranscriptionSection(state, onNavigate) { dialog = it }
            CategoriesSection(state, onNavigate, onAction)
            AppearanceSection(state.settings.appearance, onAction)
            GeneralSection(state, onAction)
            WhatsAppSection(state, onAction)
            CallsSection(state, onAction)
            DataSection(state, onAction) { dialog = it }
            SegmentedGroup(
                stringResource(R.string.settings_section_about),
                listOf(
                    { SegmentedRow(it, stringResource(R.string.settings_privacy), null, "settings_privacy", R.drawable.ic_lock) { uriHandler.openUri(PRIVACY_POLICY_URL) } },
                    { SegmentedRow(it, stringResource(R.string.settings_licenses), null, "settings_licenses", R.drawable.ic_help) { onNavigate(AppDestination.Licenses) } },
                ),
            )
        }
    }
    dialog?.let { SettingsDialogs(it, state, onAction) { dialog = null } }
    state.pendingDelete?.let { AutoDeleteConfirm(it, onAction) }
}

@Composable
private fun TranscriptionSection(state: SettingsUiState, onNavigate: (AppDestination) -> Unit, open: (SettingsDialog) -> Unit) {
    val s = state.settings
    val model = state.models.firstOrNull { it.id == s.defaultModelId }?.name ?: s.defaultModelId
    SegmentedGroup(
        stringResource(R.string.settings_section_transcription),
        listOf(
            // The Models screen holds all model choices: download, default and delete. The label shows the current default.
            { SegmentedRow(it, stringResource(R.string.settings_models), model, "settings_models", R.drawable.ic_memory) { onNavigate(AppDestination.Models) } },
            { SegmentedRow(it, stringResource(R.string.settings_language), languageLabel(s.globalLanguage), "settings_language", R.drawable.ic_language) { open(SettingsDialog.LANGUAGE) } },
            { SegmentedRow(it, stringResource(R.string.settings_translate_target), targetLabel(s.translateTarget), "settings_translate_target", R.drawable.ic_translate) { open(SettingsDialog.TARGET) } },
            { SegmentedRow(it, stringResource(R.string.settings_battery), stringResource(s.batteryMode.label()), "settings_battery", R.drawable.ic_schedule) { open(SettingsDialog.BATTERY) } },
        ),
    )
}

/** Note categories (docs/CLASSIFY-FAILURES.md). The Gemini Nano rows show only on a phone with AICore (K41). */
@Composable
private fun CategoriesSection(state: SettingsUiState, onNavigate: (AppDestination) -> Unit, onAction: (SettingsAction) -> Unit) {
    val s = state.settings
    val categories: @Composable (Segment) -> Unit = {
        SegmentedRow(it, stringResource(R.string.settings_categories), stringResource(R.string.settings_categories_hint), "settings_categories", R.drawable.ic_auto_awesome) {
            onNavigate(AppDestination.Tags)
        }
    }
    val nano: List<@Composable (Segment) -> Unit> = if (!state.nanoSupported) emptyList() else listOf(
        { SegmentedSwitchRow(it, stringResource(R.string.settings_nano_check), stringResource(R.string.settings_nano_check_hint), "settings_nano_check", s.nanoCheck) { on -> onAction(SettingsAction.SetNanoCheck(on)) } },
        { SegmentedSwitchRow(it, stringResource(R.string.settings_nano_summary), stringResource(R.string.settings_nano_summary_hint), "settings_nano_summary", s.nanoSummary) { on -> onAction(SettingsAction.SetNanoSummary(on)) } },
    )
    SegmentedGroup(stringResource(R.string.settings_section_categories), listOf(categories) + nano)
}

@Composable
private fun GeneralSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit) {
    val s = state.settings
    SegmentedGroup(
        stringResource(R.string.settings_section_general),
        listOf(
            {
                SegmentedSwitchRow(
                    it, stringResource(R.string.settings_wifi_only), null, "settings_wifi_only", s.wifiOnly,
                    icon = R.drawable.ic_download,
                ) { on -> onAction(SettingsAction.SetWifiOnly(on)) }
            },
            {
                SegmentedSwitchRow(
                    it,
                    stringResource(R.string.settings_app_lock),
                    if (state.canLock || s.appLock) null else stringResource(R.string.settings_app_lock_unavailable),
                    "settings_app_lock",
                    checked = s.appLock,
                    icon = R.drawable.ic_lock,
                    enabled = state.canLock || s.appLock,
                ) { on -> onAction(SettingsAction.SetAppLock(on)) }
            },
            { NotifyTextRow(it, s.notifyText, s.appLock, onAction) },
        ),
    )
}

/** Full text or the start of it. With the app lock on, no notification shows the text, so the choice has no effect: it is off. */
@Composable
private fun NotifyTextRow(segment: Segment, mode: NotifyText, locked: Boolean, onAction: (SettingsAction) -> Unit) {
    val options = listOf(
        ChoiceOption(NotifyText.START, stringResource(R.string.settings_notify_start), null, "notify_text_START"),
        ChoiceOption(NotifyText.FULL, stringResource(R.string.settings_notify_full), null, "notify_text_FULL"),
    )
    SegmentedBox(segment) {
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_notes), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column {
                Text(stringResource(R.string.settings_notify_text), style = MaterialTheme.typography.bodyLarge)
                if (locked) {
                    Text(stringResource(R.string.settings_notify_locked), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ConnectedChoice(options, mode, { onAction(SettingsAction.SetNotifyText(it)) }, Modifier.padding(horizontal = 16.dp), enabled = !locked)
    }
}

@Composable
private fun WhatsAppSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit) {
    val context = LocalContext.current
    val pick = rememberFolderPicker(onAction)
    val folders = state.sources.map { source ->
        @Composable { seg: Segment ->
            FolderRow(seg, source, granted = source.id in state.settings.grants, newest = state.newestAudio[source.id], onPick = { pick(source) }) { onAction(SettingsAction.RemoveFolder(source)) }
        }
    }
    val listener: @Composable (Segment) -> Unit = {
        SegmentedRow(
            it,
            stringResource(R.string.settings_listener),
            stringResource(if (state.listenerGranted) R.string.settings_listener_on else R.string.settings_listener_off),
            "settings_listener",
            R.drawable.ic_notifications,
        ) { Access.openListenerSettings(context) }
    }
    SegmentedGroup(stringResource(R.string.settings_section_whatsapp), folders + listener)
}

/** The system folder picker. The result goes to the action of the source that asked for it. */
@Composable
private fun rememberFolderPicker(onAction: (SettingsAction) -> Unit): (Source) -> Unit {
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val source = picking?.let(Sources::byId)
        if (uri != null && source != null) onAction(SettingsAction.FolderPicked(source, uri))
        picking = null
    }
    return { source ->
        picking = source.id
        picker.launch(source.startFolder(context))
    }
}

/** The folder of a call recorder (Cube ACR or the phone call recorder). New files in it are transcribed (docs/INGEST-FAILURES.md C1 to C16). */
@Composable
private fun CallsSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit) {
    val pick = rememberFolderPicker(onAction)
    SegmentedGroup(
        stringResource(R.string.settings_section_calls),
        listOf { seg ->
            FolderRow(seg, Sources.CALLS, granted = Sources.CALLS_ID in state.settings.grants, newest = state.newestAudio[Sources.CALLS_ID], onPick = { pick(Sources.CALLS) }) {
                onAction(SettingsAction.RemoveFolder(Sources.CALLS))
            }
        },
    )
}

@StringRes
private fun Source.folderLabel() = when {
    isCalls -> R.string.settings_folder_calls
    this == Sources.BUSINESS -> R.string.settings_folder_business
    else -> R.string.settings_folder_whatsapp
}

/** [newest] is null until the folder is read. */
@Composable
private fun folderStatus(granted: Boolean, newest: Long?): String = when {
    !granted -> stringResource(R.string.settings_folder_missing)
    newest == null -> stringResource(R.string.settings_folder_granted)
    newest == 0L -> stringResource(R.string.settings_folder_empty)
    else -> stringResource(R.string.settings_folder_newest, DateUtils.formatDateTime(LocalContext.current, newest, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME))
}

/** The status has its own line below the buttons, with the full width: beside them the date of the newest audio did not fit. */
@Composable
private fun FolderRow(segment: Segment, source: Source, granted: Boolean, newest: Long?, onPick: () -> Unit, onRemove: () -> Unit) = SegmentedBox(segment) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // A weighted child of a FlowRow counts with its longest word, so the buttons go to the next line before a word breaks (a large font).
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_folder_open), null, Modifier.padding(end = 16.dp), tint = quiet)
            Text(stringResource(source.folderLabel()), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
        Row {
            if (granted) {
                PsstextTextButton(onClick = onRemove, modifier = Modifier.testTag("settings_folder_remove_${source.id}")) {
                    Text(stringResource(R.string.settings_folder_remove))
                }
            }
            PsstextTonalButton(onClick = onPick, modifier = Modifier.testTag("settings_folder_${source.id}")) {
                Text(stringResource(if (granted) R.string.settings_folder_change else R.string.settings_folder_grant))
            }
        }
    }
    Text(
        folderStatus(granted, newest),
        Modifier.padding(start = 56.dp, end = 16.dp, top = 4.dp).testTag("settings_folder_status_${source.id}"),
        style = MaterialTheme.typography.bodyMedium,
        color = quiet,
    )
}

@Composable
private fun DataSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit, open: (SettingsDialog) -> Unit) {
    val date = LocalDate.now().toString()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        uri?.let { onAction(SettingsAction.Export(it)) }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { onAction(SettingsAction.Backup(it)) }
    }
    val idle = !state.busy
    SegmentedGroup(
        stringResource(R.string.settings_section_data),
        listOf(
            {
                SegmentedRow(
                    it, stringResource(R.string.settings_auto_delete), stringResource(autoDeleteLabel(state.settings.autoDeleteDays)), "settings_auto_delete",
                    R.drawable.ic_history, idle,
                ) { open(SettingsDialog.AUTO_DELETE) }
            },
            { SegmentedRow(it, stringResource(R.string.settings_export), null, "settings_export", R.drawable.ic_file_open, idle) { export.launch("psstext-export-$date.md") } },
            { SegmentedRow(it, stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_body), "settings_backup", R.drawable.ic_upload_file, idle) { backup.launch("psstext-backup-$date.json") } },
            { SegmentedRow(it, stringResource(R.string.settings_restore), null, "settings_restore", R.drawable.ic_history, idle) { open(SettingsDialog.RESTORE) } },
            {
                SegmentedRow(
                    it, stringResource(R.string.settings_delete_all), null, "settings_delete_all",
                    R.drawable.ic_delete_forever, idle, danger = true,
                ) { open(SettingsDialog.DELETE_ALL) }
            },
        ),
    )
}

@Composable
private fun SettingsDialogs(dialog: SettingsDialog, state: SettingsUiState, onAction: (SettingsAction) -> Unit, close: () -> Unit) {
    val s = state.settings
    when (dialog) {
        SettingsDialog.LANGUAGE -> ChoiceDialog(
            stringResource(R.string.settings_language), listOf(null to languageLabel(null)) + state.languages.map { it to languageName(it) },
            s.globalLanguage, "language_option_", close,
        ) { onAction(SettingsAction.SetLanguage(it)) }
        SettingsDialog.TARGET -> ChoiceDialog(
            stringResource(R.string.settings_translate_target), listOf(null to targetLabel(null)) + state.targets.map { it to languageName(it) },
            s.translateTarget, "target_option_", close,
        ) { onAction(SettingsAction.SetTarget(it)) }
        SettingsDialog.BATTERY -> ChoiceDialog(
            stringResource(R.string.settings_battery), BatteryMode.entries.map { it to stringResource(it.label()) }, s.batteryMode, "battery_", close,
        ) { onAction(SettingsAction.SetBattery(it)) }
        SettingsDialog.AUTO_DELETE -> ChoiceDialog(
            stringResource(R.string.settings_auto_delete), AUTO_DELETE_DAYS.map { it to stringResource(autoDeleteLabel(it)) }, s.autoDeleteDays, "auto_delete_", close,
        ) { onAction(SettingsAction.AskAutoDelete(it)) }
        SettingsDialog.RESTORE -> RestoreDialog(onAction, close)
        SettingsDialog.DELETE_ALL -> ConfirmDialog(
            title = stringResource(R.string.settings_delete_all_confirm_title),
            text = stringResource(R.string.settings_delete_all_confirm_body),
            confirmLabel = stringResource(R.string.settings_delete_all_confirm),
            confirmTag = "confirm_delete_all",
            onConfirm = { onAction(SettingsAction.DeleteAll); close() },
            onDismiss = close,
            icon = R.drawable.ic_delete_forever,
            destructive = true,
        )
    }
}

/** One choice of a list. The test tag of an option is [tagPrefix] plus the value ("auto" for null). */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    PsstextDialog(
        onDismiss = onDismiss,
        title = title,
        confirmButton = { PsstextTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            options.forEach { (value, label) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value); onDismiss() })
                        .testTag(tagPrefix + (value?.toString() ?: "auto"))
                        .padding(vertical = 8.dp),
                ) {
                    RadioButton(selected = value == selected, onClick = null)
                    Text(label, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

private fun autoDeleteLabel(days: Int): Int = when (days) {
    30 -> R.string.auto_delete_30
    90 -> R.string.auto_delete_90
    180 -> R.string.auto_delete_180
    365 -> R.string.auto_delete_365
    else -> R.string.auto_delete_off
}

/** What changes now, then the rule in one sentence (docs/RETENTION-FAILURES.md R6, R7). */
@Composable
private fun AutoDeleteConfirm(pending: PendingDelete, onAction: (SettingsAction) -> Unit) {
    val resources = LocalResources.current
    val p = pending.preview
    val text = listOfNotNull(
        p.toTrash.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.auto_delete_to_trash, it, it) },
        p.toDelete.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.auto_delete_to_delete, it, it) },
        resources.getString(R.string.auto_delete_rule),
    ).joinToString(" ")
    ConfirmDialog(
        title = stringResource(R.string.auto_delete_title),
        text = text,
        confirmLabel = stringResource(R.string.auto_delete_confirm),
        confirmTag = "confirm_auto_delete",
        onConfirm = { onAction(SettingsAction.ConfirmAutoDelete) },
        onDismiss = { onAction(SettingsAction.CancelAutoDelete) },
        icon = R.drawable.ic_delete,
        destructive = true,
    )
}

/** docs/BACKUP-FAILURES.md B20: confirm first, then pick the file. */
@Composable
private fun RestoreDialog(onAction: (SettingsAction) -> Unit, close: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { onAction(SettingsAction.Restore(it)) }
        close()
    }
    ConfirmDialog(
        title = stringResource(R.string.settings_restore_confirm_title),
        text = stringResource(R.string.settings_restore_confirm_body),
        confirmLabel = stringResource(R.string.settings_restore_confirm),
        confirmTag = "confirm_restore",
        onConfirm = { picker.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
        onDismiss = close,
        icon = R.drawable.ic_warning,
        destructive = true,
    )
}

@Composable
private fun languageLabel(code: String?): String = code?.let(::languageName) ?: stringResource(R.string.settings_language_auto)

@Composable
private fun targetLabel(code: String?): String = code?.let(::languageName) ?: stringResource(R.string.settings_target_phone, languageName(phoneLanguage()))

private fun BatteryMode.label(): Int = when (this) {
    BatteryMode.NOW -> R.string.settings_battery_now
    BatteryMode.NOT_LOW -> R.string.settings_battery_not_low
    BatteryMode.CHARGING -> R.string.settings_battery_charging
}

private fun SettingsMessage.text(): Int = when (this) {
    SettingsMessage.EXPORTED -> R.string.backup_exported
    SettingsMessage.BACKED_UP -> R.string.backup_done
    SettingsMessage.RESTORED -> R.string.backup_restored
    SettingsMessage.DELETED_ALL -> R.string.settings_deleted_all
    SettingsMessage.WRITE_FAILED -> R.string.backup_write_failed
    SettingsMessage.FOLDER_REFUSED -> R.string.settings_folder_refused
    SettingsMessage.FOLDER_LOOKS_WRONG -> R.string.folder_looks_wrong
    SettingsMessage.RESTORE_FORMAT -> R.string.backup_error_format
    SettingsMessage.RESTORE_VERSION -> R.string.backup_error_version
    SettingsMessage.RESTORE_INVALID -> R.string.backup_error_invalid
    SettingsMessage.RESTORE_DATA -> R.string.backup_error_data
    SettingsMessage.RESTORE_IO -> R.string.backup_error_io
}
