package dev.lalogo.psstext.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import dev.lalogo.psstext.R
import java.util.Locale

/** Top bar with Back for the screens that open from the Home menu (Models, Settings, Statistics, Tags, Archive, Trash, Licenses). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    large: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    // A long screen of groups (Settings) gets the large title that collapses on scroll.
    val scroll = if (large) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else TopAppBarDefaults.pinnedScrollBehavior()
    val back: @Composable () -> Unit = {
        IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (large) {
                LargeTopAppBar(title = { Text(title) }, navigationIcon = back, actions = actions, scrollBehavior = scroll)
            } else {
                TopAppBar(title = { Text(title) }, navigationIcon = back, actions = actions, scrollBehavior = scroll)
            }
        },
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        content = content,
    )
}

/** A dialog is a separate window: the root testTagsAsResourceId of MainActivity does not reach it. UI Automator needs it. */
val DialogTags: Modifier = Modifier.semantics { testTagsAsResourceId = true }

/** Language name in the UI language, for example "Spanish" or "Español". */
fun languageName(code: String): String {
    val ui = Locale.getDefault()
    return Locale.forLanguageTag(code).getDisplayLanguage(ui).ifBlank { code }.replaceFirstChar { it.titlecase(ui) }
}
