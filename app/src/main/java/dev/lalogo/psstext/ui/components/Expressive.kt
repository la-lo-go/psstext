package dev.lalogo.psstext.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.offset
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/**
 * Floating "+" button. The [label] is the content description and the long-press tooltip: the icon alone does not say
 * what it adds. The node carries the label itself, because the merged text is not exposed on every API level (E2E-A11Y).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFab(label: String, tag: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FloatingActionButton(onClick = onClick, modifier = Modifier.testTag(tag).semantics { contentDescription = label }) {
            Icon(painterResource(R.drawable.ic_add), null)
        }
    }
}

/**
 * Play and pause of a voice note: a filled toggle whose shape morphs from a circle (paused) to a rounded square
 * (playing), so the state shows in the shape as well as in the icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayToggle(playing: Boolean, enabled: Boolean, description: String, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    FilledIconToggleButton(
        checked = playing,
        onCheckedChange = { onToggle() },
        modifier = modifier.size(IconButtonDefaults.smallContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
        enabled = enabled,
        shapes = IconButtonDefaults.toggleableShapes(),
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow), description)
    }
}

/**
 * A thin seek bar with a narrow thumb and no stop dot at the end. The Slider keeps half a thumb free at each end of the
 * track. The bar is that much wider on each side, so the track ends line up with the edges of the box it gets.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SeekSlider(value: Float, valueRange: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.layout { measurable, constraints ->
            val bleed = (SEEK_THUMB_WIDTH / 2).roundToPx()
            val placeable = measurable.measure(constraints.offset(horizontal = 2 * bleed))
            layout(placeable.width - 2 * bleed, placeable.height) { placeable.place(-bleed, 0) }
        },
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interaction,
        thumb = { SliderDefaults.Thumb(interaction, thumbSize = DpSize(SEEK_THUMB_WIDTH, 20.dp)) },
        track = { SliderDefaults.Track(it, Modifier.height(6.dp), drawStopIndicator = null, thumbTrackGapSize = 3.dp) },
        valueRange = valueRange,
    )
}

private val SEEK_THUMB_WIDTH = 4.dp

/** Fast standard resize for content that opens and closes in place, such as a long transcript. */
fun Modifier.quickResize(): Modifier = animateContentSize(MotionScheme.standard().fastSpatialSpec())
