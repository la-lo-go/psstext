package dev.lalogo.psstext.di

import dev.lalogo.psstext.work.ForegroundCatchUp
import dev.lalogo.psstext.classify.Nano
import dev.lalogo.psstext.classify.Categorizer
import dev.lalogo.psstext.data.NoteRepository
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.data.db.AppDatabase
import dev.lalogo.psstext.engine.Catalog
import dev.lalogo.psstext.engine.EngineHost
import dev.lalogo.psstext.engine.SpeakerSeparator
import dev.lalogo.psstext.models.ModelManager
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.search.SearchEngine
import dev.lalogo.psstext.search.Vocabulary
import dev.lalogo.psstext.summary.Summarizer
import dev.lalogo.psstext.translate.Translator
import dev.lalogo.psstext.ui.uiModule
import dev.lalogo.psstext.work.CrashGuard
import dev.lalogo.psstext.work.Transcriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val appModule = module {
    // The application scope. Work tied to no screen runs here (no GlobalScope).
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    single { AppDatabase.build(androidContext()) }
    single { SettingsRepository(androidContext()) }
    single { Catalog(androidContext()) }
    single { EngineHost(androidContext(), get()) }
    single { Translator() }
    single { Summarizer(androidContext()) }
    single { Nano() }
    single { Notifier(androidContext(), get(), get(), get()) }
    single { Vocabulary(get<AppDatabase>().vocab()) }
    single { CrashGuard(androidContext()) }
    single { SpeakerSeparator(androidContext(), get()) }
    single { Categorizer(androidContext(), get(), get(), get()) }
    single { Transcriber(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { SearchEngine(get()) }
    single { ForegroundCatchUp(get(), get(), get(), get(), get(), get()) }
    single { ModelManager(androidContext(), get(), get(), get()) }
    single { NoteRepository(androidContext(), get(), get()) }
    includes(uiModule)
}
