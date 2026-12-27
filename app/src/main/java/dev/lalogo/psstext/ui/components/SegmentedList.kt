package dev.lalogo.psstext.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R

/*
 * Expressive segmented lists (material3 1.5.0-alpha27). A group is a column of separate rounded rows with a small gap:
 * the outer corners are large, the inner corners small. The alpha calls stay in this file.
 */

/** Position of a row in its group. The shape of the row depends on it. */
data class Segment(val index: Int, val count: Int)

/** Settings are repeated, utilitarian surfaces: they use the standard motion scheme, not the expressive springs (docs/PLAN.md design rules). */
private val settingsMotion = MotionScheme.standard()

/** A titled group of rows. Each row gets its [Segment]. Rows that come and go animate the group height. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedGroup(title: String?, rows: List<@Composable (Segment) -> Unit>, modifier: Modifier = Modifier) {
    Column(modifier.animateContentSize(settingsMotion.defaultSpatialSpec())) {
        title?.let {
            Text(
                it,
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            rows.forEachIndexed { i, row -> row(Segment(i, rows.size)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun segmentShapes(segment: Segment) = ListItemDefaults.segmentedShapes(segment.index, segment.count).let {
    // The default selected shape is fully round. A checked switch row is not a selection: it keeps its place in the group.
    it.copy(selectedShape = it.shape)
}

/**
 * Rows sit on surfaceContainer so the group reads as one block on the page. A checked switch row keeps the same
 * container: the switch already shows the state, and a tinted row looks like a selection.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rowColors(content: Color = MaterialTheme.colorScheme.onSurface, leading: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    MaterialTheme.colorScheme.surfaceContainer.let { container ->
        ListItemDefaults.segmentedColors(
            containerColor = container,
            contentColor = content,
            leadingContentColor = leading,
            selectedContainerColor = container,
            selectedContentColor = content,
            selectedLeadingContentColor = leading,
        )
    }

/** A row that opens a choice or a screen. [danger] uses the error color for a row that deletes data. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedRow(
    segment: Segment,
    title: String,
    value: String?,
    tag: String,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = icon?.let { { Icon(painterResource(it), null) } },
    overline: String? = null,
    titleLines: Int = 1,
    onClick: (() -> Unit)?,
) {
    val error = MaterialTheme.colorScheme.error
    val colors = if (danger) rowColors(error, error) else rowColors()
    val headline = @Composable { Text(title, maxLines = titleLines, overflow = TextOverflow.Ellipsis) }
    val supporting = value?.let { @Composable { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
    val over = overline?.let { @Composable { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    val modifier = Modifier.fillMaxWidth().testTag(tag)
    // A row with no action (a trash item: its button restores it) must not show a press state.
    if (onClick == null) {
        SegmentedListItem(segmentShapes(segment), modifier, enabled, leading, trailing, over, supporting, colors = colors, content = headline)
    } else {
        SegmentedListItem(
            onClick = onClick,
            shapes = segmentShapes(segment),
            modifier = modifier,
            enabled = enabled,
            leadingContent = leading,
            trailingContent = trailing,
            overlineContent = over,
            supportingContent = supporting,
            colors = colors,
            content = headline,
        )
    }
}

/** The outer shape of a row at [segment], for a container that must match it (the swipe background of a Home row). */
@Composable
fun segmentShape(segment: Segment): Shape = segmentShapes(segment).shape

/**
 * A Home chat row: tap opens it, long press opens its menu. The chat open in the list-detail pane has the selected
 * container. The click is on a clipped modifier: the clickable list item has no long press.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun SegmentedChatRow(
    segment: Segment,
    title: String,
    value: String,
    selected: Boolean,
    modifier: Modifier,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shapes = segmentShapes(segment)
    val container = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer
    SegmentedListItem(
        shapes,
        modifier.fillMaxWidth().clip(shapes.shape).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = ListItemDefaults.segmentedColors(containerColor = container, selectedContainerColor = container),
    ) { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Gap between the rows of a segmented lazy list. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val SegmentGap: Dp = ListItemDefaults.SegmentedGap

/** Items of a lazy list drawn as one segmented group. */
fun <T> LazyListScope.segmentedItems(items: List<T>, key: (T) -> Any, row: @Composable (Segment, T) -> Unit) =
    itemsIndexed(items, key = { _, item -> key(item) }) { i, item -> row(Segment(i, items.size), item) }

