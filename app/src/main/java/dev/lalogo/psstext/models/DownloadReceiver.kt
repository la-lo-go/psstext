package dev.lalogo.psstext.models

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Handles the "Download <model>" notification action. The download respects the Wi-Fi setting. */
class DownloadReceiver : BroadcastReceiver(), KoinComponent {
    private val manager: ModelManager by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_MODEL_ID) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                manager.download(id, allowMetered = false)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "dev.lalogo.psstext.action.DOWNLOAD_MODEL"
        const val EXTRA_MODEL_ID = "model_id"

        fun intent(context: Context, modelId: String): Intent =
            Intent(context, DownloadReceiver::class.java).setAction(ACTION).putExtra(EXTRA_MODEL_ID, modelId)
    }
}
