package dev.lalogo.psstext.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.BatteryMode
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.ThemeMode
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.ui.components.ConfirmDialog
import dev.lalogo.psstext.ui.components.PsstextDialog
import dev.lalogo.psstext.ui.components.PsstextTextButton
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import dev.lalogo.psstext.ui.nav.AppDestination
import dev.lalogo.psstext.ui.onboarding.Access
import org.koin.compose.viewmodel.koinViewModel
import java.time.LocalDate

private enum class SettingsDialog { MODEL, LANGUAGE, TARGET, BATTERY, THEME, RESTORE, DELETE_ALL }

@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (AppDestination) -> Unit) {
    val vm: SettingsViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val onAction = vm::onAction
    val snackbar = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    LifecycleResumeEffect(Unit) {
        onAction(SettingsAction.Refresh)
        onPauseOrDispose {}
    }
    val messageText = state.message?.let { stringResource(it.text()) }
    LaunchedEffect(state.message) {
        messageText ?: return@LaunchedEffect
        snackbar.showSnackbar(messageText)
        onAction(SettingsAction.MessageShown)
    }
    SubScreen(title = stringResource(R.string.settings_title), onBack = onBack, snackbar = snackbar) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            TranscriptionSection(state) { dialog = it }
            GeneralSection(state, onAction) { dialog = it }
            WhatsAppSection(state, onAction)
            DataSection(state, onAction) { dialog = it }
            Header(stringResource(R.string.settings_section_about))
            SettingRow(
                stringResource(R.string.settings_licenses), null, "settings_licenses",
                onClick = { onNavigate(AppDestination.Licenses) },
            )
        }
    }
    dialog?.let { SettingsDialogs(it, state, onAction) { dialog = null } }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingRow(title: String, value: String?, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = value?.let { { Text(it) } },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).testTag(tag),
    )
}

@Composable
private fun SwitchRow(title: String, value: String?, tag: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = value?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag),
    )
}

@Composable
private fun TranscriptionSection(state: SettingsUiState, open: (SettingsDialog) -> Unit) {
    val s = state.settings
    Header(stringResource(R.string.settings_section_transcription))
    val model = state.models.firstOrNull { it.id == s.defaultModelId }?.name ?: s.defaultModelId
    SettingRow(stringResource(R.string.settings_default_model), model, "settings_default_model") { open(SettingsDialog.MODEL) }
    SettingRow(stringResource(R.string.settings_language), languageLabel(s.globalLanguage), "settings_language") { open(SettingsDialog.LANGUAGE) }
    SettingRow(stringResource(R.string.settings_translate_target), targetLabel(s.translateTarget), "settings_translate_target") { open(SettingsDialog.TARGET) }
    SettingRow(stringResource(R.string.settings_battery), stringResource(s.batteryMode.label()), "settings_battery") { open(SettingsDialog.BATTERY) }
}

@Composable
private fun GeneralSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit, open: (SettingsDialog) -> Unit) {
    val s = state.settings
    Header(stringResource(R.string.settings_section_general))
    SwitchRow(stringResource(R.string.settings_wifi_only), stringResource(R.string.settings_wifi_only_body), "settings_wifi_only", s.wifiOnly) {
        onAction(SettingsAction.SetWifiOnly(it))
    }
    SwitchRow(
        stringResource(R.string.settings_app_lock),
        stringResource(if (state.canLock || s.appLock) R.string.settings_app_lock_body else R.string.settings_app_lock_unavailable),
        "settings_app_lock",
        checked = s.appLock,
        enabled = state.canLock || s.appLock,
    ) { onAction(SettingsAction.SetAppLock(it)) }
    SettingRow(stringResource(R.string.settings_theme), stringResource(s.theme.label()), "settings_theme") { open(SettingsDialog.THEME) }
}

