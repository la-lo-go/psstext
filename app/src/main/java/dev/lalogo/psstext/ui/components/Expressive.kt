package dev.lalogo.psstext.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R

/*
 * Expressive wrappers. The shape-morph and grouped-menu calls of material3 1.5.0-alpha27 stay in this file,
 * so a change of the alpha API touches one place.
 */

/** Filled button for the main action of a screen or card. The corners morph to a square on press. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PsstextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) = Button(onClick, ButtonDefaults.shapes(), modifier, enabled, colors, content = content)

/** Tonal button for a secondary action. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PsstextTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    FilledTonalButton(onClick, ButtonDefaults.shapes(), modifier, enabled, content = content)

/** Text button for dialogs, rows and top bars. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PsstextTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) = TextButton(onClick, ButtonDefaults.shapes(), modifier, enabled, colors, content = content)

private val DialogShape = RoundedCornerShape(28.dp)

/**
 * A yes or no question. A [destructive] dialog shows [icon] on top in the error color and a filled error button.
 * Cancel has no tag: E2E tests close a dialog with the system back.
 */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    confirmTag: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int? = null,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val iconSlot: (@Composable () -> Unit)? = icon?.let { res -> { Icon(painterResource(res), null) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowTestTags(),
        shape = DialogShape,
        icon = iconSlot,
        iconContentColor = if (destructive) colors.error else colors.secondary,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            if (destructive) {
                PsstextButton(
                    onClick = onConfirm,
                    modifier = Modifier.testTag(confirmTag),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                ) { Text(confirmLabel) }
            } else {
                PsstextTextButton(onClick = onConfirm, modifier = Modifier.testTag(confirmTag)) { Text(confirmLabel) }
            }
        },
        dismissButton = { PsstextTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Dialog frame with the app shape for dialogs that hold a form or a list. */
@Composable
fun PsstextDialog(
    onDismiss: () -> Unit,
    title: String,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: @Composable () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = confirmButton,
    modifier = Modifier.windowTestTags(),
    dismissButton = dismissButton,
    title = { Text(title) },
    text = text,
    shape = DialogShape,
)

/**
 * Expressive menu: each group is a separate rounded container, with leading icons and a gap between groups.
 * Each item closes the menu before it runs its action.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupedMenu(expanded: Boolean, onDismiss: () -> Unit, groups: List<List<SheetAction>>) {
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss, modifier = Modifier.windowTestTags()) {
        groups.forEachIndexed { g, items ->
            if (g > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(g, groups.size)) {
                items.forEachIndexed { i, a -> GroupedMenuItem(a, MenuDefaults.itemShape(i, items.size).shape, onDismiss) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupedMenuItem(action: SheetAction, shape: Shape, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        onClick = { onDismiss(); action.onClick() },
        text = { Text(action.label) },
        shape = shape,
        modifier = Modifier.testTag(action.tag),
        leadingIcon = { Icon(painterResource(action.icon), null) },
        colors = if (action.destructive) MenuDefaults.itemColors(textColor = colors.error, leadingIconColor = colors.error) else MenuDefaults.itemColors(),
    )
}
