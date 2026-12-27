package dev.lalogo.psstext.ui.onboarding

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.ingest.ScanScheduler
import dev.lalogo.psstext.models.ModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val onboardingModule = module {
    viewModelOf(::OnboardingViewModel)
}

/** One screen with a checklist (docs/PLAN.md 6.1). Each item is optional. The Business folder shows only when Business is installed. */
data class OnboardingUiState(
    val sources: List<Source>,
    val listenerGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val grantedSources: Set<String> = emptySet(),
    val folderRefused: Boolean = false,
    val folderLooksWrong: Boolean = false,
    val suggested: CatalogModel? = null,
    val downloadSuggested: Boolean = true,
    val finished: Boolean = false,
)

sealed interface OnboardingAction {
    data object Refresh : OnboardingAction
    data class FolderPicked(val source: Source, val uri: Uri) : OnboardingAction
    data class SetDownload(val on: Boolean) : OnboardingAction
    data object Finish : OnboardingAction
}

class OnboardingViewModel(
    private val context: Context,
    private val settings: SettingsRepository,
    catalog: Catalog,
    private val manager: ModelManager,
    private val host: EngineHost,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val local = MutableStateFlow(
        OnboardingUiState(sources = Sources.all.filter { it == Sources.WHATSAPP || it.isInstalled(context) }, suggested = catalog.suggested),
    )

    val state: StateFlow<OnboardingUiState> = combine(local, settings.settings) { s, prefs -> s.copy(grantedSources = prefs.grants.keys) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), local.value)

    fun onAction(action: OnboardingAction) {
        when (action) {
            OnboardingAction.Refresh -> local.update {
                it.copy(listenerGranted = Access.listenerGranted(context), notificationsGranted = Access.notificationsGranted(context))
            }
            is OnboardingAction.FolderPicked -> viewModelScope.launch {
                val ok = Access.grantFolder(context, settings, action.source, action.uri)
                val wrong = ok && Access.looksWrong(context, settings, action.source, action.uri)
                local.update { it.copy(folderRefused = !ok, folderLooksWrong = wrong) }
            }
            is OnboardingAction.SetDownload -> local.update { it.copy(downloadSuggested = action.on) }
            OnboardingAction.Finish -> finish()
        }
    }

    private fun finish() {
        val s = local.value
        viewModelScope.launch {
            settings.setOnboardingDone(true)
            ScanScheduler.enqueue(context)
            // These jobs must not stop when this screen closes. The download waits for Wi-Fi.
            appScope.launch {
                if (s.downloadSuggested) s.suggested?.let { manager.download(it.id, allowMetered = false) }
                manager.ensureBundledMeasured(host)
            }
            local.update { it.copy(finished = true) }
        }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}