/** A row with a switch. The whole row toggles. The thumb shows a check while on (Expressive switch). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedSwitchRow(
    segment: Segment,
    title: String,
    value: String?,
    tag: String,
    checked: Boolean,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = segmentShapes(segment),
        modifier = Modifier.fillMaxWidth().testTag(tag),
        enabled = enabled,
        leadingContent = icon?.let { { Icon(painterResource(it), null) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent = if (checked) {
                    { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        },
        supportingContent = value?.let { { Text(it) } },
        colors = rowColors(),
    ) { Text(title) }
}

/** A row with free content, for pickers that do not fit a list item. It has the same container as the other rows. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedBox(segment: Segment, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = segmentShapes(segment).shape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp), content = content)
    }
}

/** A rich row (a model with its actions) with the shape of its place in a segmented group. */
@Composable
fun SegmentedCard(segment: Segment, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = segmentShapes(segment).shape, color = color) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** One option of a [ConnectedChoice]. */
class ChoiceOption<T>(val value: T, val label: String, @param:DrawableRes val icon: Int?, val tag: String)

/**
 * Single choice as a connected button group: the checked button turns round and filled, the others keep inner
 * corners. It replaces a dialog with radio buttons for two to four short options.
 * The buttons have the same width. When a label does not fit in it, each button gets the width that it needs. Only when
 * that is also too wide (a large font), the buttons go one under the other, and the group turns its round corners too.
 */
@Composable
fun <T> ConnectedChoice(options: List<ChoiceOption<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        fun buttons(stacked: Boolean) = subcompose(stacked) {
            options.forEachIndexed { i, option -> ChoiceButton(option, option.value == selected, enabled, choiceShapes(i, options.lastIndex, stacked)) { onSelect(option.value) } }
        }
        val gap = ButtonGroupDefaults.ConnectedSpaceBetween.roundToPx()
        val room = constraints.maxWidth - gap * (options.size - 1)
        val row = buttons(stacked = false)
        val widths = row.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        if (widths.sum() > room) {
            val items = buttons(stacked = true).map { it.measure(Constraints.fixedWidth(constraints.maxWidth)) }
            layout(constraints.maxWidth, items.sumOf { it.height } + gap * (items.size - 1)) {
                items.fold(0) { y, item -> item.placeRelative(0, y); y + item.height + gap }
            }
        } else {
            val share = room / options.size
            val spare = (room - widths.sum()) / options.size
            val items = row.mapIndexed { i, it -> it.measure(Constraints.fixedWidth(if (widths.max() <= share) share else widths[i] + spare)) }
            layout(constraints.maxWidth, items.maxOf { it.height }) {
                items.fold(0) { x, item -> item.placeRelative(x, 0); x + item.width + gap }
            }
        }
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> ChoiceButton(option: ChoiceOption<T>, selected: Boolean, enabled: Boolean, shapes: ToggleButtonShapes, onSelect: () -> Unit) = ToggleButton(
    checked = selected,
    onCheckedChange = { onSelect() },
    modifier = Modifier.semantics { role = Role.RadioButton }.testTag(option.tag),
    enabled = enabled,
    shapes = shapes,
    // The default color of an option that is not selected is the color of a card, so its shape would not show.
    colors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
) {
    option.icon?.let { Icon(painterResource(it), null, Modifier.size(ToggleButtonDefaults.IconSize)) }
    Text(option.label, Modifier.padding(start = if (option.icon == null) 0.dp else ToggleButtonDefaults.IconSpacing), maxLines = 1)
}

/** Material has the shapes of a row only. In a column, the round corners are at the top and at the bottom. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun choiceShapes(index: Int, last: Int, stacked: Boolean): ToggleButtonShapes {
    val middle = ButtonGroupDefaults.connectedMiddleButtonShapes()
    val round = 20.dp
    val inner = 8.dp
    return when {
        index in 1..<last -> middle
        stacked && index == 0 -> ToggleButtonShapes(RoundedCornerShape(round, round, inner, inner), middle.pressedShape, middle.checkedShape)
        stacked -> ToggleButtonShapes(RoundedCornerShape(inner, inner, round, round), middle.pressedShape, middle.checkedShape)
        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    }
}

/**
 * A round color choice. The selected swatch morphs to a squircle and gets a ring, so the state does not depend on
 * color alone. [content] draws over the color, for example a style preview or an icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColorSwatch(
    selected: Boolean,
    description: String,
    color: Color,
    tag: String,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val transition = updateTransition(selected, "swatch")
    val corner by transition.animateDp({ settingsMotion.fastSpatialSpec() }) { if (it) 16.dp else 24.dp }
    val ring by transition.animateColor({ settingsMotion.fastEffectsSpec() }) { if (it) MaterialTheme.colorScheme.primary else Color.Transparent }
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier.size(48.dp)
            .clip(shape)
            .border(2.dp, ring, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .testTag(tag),
    ) {
        Box(Modifier.fillMaxSize().padding(4.dp).clip(shape).background(color), contentAlignment = Alignment.Center, content = content)
    }
}
