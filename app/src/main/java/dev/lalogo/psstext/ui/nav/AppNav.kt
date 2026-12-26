package dev.lalogo.psstext.ui.nav

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldDefaults
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.layout.calculateThreePaneScaffoldValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.lalogo.psstext.ui.chat.ChatScreen
import dev.lalogo.psstext.ui.home.HomeScreen
import dev.lalogo.psstext.ui.lists.ArchiveScreen
import dev.lalogo.psstext.ui.lists.TagsScreen
import dev.lalogo.psstext.ui.lists.TrashScreen
import dev.lalogo.psstext.ui.models.ModelsScreen
import dev.lalogo.psstext.ui.onboarding.OnboardingScreen
import dev.lalogo.psstext.ui.settings.LicensesScreen
import dev.lalogo.psstext.ui.settings.SettingsScreen
import dev.lalogo.psstext.ui.stats.StatsScreen

/** Navigation 3 is the single source of truth. Home and Chat share one list-detail scaffold, so large windows show both. */
@Composable
fun AppNav(backStack: NavBackStack<NavKey>) {
    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    fun go(d: AppDestination) { backStack.add(d) }
    fun openChat(chatId: Long?, replace: Boolean) {
        if (replace && backStack.lastOrNull() is AppDestination.Chat) backStack[backStack.lastIndex] = AppDestination.Chat(chatId) else go(AppDestination.Chat(chatId))
    }
    NavDisplay(
        backStack = backStack,
        onBack = { back() },
        entryProvider = entryProvider {
            entry<AppDestination.Onboarding> {
                OnboardingScreen(onDone = { backStack.clear(); backStack.add(AppDestination.Home()) })
            }
            entry<AppDestination.Home> { d ->
                ListDetail(selected = null, query = d.query, onOpenChat = { openChat(it, false) }, onNavigate = ::go, onBack = ::back)
            }
            entry<AppDestination.Chat> { d ->
                ListDetail(selected = d, query = null, onOpenChat = { openChat(it, true) }, onNavigate = ::go, onBack = ::back)
            }
            entry<AppDestination.Models> { ModelsScreen(onBack = ::back) }
            entry<AppDestination.Settings> { SettingsScreen(onBack = ::back, onNavigate = ::go) }
            entry<AppDestination.Stats> { StatsScreen(onBack = ::back) }
            entry<AppDestination.Tags> { TagsScreen(onBack = ::back, onSearchTag = { go(AppDestination.Home("tag:$it")) }) }
            entry<AppDestination.Archive> { ArchiveScreen(onBack = ::back, onOpenChat = { go(AppDestination.Chat(it)) }) }
            entry<AppDestination.Trash> { TrashScreen(onBack = ::back) }
            entry<AppDestination.Licenses> { LicensesScreen(onBack = ::back) }
        },
    )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun ListDetail(
    selected: AppDestination.Chat?,
    query: String?,
    onOpenChat: (Long?) -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onBack: () -> Unit,
) {
    val directive = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(currentWindowAdaptiveInfoV2())
    val history = remember(selected) {
        buildList {
            add(ThreePaneScaffoldDestinationItem<AppDestination.Chat>(ThreePaneScaffoldRole.Secondary))
            selected?.let { add(ThreePaneScaffoldDestinationItem(ThreePaneScaffoldRole.Primary, it)) }
        }
    }
    val value = calculateThreePaneScaffoldValue(directive.maxHorizontalPartitions, ListDetailPaneScaffoldDefaults.adaptStrategies(), history)
    val twoPanes = value[ThreePaneScaffoldRole.Primary] == PaneAdaptedValue.Expanded && value[ThreePaneScaffoldRole.Secondary] == PaneAdaptedValue.Expanded
    ListDetailPaneScaffold(
        directive = directive,
        value = value,
        // In landscape the navigation bar or the camera is at a side. Here, because only the outer sides of the two panes need the space.
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        listPane = { HomeScreen(initialQuery = query, selectedChatId = selected?.chatId, hasSelection = selected != null, onOpenChat = onOpenChat, onNavigate = onNavigate) },
        detailPane = { selected?.let { ChatScreen(chatId = it.chatId, focusNoteId = it.noteId, showBack = !twoPanes, onBack = onBack) } },
    )
}
