package dev.lalogo.psstext.ui.settings

import dev.lalogo.psstext.classify.Nano
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.nl.translate.TranslateLanguage
import dev.lalogo.psstext.backup.BackupManager
import dev.lalogo.psstext.backup.RestoreResult
import dev.lalogo.psstext.data.AppSettings
import dev.lalogo.psstext.data.BatteryMode
import dev.lalogo.psstext.data.ColorStyle
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.NotifyText
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.data.ThemeMode
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.CatalogModel
import dev.lalogo.psstext.engine.phoneLanguage
import dev.lalogo.psstext.ingest.ScanScheduler
import dev.lalogo.psstext.retention.Retention
import dev.lalogo.psstext.retention.RetentionPreview
import dev.lalogo.psstext.ui.onboarding.Access
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import java.io.IOException

val settingsModule = module {
    single { BackupManager(androidContext(), get(), get()) }
    viewModelOf(::SettingsViewModel)
}

enum class SettingsMessage {
    EXPORTED, BACKED_UP, RESTORED, DELETED_ALL, WRITE_FAILED, FOLDER_REFUSED, FOLDER_LOOKS_WRONG,
    RESTORE_FORMAT, RESTORE_VERSION, RESTORE_INVALID, RESTORE_DATA, RESTORE_IO,
}

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val models: List<CatalogModel> = emptyList(),
    val languages: List<String> = emptyList(),
    val targets: List<String> = emptyList(),
    val sources: List<Source> = emptyList(),
    val listenerGranted: Boolean = false,
    val canLock: Boolean = false,
    val busy: Boolean = false,
    val message: SettingsMessage? = null,
    /** Source ID to the time of the newest audio in its folder, 0 for none (docs/INGEST-FAILURES.md I4b). */
    val newestAudio: Map<String, Long> = emptyMap(),
    val pendingDelete: PendingDelete? = null,
    /** The phone has AICore: the Gemini Nano switches show (docs/CLASSIFY-FAILURES.md K41). */
    val nanoSupported: Boolean = false,
)

/** The rule "Delete old notes" waits for a confirmation, with what it would change now (docs/RETENTION-FAILURES.md R6). */
data class PendingDelete(val days: Int, val preview: RetentionPreview)

sealed interface SettingsAction {
    /** Changes of one stored setting. */
    sealed interface Pref : SettingsAction
    data class SetDefaultModel(val id: String) : Pref
    data class SetLanguage(val code: String?) : Pref
    data class SetTarget(val code: String?) : Pref
    data class SetBattery(val mode: BatteryMode) : Pref
    data class SetWifiOnly(val on: Boolean) : Pref
    data class SetAppLock(val on: Boolean) : Pref
    data class SetNotifyText(val mode: NotifyText) : Pref
    data class SetNanoCheck(val on: Boolean) : Pref
    data class SetNanoSummary(val on: Boolean) : Pref

    /** Theme mode and colors. */
    sealed interface Look : Pref
    data class SetTheme(val mode: ThemeMode) : Look
    data class SetDynamicColor(val on: Boolean) : Look
    data class SetAccent(val argb: Long?) : Look
    data class SetColorStyle(val style: ColorStyle) : Look
    data class SetAmoled(val on: Boolean) : Look

    /** Access, files, and screen events. */
    sealed interface Data : SettingsAction
    data class FolderPicked(val source: Source, val uri: Uri) : Data
    data class RemoveFolder(val source: Source) : Data
    data class Export(val uri: Uri) : Data
    data class Backup(val uri: Uri) : Data
    data class Restore(val uri: Uri) : Data
    data object DeleteAll : Data
    data object Refresh : Data
    data object MessageShown : Data
    data class AskAutoDelete(val days: Int) : Data
    data object ConfirmAutoDelete : Data
    data object CancelAutoDelete : Data
}

private data class LocalState(
    val listenerGranted: Boolean = false,
    val canLock: Boolean = false,
    val busy: Boolean = false,
    val message: SettingsMessage? = null,
    val newestAudio: Map<String, Long> = emptyMap(),
    val pendingDelete: PendingDelete? = null,
    val nanoSupported: Boolean = false,
)

