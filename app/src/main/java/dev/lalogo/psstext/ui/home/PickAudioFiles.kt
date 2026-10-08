package dev.lalogo.psstext.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContract

/** The multi-file audio picker of the system. The input is the folder where it opens, or null for the last place of the system. */
class PickAudioFiles : ActivityResultContract<Uri?, List<Uri>>() {
    override fun createIntent(context: Context, input: Uri?): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "application/ogg"))
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        .apply { input?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) } }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != android.app.Activity.RESULT_OK || intent == null) return emptyList()
        val clip = intent.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } }.orEmpty()
        return clip.ifEmpty { listOfNotNull(intent.data) }
    }
}
