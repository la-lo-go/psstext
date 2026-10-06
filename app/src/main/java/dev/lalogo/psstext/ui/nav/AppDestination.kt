package dev.lalogo.psstext.ui.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Typed Navigation 3 keys. A null chat ID means the notes with no chat. */
@Serializable
sealed interface AppDestination : NavKey {
    @Serializable data object Onboarding : AppDestination
    @Serializable data class Home(val query: String? = null) : AppDestination
    @Serializable data class Chat(val chatId: Long?, val noteId: Long? = null) : AppDestination
    @Serializable data object Models : AppDestination
    @Serializable data object Settings : AppDestination
    @Serializable data object Stats : AppDestination
    @Serializable data object Tags : AppDestination
    @Serializable data object Archive : AppDestination
    @Serializable data object Trash : AppDestination
    @Serializable data object Licenses : AppDestination
}
