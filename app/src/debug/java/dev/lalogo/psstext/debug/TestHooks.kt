package dev.lalogo.psstext.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.retention.Retention
import org.koin.core.context.GlobalContext

/**
 * Debug only. The E2E harness changes the database like the passing of time would: it ages a note, or runs a worker now.
 * `am broadcast -n dev.lalogo.psstext/.debug.TestHooks -a dev.lalogo.psstext.debug.SQL --es sql "<statement>"`
 * `am broadcast -n dev.lalogo.psstext/.debug.TestHooks -a dev.lalogo.psstext.debug.RETENTION`
 */
class TestHooks : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SQL -> intent.getStringExtra("sql")?.let { GlobalContext.get().get<AppDatabase>().openHelper.writableDatabase.execSQL(it) }
            RETENTION -> Retention.runNow(context)
        }
    }

    companion object {
        const val SQL = "dev.lalogo.psstext.debug.SQL"
        const val RETENTION = "dev.lalogo.psstext.debug.RETENTION"
    }
}
