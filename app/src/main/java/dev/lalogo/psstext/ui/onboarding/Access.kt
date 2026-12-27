package dev.lalogo.psstext.ui.onboarding

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.Source
import dev.lalogo.psstext.data.SourceGrant
import dev.lalogo.psstext.ingest.FolderScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Special access and grants that onboarding and Settings both ask for (docs/PLAN.md section 5 and 6.1). */
object Access {
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val RECENT_MS = 30 * DAY_MS
    private const val LISTENER_CLASS = "dev.lalogo.psstext.ingest.WaNotificationListener"

    fun listenerGranted(context: Context): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    fun notificationsGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The detail screen goes direct to the switch of this app. Some phones do not have it: then open the list. */
    fun openListenerSettings(context: Context) {
        val component = ComponentName(context.packageName, LISTENER_CLASS).flattenToString()
        try {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component))
        } catch (e: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    /**
     * Keeps the SAF tree grant across reboots. The first grant starts from now: it must not transcribe the full history. A later selection
     * also reads the last day, because a corrected folder must not lose the files of the hours before (docs/INGEST-FAILURES.md I8, I8b).
     */
    suspend fun grantFolder(context: Context, settings: SettingsRepository, source: Source, uri: Uri): Boolean = try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val now = System.currentTimeMillis()
        val current = settings.current()
        val earlier = current.grants[source.id]?.takeIf { it.treeUri == uri.toString() }?.since ?: now
        settings.setGrant(source.id, SourceGrant(uri.toString(), if (current.onboardingDone) minOf(earlier, now - DAY_MS) else now))
        true
    } catch (e: SecurityException) {
        false
    }

    /** No audio of the last [RECENT_MS] in the folder: the user possibly picked a wrong one (docs/INGEST-FAILURES.md I4b). */
    suspend fun looksWrong(context: Context, settings: SettingsRepository, source: Source, uri: Uri): Boolean =
        newestAudio(context, settings, source, uri) < System.currentTimeMillis() - RECENT_MS

    suspend fun newestAudio(context: Context, settings: SettingsRepository, source: Source, uri: Uri): Long =
        withContext(Dispatchers.IO) { FolderScanner(context, settings).newestAudio(source, uri) }

    suspend fun removeFolder(context: Context, settings: SettingsRepository, source: Source, treeUri: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        settings.setGrant(source.id, null)
    }
}
