package dev.lalogo.psstext.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import dev.lalogo.psstext.BuildConfig

/** One source app. The voice notes folder path is defined here only (docs/H0-SPIKE.md item 2). */
data class Source(val id: String, val packageName: String, val folder: String) {
    /** Start location of the SAF folder picker. */
    val initialUri: Uri get() = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:$folder")

    fun isInstalled(context: Context): Boolean = runCatching { context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)) }.isSuccess
}

const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

object Sources {
    val WHATSAPP = Source("wa", "com.whatsapp", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes")
    val BUSINESS = Source("wab", "com.whatsapp.w4b", "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Voice Notes")
    val all = listOf(WHATSAPP, BUSINESS)

    /** Source ID of notes that come from share-in. */
    const val SHARE = "share"

    /** The E2E test package posts notifications in the WhatsApp format (docs/PLAN.md 11.2). Debug builds only. */
    const val TEST_PACKAGE = "dev.lalogo.psstext.test"

    fun byId(id: String): Source? = all.firstOrNull { it.id == id }

    fun forNotificationPackage(pkg: String): Source? =
        all.firstOrNull { it.packageName == pkg } ?: WHATSAPP.takeIf { BuildConfig.DEBUG && pkg == TEST_PACKAGE }
}
