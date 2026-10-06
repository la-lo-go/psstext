package dev.lalogo.psstext.ui

import dev.lalogo.psstext.ui.chat.chatModule
import dev.lalogo.psstext.ui.home.homeModule
import dev.lalogo.psstext.ui.lists.listsModule
import dev.lalogo.psstext.ui.models.modelsModule
import dev.lalogo.psstext.ui.onboarding.onboardingModule
import dev.lalogo.psstext.ui.settings.settingsModule
import dev.lalogo.psstext.ui.stats.statsModule
import org.koin.dsl.module

/** Each screen area owns its ViewModel bindings. */
val uiModule = module {
    includes(homeModule, chatModule, listsModule, modelsModule, onboardingModule, settingsModule, statsModule)
}
