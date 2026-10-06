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

/** Special access and grants that onboarding and Settings both ask for (docs/PLAN.md section 5 and 6.1). */
object Access {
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

    /** Keeps the SAF tree grant across reboots. The scan starts from now: the first grant must not transcribe the full history. */
    suspend fun grantFolder(context: Context, settings: SettingsRepository, source: Source, uri: Uri): Boolean = try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        settings.setGrant(source.id, SourceGrant(uri.toString(), System.currentTimeMillis()))
        true
    } catch (e: SecurityException) {
        false
    }

    suspend fun removeFolder(context: Context, settings: SettingsRepository, source: Source, treeUri: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        settings.setGrant(source.id, null)
    }
}
