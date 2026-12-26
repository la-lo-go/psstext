package dev.lalogo.psstext

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.Sources
import dev.lalogo.psstext.di.appModule
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.ingest.ScanScheduler
import dev.lalogo.psstext.models.ModelManager
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.retention.Retention
import dev.lalogo.psstext.work.ForegroundCatchUp
import dev.lalogo.psstext.work.TranscribeScheduler
import dev.lalogo.psstext.work.Transcriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
        scope.launch {
            get<SettingsRepository>().settings.map { it.batteryMode }.distinctUntilChanged().collectIndexed { i, mode ->
                TranscribeScheduler.batteryMode = mode
                // The first value is the saved setting, not a change (docs/ENGINE-FAILURES.md Q3).
                if (i > 0) TranscribeScheduler.requeueWaiting(this@PsstextApp)
            }
        }
        // docs/ENGINE-FAILURES.md Q5, Q7, Q8, Q10: crash marker, stale RUNNING notes, and notes with no queued request.
        // The process can start with no Activity (boot, notification listener, WorkManager), so this runs here.
        scope.launch {
            get<Transcriber>().recover()
            if (get<SettingsRepository>().current().onboardingDone) get<ModelManager>().ensureBundledMeasured(get<EngineHost>())
        }
        // docs/RETENTION-FAILURES.md R8, R15: register the daily work again and run once at the start.
        scope.launch {
            get<SettingsRepository>().current().autoDeleteDays.takeIf { it > 0 }?.let {
                Retention.apply(this@PsstextApp, it)
                Retention.runNow(this@PsstextApp)
            }
        }
        // docs/INGEST-FAILURES.md C10, C16: the periodic scan of call recordings exists while a calls folder is granted.
        scope.launch { ScanScheduler.setPeriodic(this@PsstextApp, Sources.CALLS_ID in get<SettingsRepository>().current().grants) }
        // docs/PLAN.md 6.2 step 6: a scan each time the app comes to the front finds notes of missed notifications.
        // docs/CLASSIFY-FAILURES.md K42: Gemini Nano works only in the foreground, so its work runs while the app is on screen.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                ScanScheduler.enqueue(this@PsstextApp)
                get<ForegroundCatchUp>().start()
            }

            override fun onStop(owner: LifecycleOwner) = get<ForegroundCatchUp>().stop()
        })
    }
}
