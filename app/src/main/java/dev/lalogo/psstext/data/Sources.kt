package dev.lalogo.psstext.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.lalogo.psstext.BuildConfig

/** One source app. The voice notes folder path is defined here only (docs/H0-SPIKE.md item 2). */
data class Source(val id: String, val packageName: String, val folder: String) {
    /** Start location of the SAF folder picker. */
    val initialUri: Uri get() = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:$folder")

    /** Cube ACR does not record to the system folder "Recordings" (docs/INGEST-FAILURES.md I4b). */
    fun startFolder(context: Context): Uri = (Sources.CUBE.firstOrNull { isCalls && it.isInstalled(context) } ?: this).initialUri

    val isCalls: Boolean get() = id == Sources.CALLS_ID

    /** Keep the Int flags: `PackageInfoFlags` needs API 33, and `runCatching` hides that failure as "not installed". */
    fun isInstalled(context: Context): Boolean = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess
}

/** The root document of a granted tree: the file picker opens there, so each source starts in its own folder. */
fun SourceGrant.startUri(): Uri = Uri.parse(treeUri).let { DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it)) }

const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

object Sources {
    val WHATSAPP = Source("wa", "com.whatsapp", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes")
    val BUSINESS = Source("wab", "com.whatsapp.w4b", "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Voice Notes")
    val all = listOf(WHATSAPP, BUSINESS)

    /**
     * Call recordings. Not an app: the user picks the folder of the call recorder (Cube ACR, the phone call recorder). There is no package,
     * no notification and no attribution: the file name gives the contact (docs/INGEST-FAILURES.md, section "Call recordings").
     */
    const val CALLS_ID = "calls"
    val CALLS = Source(CALLS_ID, "", "Recordings")

    /** Only the packages (Google Play, Galaxy Store) and the start folder of the picker. The scan uses [CALLS]. */
    val CUBE = listOf("com.catalinagroup.callrecorder", "com.catalinagroup.callrecorder.sgs").map { Source("cube", it, "Documents/CubeCallRecorder") }

    /** The sources that the folder scan reads. [all] stays the list of messenger apps. */
    val scanned = all + CALLS

    /** Source ID of notes that come from share-in. */
    const val SHARE = "share"

    /** The E2E test package posts notifications in the WhatsApp format (docs/PLAN.md 11.2). Debug builds only. */
    const val TEST_PACKAGE = "dev.lalogo.psstext.test"

    fun byId(id: String): Source? = scanned.firstOrNull { it.id == id }

    fun forNotificationPackage(pkg: String): Source? =
        all.firstOrNull { it.packageName == pkg } ?: WHATSAPP.takeIf { BuildConfig.DEBUG && pkg == TEST_PACKAGE }
}
