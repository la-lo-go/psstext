package dev.lalogo.psstext

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.data.db.NoteStatus
import dev.lalogo.psstext.di.appModule
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.ingest.ScanScheduler
import dev.lalogo.psstext.models.ModelManager
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.work.CrashGuard
import dev.lalogo.psstext.work.CrashPhase
import dev.lalogo.psstext.work.TranscribeScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class PsstextApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@PsstextApp)
            modules(appModule)
        }
        get<Notifier>().createChannels()
        val scope = get<CoroutineScope>()
        val db = get<AppDatabase>()
        scope.launch { get<SettingsRepository>().settings.collect { TranscribeScheduler.batteryMode = it.batteryMode } }
        scope.launch {
            // docs/ENGINE-FAILURES.md E2 and E13: mark the note that crashed the engine, then resume the other pending notes.
            val guard = get<CrashGuard>()
            guard.consume()?.let { crash ->
                Log.w("Psstext", "native crash in the last process: $crash")
                // An engine crash fails the note. A translation crash keeps the saved transcript and turns translation off (T5).
                if (crash.phase == CrashPhase.ENGINE) db.notes().setStatus(crash.noteId, NoteStatus.FAILED, "engine_crash") else guard.translationDisabled = true
            }
            db.notes().pendingIds().forEach { TranscribeScheduler.enqueue(this@PsstextApp, it, expedited = false) }
            if (get<SettingsRepository>().current().onboardingDone) get<ModelManager>().ensureBundledMeasured(get<EngineHost>())
        }
        // docs/PLAN.md 6.2 step 6: a scan each time the app comes to the front finds notes of missed notifications.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = ScanScheduler.enqueue(this@PsstextApp)
        })
    }
}
