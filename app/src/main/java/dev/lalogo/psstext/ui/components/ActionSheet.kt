package dev.lalogo.psstext.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** One action of an [ActionSheet]. Actions of one [group] share a block. [destructive] actions use the error colors and come last. */
class SheetAction(
    val tag: String,
    val label: String,
    @param:DrawableRes val icon: Int,
    val destructive: Boolean = false,
    val group: Int = 0,
    val onClick: () -> Unit,
)

/**
 * The long-press menu of the app: a bottom sheet with large rounded action rows (Material 3 Expressive).
 * Destructive actions form a separate group at the end, so a slip of the finger does not reach them.
 * Each row closes the sheet before it runs its action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String?, actions: List<SheetAction>, onDismiss: () -> Unit, header: (@Composable () -> Unit)? = null) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.windowTestTags().testTag("action_sheet"),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            header?.invoke()
            title?.let { Text(it, Modifier.padding(start = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge) }
            val (safe, destructive) = actions.partition { !it.destructive }
            (safe.groupBy { it.group }.toSortedMap().values + listOf(destructive)).filter { it.isNotEmpty() }.forEachIndexed { g, group ->
                if (g > 0) Spacer(Modifier.height(8.dp))
                group.forEachIndexed { i, a -> ActionRow(a, first = i == 0, last = i == group.lastIndex, onDismiss) }
            }
        }
    }
}

/** Grouped rows: the outer corners of the group are large, the inner corners small, like an Expressive list. */
@Composable
private fun ActionRow(action: SheetAction, first: Boolean, last: Boolean, onDismiss: () -> Unit) {
    val big = 24.dp
    val small = 6.dp
    val shape = RoundedCornerShape(
        topStart = if (first) big else small, topEnd = if (first) big else small,
        bottomStart = if (last) big else small, bottomEnd = if (last) big else small,
    )
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { onDismiss(); action.onClick() },
        shape = shape,
        color = if (action.destructive) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (action.destructive) colors.onErrorContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth().testTag(action.tag),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(action.icon), null, Modifier.size(24.dp))
            Text(action.label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
