package dev.lalogo.psstext.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.R
import dev.lalogo.psstext.data.Appearance
import dev.lalogo.psstext.data.ColorStyle
import dev.lalogo.psstext.data.ThemeMode
import dev.lalogo.psstext.ui.components.ChoiceOption
import dev.lalogo.psstext.ui.components.ColorSwatch
import dev.lalogo.psstext.ui.components.ConnectedChoice
import dev.lalogo.psstext.ui.components.Segment
import dev.lalogo.psstext.ui.components.SegmentedBox
import dev.lalogo.psstext.ui.components.SegmentedGroup
import dev.lalogo.psstext.ui.components.SegmentedSwitchRow
import dev.lalogo.psstext.ui.theme.BRAND_ACCENT
import dev.lalogo.psstext.ui.theme.accentSeeds
import dev.lalogo.psstext.ui.theme.generatedScheme

/**
 * Theme mode, wallpaper colors, accent seed, palette style and pure black. The accent and style rows show only while
 * wallpaper colors are off: they have no effect then. Pure black shows only when the dark theme can be active.
 */
@Composable
fun AppearanceSection(appearance: Appearance, onAction: (SettingsAction) -> Unit) {
    val rows = buildList<@Composable (Segment) -> Unit> {
        add { ModeRow(it, appearance.mode, onAction) }
        add {
            SegmentedSwitchRow(
                it, stringResource(R.string.settings_dynamic_color), stringResource(R.string.settings_dynamic_color_body),
                "settings_dynamic_color", appearance.dynamicColor, icon = R.drawable.ic_auto_awesome,
            ) { on -> onAction(SettingsAction.SetDynamicColor(on)) }
        }
        if (!appearance.dynamicColor) {
            add { AccentRow(it, appearance.accent, onAction) }
            add { StyleRow(it, appearance, onAction) }
        }
        if (appearance.mode != ThemeMode.LIGHT) {
            add {
                SegmentedSwitchRow(
                    it, stringResource(R.string.settings_amoled), stringResource(R.string.settings_amoled_body),
                    "settings_amoled", appearance.amoled, icon = R.drawable.ic_dark_mode,
                ) { on -> onAction(SettingsAction.SetAmoled(on)) }
            }
        }
    }
    SegmentedGroup(stringResource(R.string.settings_section_appearance), rows)
}

@Composable
private fun ModeRow(segment: Segment, mode: ThemeMode, onAction: (SettingsAction) -> Unit) {
    val options = listOf(
        ChoiceOption(ThemeMode.SYSTEM, stringResource(R.string.settings_theme_system), R.drawable.ic_contrast, "theme_SYSTEM"),
        ChoiceOption(ThemeMode.LIGHT, stringResource(R.string.settings_theme_light), R.drawable.ic_light_mode, "theme_LIGHT"),
        ChoiceOption(ThemeMode.DARK, stringResource(R.string.settings_theme_dark), R.drawable.ic_dark_mode, "theme_DARK"),
    )
    SegmentedBox(segment) {
        RowLabel(stringResource(R.string.settings_theme))
        ConnectedChoice(options, mode, { onAction(SettingsAction.SetTheme(it)) }, Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun AccentRow(segment: Segment, accent: Long?, onAction: (SettingsAction) -> Unit) {
    val seeds = remember { listOf<Long?>(null) + accentSeeds }
    SegmentedBox(segment) {
        RowLabel(stringResource(R.string.settings_accent))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(seeds, key = { it ?: 0L }) { seed ->
                ColorSwatch(
                    selected = seed == accent,
                    description = seed?.let { "#%06X".format(it and 0xFFFFFF) } ?: stringResource(R.string.settings_accent_brand),
                    color = Color(seed ?: BRAND_ACCENT),
                    tag = "accent_" + (seed?.let { "%06X".format(it and 0xFFFFFF) } ?: "brand"),
                    onClick = { onAction(SettingsAction.SetAccent(seed)) },
                )
            }
        }
    }
}

/** Each swatch previews its own scheme: secondary on top, primary and the secondary container below. */
@Composable
private fun StyleRow(segment: Segment, appearance: Appearance, onAction: (SettingsAction) -> Unit) {
    val dark = isSystemInDarkTheme()
    val seed = Color(appearance.accent ?: BRAND_ACCENT)
    SegmentedBox(segment) {
        RowLabel(stringResource(R.string.settings_color_style) + " · " + stringResource(appearance.style.label()))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ColorStyle.entries) { style ->
                val scheme = remember(seed, dark, style) { generatedScheme(seed, dark, style) }
                ColorSwatch(
                    selected = style == appearance.style,
                    description = stringResource(style.label()),
                    color = scheme.secondary,
                    tag = "style_${style.name}",
                    onClick = { onAction(SettingsAction.SetColorStyle(style)) },
                ) {
                    Box(Modifier.fillMaxSize(0.5f).background(scheme.primary).align(Alignment.BottomStart))
                    Box(Modifier.fillMaxSize(0.5f).background(scheme.tertiaryContainer).align(Alignment.BottomEnd))
                }
            }
        }
    }
}

@Composable
private fun RowLabel(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyLarge)
}

private fun ColorStyle.label(): Int = when (this) {
    ColorStyle.TONAL_SPOT -> R.string.color_style_tonal_spot
    ColorStyle.VIBRANT -> R.string.color_style_vibrant
    ColorStyle.EXPRESSIVE -> R.string.color_style_expressive
    ColorStyle.RAINBOW -> R.string.color_style_rainbow
    ColorStyle.FRUIT_SALAD -> R.string.color_style_fruit_salad
    ColorStyle.CONTENT -> R.string.color_style_content
    ColorStyle.FIDELITY -> R.string.color_style_fidelity
    ColorStyle.NEUTRAL -> R.string.color_style_neutral
    ColorStyle.MONOCHROME -> R.string.color_style_monochrome
}
