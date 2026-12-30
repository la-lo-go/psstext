package dev.lalogo.psstext.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.db.NoteStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Collapsed Expressive search bar. The text lives in a TextFieldState; the screen owns the query String.
 * Only an outside change (a removed chip, a tag link) rewrites the field. A compare with the last emitted value,
 * not with the field text, keeps fast typing from losing letters while the screen state catches up.
 * Back clears the search and the focus before it leaves the screen. [openedWith] is the query of a link (a tag): back
 * returns to the screen of the link while the user does not touch the search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PsstextSearchBar(query: String, onQueryChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, openedWith: String? = null) {
    val field = rememberTextFieldState(query)
    val focus = LocalFocusManager.current
    val change by rememberUpdatedState(onQueryChange)
    var emitted by remember { mutableStateOf(query) }
    var focused by remember { mutableStateOf(false) }
    // With a hardware keyboard the system gives the cleared focus back to the field. There, focus alone must not hold back.
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
    BackHandler(enabled = (focused && touch) || (query.isNotEmpty() && query != openedWith)) {
        field.clearText()
        focus.clearFocus()
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect {
            emitted = it
            change(it)
        }
    }
    LaunchedEffect(query) {
        if (query != emitted) {
            emitted = query
            field.setTextAndPlaceCursorAtEnd(query)
        }
    }
    val clear: (@Composable () -> Unit)? = if (query.isEmpty()) null else {
        { IconButton(onClick = { field.clearText() }, Modifier.testTag("search_clear")) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_clear)) } }
    }
    // A plain text field. The M3 SearchBar expands to a full-screen state with no content here, and the keyboard did not open.
    TextField(
        state = field,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag("search_field"),
        lineLimits = TextFieldLineLimits.SingleLine,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = clear,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { focus.clearFocus() },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
        ),
    )
}

/** Small indeterminate indicator for a running transcription or a short wait. Pass a size first to override 24 dp. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SmallLoadingIndicator(modifier: Modifier = Modifier) {
    LoadingIndicator(modifier.size(24.dp))
}

private val statusLabels = mapOf(
    NoteStatus.QUEUED to R.string.chat_status_queued,
    NoteStatus.RUNNING to R.string.chat_status_running,
    NoteStatus.DONE to R.string.chat_status_done,
    NoteStatus.FAILED to R.string.chat_status_failed,
    NoteStatus.NEEDS_MODEL to R.string.chat_status_needs_model,
    NoteStatus.SKIPPED to R.string.chat_status_skipped,
)

private val statusIcons = mapOf(
    NoteStatus.QUEUED to R.drawable.ic_hourglass_empty,
    NoteStatus.DONE to R.drawable.ic_check_circle,
    NoteStatus.FAILED to R.drawable.ic_error,
    NoteStatus.NEEDS_MODEL to R.drawable.ic_download,
    NoteStatus.SKIPPED to R.drawable.ic_cancel,
)

@StringRes
fun statusLabel(status: NoteStatus): Int = statusLabels.getValue(status)

@Composable
fun statusColor(status: NoteStatus): Color = when (status) {
    NoteStatus.FAILED -> MaterialTheme.colorScheme.error
    NoteStatus.NEEDS_MODEL -> MaterialTheme.colorScheme.tertiary
    NoteStatus.RUNNING, NoteStatus.DONE -> MaterialTheme.colorScheme.primary
    NoteStatus.QUEUED, NoteStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Status shows an icon (or the loading indicator) and a text label together with the color. */
@Composable
fun NoteStatusChip(status: NoteStatus, modifier: Modifier = Modifier) {
    val color = statusColor(status)
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val icon = statusIcons[status]
        if (icon == null) SmallLoadingIndicator(Modifier.size(16.dp)) else Icon(painterResource(icon), null, Modifier.size(16.dp), tint = color)
        Text(stringResource(statusLabel(status)), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** The WhatsApp avatar file when it can be read, else the first letter of the title (or a group icon). */
@Composable
fun ChatAvatar(title: String, avatarPath: String?, modifier: Modifier = Modifier, isGroup: Boolean = false, size: Dp = 40.dp) {
    val bitmap by produceState<ImageBitmap?>(null, avatarPath) {
        value = avatarPath?.let { withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } }
    }
    val shape = modifier.size(size).clip(CircleShape)
    bitmap?.let {
        Image(it, null, shape, contentScale = ContentScale.Crop)
        return
    }
    Box(shape.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        val initial = title.trim().firstOrNull()?.uppercase()
        if (isGroup || initial == null) {
            Icon(painterResource(if (isGroup) R.drawable.ic_group else R.drawable.ic_person), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        } else {
            Text(initial, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
fun EmptyState(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun highlightStyle(): SpanStyle = SpanStyle(background = MaterialTheme.colorScheme.primaryContainer, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)

/** [ranges] must lie inside [text] and must not overlap. */
fun highlighted(text: String, ranges: List<IntRange>, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    ranges.filter { it.first >= 0 && it.last < text.length }.forEach { addStyle(style, it.first, it.last + 1) }
}

/** Starts the text near the first hit, so a hit deep in a long note stays visible in a few lines. */
fun snippet(text: String, ranges: List<IntRange>, lead: Int = 40): Pair<String, List<IntRange>> {
    val first = ranges.minOfOrNull { it.first } ?: return text to ranges
    if (first <= lead * 2) return text to ranges
    val cut = text.indexOf(' ', first - lead).takeIf { it in 0 until first }?.plus(1) ?: (first - lead)
    // The "…" prefix takes one character.
    val shift = cut - 1
    return "…" + text.substring(cut) to ranges.map { (it.first - shift)..(it.last - shift) }
}

fun shortTime(context: Context, at: Long): String = DateUtils.formatDateTime(
    context,
    at,
    if (DateUtils.isToday(at)) DateUtils.FORMAT_SHOW_TIME else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
)

fun fullTime(context: Context, at: Long): String =
    DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

fun duration(ms: Long): String = (ms / 1000).let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) }

fun languageName(code: String): String = Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifBlank { code }

/** Sheets and dialogs are separate windows: the root flag of MainActivity does not reach them, so E2E tests need it again. */
fun Modifier.windowTestTags(): Modifier = semantics { testTagsAsResourceId = true }

/** Every snackbar action in this app is an undo. The tag lets E2E tests find it. */
@Composable
fun PsstextSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data ->
        val action: (@Composable () -> Unit)? = data.visuals.actionLabel?.let { label ->
            {
                PsstextTextButton(
                    onClick = data::performAction,
                    modifier = Modifier.testTag("snackbar_undo"),
                    colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                ) { Text(label) }
            }
        }
        Snackbar(modifier = Modifier.padding(12.dp), action = action) { Text(data.visuals.message) }
    }
}