@Composable
private fun WhatsAppSection(state: SettingsUiState, onAction: (SettingsAction) -> Unit) {
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val source = picking?.let(Sources::byId)
        if (uri != null && source != null) onAction(SettingsAction.FolderPicked(source, uri))
        picking = null
    }
    Header(stringResource(R.string.settings_section_whatsapp))
    state.sources.forEach { source ->
        FolderRow(source, granted = source.id in state.settings.grants, onPick = { picking = source.id; picker.launch(source.initialUri) }) {
            onAction(SettingsAction.RemoveFolder(source))
        }
    }
    SettingRow(
        stringResource(R.string.settings_listener),
        stringResource(if (state.listenerGranted) R.string.settings_listener_on else R.string.settings_listener_off),
        "settings_listener",
    ) { Access.openListenerSettings(context) }
}

@Composable
private fun FolderRow(source: Source, granted: Boolean, onPick: () -> Unit, onRemove: () -> Unit) {
    val title = stringResource(if (source == Sources.BUSINESS) R.string.settings_folder_business else R.string.settings_folder_whatsapp)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(stringResource(if (granted) R.string.settings_folder_granted else R.string.settings_folder_missing)) },
        leadingContent = { Icon(painterResource(R.drawable.ic_folder_open), null) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (granted) {
                    PsstextTextButton(onClick = onRemove, modifier = Modifier.testTag("settings_folder_remove_${source.id}")) {
                        Text(stringResource(R.string.settings_folder_remove))
                    }
                }
                PsstextTonalButton(onClick = onPick, modifier = Modifier.testTag("settings_folder_${source.id}")) {
                    Text(stringResource(if (granted) R.string.settings_folder_change else R.string.settings_folder_grant))
                }
            }
        },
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
    Header(stringResource(R.string.settings_section_data))
    SettingRow(stringResource(R.string.settings_export), stringResource(R.string.settings_export_body), "settings_export", enabled = !state.busy) {
        export.launch("psstext-export-$date.md")
    }
    SettingRow(stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_body), "settings_backup", enabled = !state.busy) {
        backup.launch("psstext-backup-$date.json")
    }
    SettingRow(stringResource(R.string.settings_restore), stringResource(R.string.settings_restore_body), "settings_restore", enabled = !state.busy) {
        open(SettingsDialog.RESTORE)
    }
    DangerRow(stringResource(R.string.settings_delete_all), stringResource(R.string.settings_delete_all_body), "settings_delete_all", enabled = !state.busy) {
        open(SettingsDialog.DELETE_ALL)
    }
}

@Composable
private fun DangerRow(title: String, value: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        leadingContent = { Icon(painterResource(R.drawable.ic_delete_forever), null) },
        colors = ListItemDefaults.colors(headlineColor = error, leadingIconColor = error),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).testTag(tag),
    )
}

@Composable
private fun SettingsDialogs(dialog: SettingsDialog, state: SettingsUiState, onAction: (SettingsAction) -> Unit, close: () -> Unit) {
    val s = state.settings
    when (dialog) {
        SettingsDialog.MODEL -> ChoiceDialog(
            stringResource(R.string.settings_default_model), state.models.map { it.id to it.name }, s.defaultModelId, "model_option_", close,
        ) { onAction(SettingsAction.SetDefaultModel(it)) }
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
        SettingsDialog.THEME -> ChoiceDialog(
            stringResource(R.string.settings_theme), ThemeMode.entries.map { it to stringResource(it.label()) }, s.theme, "theme_", close,
        ) { onAction(SettingsAction.SetTheme(it)) }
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
                    modifier = Modifier.fillMaxWidth()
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

private fun ThemeMode.label(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

private fun SettingsMessage.text(): Int = when (this) {
    SettingsMessage.EXPORTED -> R.string.backup_exported
    SettingsMessage.BACKED_UP -> R.string.backup_done
    SettingsMessage.RESTORED -> R.string.backup_restored
    SettingsMessage.DELETED_ALL -> R.string.settings_deleted_all
    SettingsMessage.WRITE_FAILED -> R.string.backup_write_failed
    SettingsMessage.FOLDER_REFUSED -> R.string.settings_folder_refused
    SettingsMessage.RESTORE_FORMAT -> R.string.backup_error_format
    SettingsMessage.RESTORE_VERSION -> R.string.backup_error_version
    SettingsMessage.RESTORE_INVALID -> R.string.backup_error_invalid
    SettingsMessage.RESTORE_DATA -> R.string.backup_error_data
    SettingsMessage.RESTORE_IO -> R.string.backup_error_io
}