class SettingsViewModel(
    private val context: Context,
    private val settings: SettingsRepository,
    private val backup: BackupManager,
    private val repo: NoteRepository,
    catalog: Catalog,
    private val db: AppDatabase,
    nano: Nano,
) : ViewModel() {
    private val local = MutableStateFlow(LocalState())

    init {
        viewModelScope.launch { val supported = nano.supported(); local.update { it.copy(nanoSupported = supported) } }
    }
    // Languages of the bundled model and the phone language come first: they are the likely choices.
    private val preferred = catalog.models.filter { it.bundled }.flatMap { it.languages }.toSet() + phoneLanguage()
    private val languages = catalog.models.flatMap { it.languages }.distinct().sortedWith(compareBy({ it !in preferred }, ::languageName))
    private val targets = TranslateLanguage.getAllLanguages().sortedWith(compareBy({ it !in preferred }, ::languageName))

    val state: StateFlow<SettingsUiState> = combine(local, settings.settings, db.models().observe()) { l, s, installed ->
        val ids = installed.map { it.modelId }.toSet()
        SettingsUiState(
            settings = s,
            models = catalog.models.filter { it.bundled || it.id in ids },
            languages = languages,
            targets = targets,
            sources = Sources.all.filter { it == Sources.WHATSAPP || it.id in s.grants || it.isInstalled(context) },
            listenerGranted = l.listenerGranted,
            canLock = l.canLock,
            busy = l.busy,
            message = l.message,
            newestAudio = l.newestAudio,
            pendingDelete = l.pendingDelete,
            nanoSupported = l.nanoSupported,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), SettingsUiState())

    fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.Pref -> viewModelScope.launch { pref(action) }
            is SettingsAction.Data -> data(action)
        }
    }

    private suspend fun pref(action: SettingsAction.Pref) {
        when (action) {
            is SettingsAction.SetDefaultModel -> settings.setDefaultModel(action.id)
            is SettingsAction.SetLanguage -> settings.setGlobalLanguage(action.code)
            is SettingsAction.SetTarget -> settings.setTranslateTarget(action.code)
            is SettingsAction.SetBattery -> settings.setBatteryMode(action.mode)
            is SettingsAction.SetWifiOnly -> settings.setWifiOnly(action.on)
            // The lock needs a biometric or a screen lock on the phone. Turning it off is always possible.
            is SettingsAction.SetAppLock -> if (!action.on || canLock()) settings.setAppLock(action.on)
            is SettingsAction.SetNotifyText -> settings.setNotifyText(action.mode)
            is SettingsAction.SetNanoCheck -> settings.setNanoCheck(action.on)
            is SettingsAction.SetNanoSummary -> settings.setNanoSummary(action.on)
            is SettingsAction.Look -> look(action)
        }
    }

    private suspend fun look(action: SettingsAction.Look) {
        when (action) {
            is SettingsAction.SetTheme -> settings.setTheme(action.mode)
            is SettingsAction.SetDynamicColor -> settings.setDynamicColor(action.on)
            is SettingsAction.SetAccent -> settings.setAccent(action.argb)
            is SettingsAction.SetColorStyle -> settings.setColorStyle(action.style)
            is SettingsAction.SetAmoled -> settings.setAmoled(action.on)
        }
    }

    private fun data(action: SettingsAction.Data) {
        when (action) {
            is SettingsAction.FolderPicked -> viewModelScope.launch { pickFolder(action.source, action.uri) }
            is SettingsAction.RemoveFolder -> viewModelScope.launch {
                settings.current().grants[action.source.id]?.let { Access.removeFolder(context, settings, action.source, it.treeUri) }
                syncCallScan(action.source, false)
            }
            is SettingsAction.Export -> runFile(SettingsMessage.EXPORTED) { backup.export(action.uri) }
            is SettingsAction.Backup -> runFile(SettingsMessage.BACKED_UP) { backup.backup(action.uri) }
            is SettingsAction.Restore -> restore(action.uri)
            SettingsAction.DeleteAll -> viewModelScope.launch {
                local.update { it.copy(busy = true) }
                repo.deleteAll()
                local.update { it.copy(busy = false, message = SettingsMessage.DELETED_ALL) }
            }
            SettingsAction.Refresh -> {
                local.update { it.copy(listenerGranted = Access.listenerGranted(context), canLock = canLock()) }
                viewModelScope.launch { readNewestAudio() }
            }
            SettingsAction.MessageShown -> local.update { it.copy(message = null) }
            is SettingsAction.AskAutoDelete -> viewModelScope.launch { askAutoDelete(action.days) }
            SettingsAction.ConfirmAutoDelete -> viewModelScope.launch { local.value.pendingDelete?.let { applyAutoDelete(it.days) } }
            SettingsAction.CancelAutoDelete -> local.update { it.copy(pendingDelete = null) }
        }
    }

    /** A change that would move notes needs a confirmation. Off, and a rule with nothing to change now, apply at once (R6). */
    private suspend fun askAutoDelete(days: Int) {
        val preview = if (days > 0) Retention.preview(db, days, System.currentTimeMillis()) else null
        if (preview == null || preview.isEmpty) applyAutoDelete(days) else local.update { it.copy(pendingDelete = PendingDelete(days, preview)) }
    }

    private suspend fun applyAutoDelete(days: Int) {
        settings.setAutoDeleteDays(days)
        Retention.apply(context, days)
        if (days > 0) Retention.runNow(context)
        local.update { it.copy(pendingDelete = null) }
    }

    private fun syncCallScan(source: Source, on: Boolean) {
        if (source.isCalls) ScanScheduler.setPeriodic(context, on)
    }

    /** A new folder replaces the old grant. Release the old permission: the system keeps a limited number of them. */
    private suspend fun pickFolder(source: Source, uri: Uri) {
        val old = settings.current().grants[source.id]?.treeUri
        if (!Access.grantFolder(context, settings, source, uri)) {
            local.update { it.copy(message = SettingsMessage.FOLDER_REFUSED) }
            return
        }
        if (old != null && old != uri.toString()) runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        syncCallScan(source, true)
        ScanScheduler.enqueue(context)
        readNewestAudio()
        if (Access.looksWrong(context, settings, source, uri)) local.update { it.copy(message = SettingsMessage.FOLDER_LOOKS_WRONG) }
    }

    private suspend fun readNewestAudio() {
        val newest = settings.current().grants.mapNotNull { (id, grant) -> Sources.byId(id)?.let { id to Access.newestAudio(context, settings, it, Uri.parse(grant.treeUri)) } }.toMap()
        local.update { it.copy(newestAudio = newest) }
    }

    /** docs/BACKUP-FAILURES.md B2, B3: a failed write shows one message. */
    private fun runFile(success: SettingsMessage, block: suspend () -> Unit) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            val message = try {
                block()
                success
            } catch (e: IOException) {
                SettingsMessage.WRITE_FAILED
            } catch (e: SecurityException) {
                SettingsMessage.WRITE_FAILED
            } catch (e: IllegalArgumentException) {
                SettingsMessage.WRITE_FAILED
            }
            local.update { it.copy(busy = false, message = message) }
        }
    }

    private fun restore(uri: Uri) {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            val message = restoreMessage(backup.restore(uri))
            local.update { it.copy(busy = false, message = message) }
        }
    }

    private fun canLock(): Boolean = context.getSystemService(BiometricManager::class.java)
        ?.canAuthenticate(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    private companion object {
        const val STOP_MS = 5_000L
    }
}

private fun restoreMessage(result: RestoreResult): SettingsMessage = when (result) {
    is RestoreResult.Ok -> SettingsMessage.RESTORED
    is RestoreResult.Error -> when (result.code) {
        "format" -> SettingsMessage.RESTORE_FORMAT
        "version" -> SettingsMessage.RESTORE_VERSION
        "data" -> SettingsMessage.RESTORE_DATA
        "io" -> SettingsMessage.RESTORE_IO
        else -> SettingsMessage.RESTORE_INVALID
    }
}
