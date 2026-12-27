package dev.lalogo.psstext.ui.onboarding

import android.Manifest
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.ui.components.PsstextButton
import dev.lalogo.psstext.ui.components.PsstextTonalButton
import org.koin.compose.viewmodel.koinViewModel

/** One screen, one tap for each permission. Nothing is mandatory: Start is always enabled. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val vm: OnboardingViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.finished) { if (state.finished) onDone() }
    // The user grants special access in system settings. Read the state again when the app comes back.
    LifecycleResumeEffect(Unit) {
        vm.onAction(OnboardingAction.Refresh)
        onPauseOrDispose {}
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onAction(OnboardingAction.Refresh) }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_mic), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.onboarding_body), style = MaterialTheme.typography.bodyLarge)
                Item(R.drawable.ic_notifications, stringResource(R.string.onboarding_listener), stringResource(R.string.onboarding_listener_hint), state.listenerGranted, "grant_listener", stringResource(R.string.onboarding_allow)) {
                    Access.openListenerSettings(context)
                }
                state.sources.forEach { source ->
                    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                        uri?.let { vm.onAction(OnboardingAction.FolderPicked(source, it)) }
                    }
                    val title = if (source == Sources.BUSINESS) R.string.onboarding_folder_business else R.string.onboarding_folder
                    Item(R.drawable.ic_folder_open, stringResource(title), stringResource(R.string.onboarding_folder_hint), source.id in state.grantedSources, "grant_folder_${source.id}", stringResource(R.string.onboarding_select)) {
                        picker.launch(source.initialUri)
                    }
                }
                if (state.folderLooksWrong) Text(stringResource(R.string.folder_looks_wrong), color = MaterialTheme.colorScheme.error)
                if (state.folderRefused) Text(stringResource(R.string.onboarding_folder_refused), color = MaterialTheme.colorScheme.error)
                Item(R.drawable.ic_chat, stringResource(R.string.onboarding_notifications), stringResource(R.string.onboarding_notifications_hint), state.notificationsGranted, "grant_notifications", stringResource(R.string.onboarding_allow)) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                state.suggested?.let { model ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(state.downloadSuggested, role = Role.Checkbox) { vm.onAction(OnboardingAction.SetDownload(it)) }
                            .testTag("onboarding_model_check"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = state.downloadSuggested, onCheckedChange = null)
                        Text(stringResource(R.string.onboarding_model, model.name, Formatter.formatShortFileSize(context, model.downloadBytes)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(stringResource(R.string.onboarding_later), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            PsstextButton(onClick = { vm.onAction(OnboardingAction.Finish) }, modifier = Modifier.fillMaxWidth().testTag("onboarding_done")) {
                Text(stringResource(R.string.onboarding_done))
            }
        }
    }
}

/** One checklist row: a check when done, else a one-tap button. */
@Composable
private fun Item(@DrawableRes icon: Int, title: String, hint: String, done: Boolean, tag: String, button: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (done) {
                Icon(painterResource(R.drawable.ic_check_circle), stringResource(R.string.onboarding_ok), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("${tag}_ok"))
            } else {
                PsstextTonalButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(button) }
            }
        }
    }
}
