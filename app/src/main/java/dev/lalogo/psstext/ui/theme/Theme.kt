package dev.lalogo.psstext.ui.theme

import android.app.UiModeManager
import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import dev.lalogo.psstext.data.Appearance
import dev.lalogo.psstext.data.ColorStyle
import dev.lalogo.psstext.data.ThemeMode

/** One shape set: 12, 20 and 28 dp. Rows and chips use small. Cards use medium. Sheets and dialogs use large. */
val PsstextShapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp))

/** The launcher icon background. The default scheme stays on brand when wallpaper colors are off. */
const val BRAND_ACCENT = 0xFF00796BL

/** Seeds for the accent picker: one per hue family. The generator derives all other roles from the seed. */
val accentSeeds: List<Long> = listOf(
    0xFF2E7D32L, 0xFF00838FL, 0xFF1565C0L, 0xFF3949ABL, 0xFF6A1B9AL, 0xFFAD1457L,
    0xFFC62828L, 0xFFEF6C00L, 0xFFF9A825L, 0xFF6D4C41L, 0xFF546E7AL,
)

/**
 * The app night mode goes to the system: the splash screen, the window background and isSystemInDarkTheme then
 * follow the app choice, with no flash of the other theme at start. API 31 and up (minSdk 31).
 */
fun applyNightMode(context: Context, mode: ThemeMode) {
    context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
        when (mode) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        },
    )
}

fun colorScheme(context: Context, appearance: Appearance, dark: Boolean): ColorScheme {
    val base = when {
        appearance.dynamicColor -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> generatedScheme(Color(appearance.accent ?: BRAND_ACCENT), dark, appearance.style)
    }
    return if (dark && appearance.amoled) base.toAmoled() else base
}

fun generatedScheme(seed: Color, dark: Boolean, style: ColorStyle): ColorScheme =
    dynamicColorScheme(seedColor = seed, isDark = dark, style = style.palette())

private fun ColorStyle.palette(): PaletteStyle = when (this) {
    ColorStyle.TONAL_SPOT -> PaletteStyle.TonalSpot
    ColorStyle.VIBRANT -> PaletteStyle.Vibrant
    ColorStyle.EXPRESSIVE -> PaletteStyle.Expressive
    ColorStyle.RAINBOW -> PaletteStyle.Rainbow
    ColorStyle.FRUIT_SALAD -> PaletteStyle.FruitSalad
    ColorStyle.CONTENT -> PaletteStyle.Content
    ColorStyle.FIDELITY -> PaletteStyle.Fidelity
    ColorStyle.NEUTRAL -> PaletteStyle.Neutral
    ColorStyle.MONOCHROME -> PaletteStyle.Monochrome
}

/**
 * Pure black page and lowest containers for OLED screens. The higher containers stay a little lighter:
 * cards, sheets and menus must still separate from the page.
 */
private fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = surfaceContainerLow.darken(),
    surfaceContainer = surfaceContainer.darken(),
    surfaceContainerHigh = surfaceContainerHigh.darken(),
    surfaceContainerHighest = surfaceContainerHighest.darken(),
    surfaceBright = surfaceBright.darken(),
    surfaceVariant = surfaceVariant.darken(),
)

private fun Color.darken() = copy(alpha = 0.6f).compositeOver(Color.Black)

/** The system holds the night mode (see [applyNightMode]), so the configuration already tells dark or light. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PsstextTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = remember(appearance, dark) { colorScheme(context, appearance, dark) }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        shapes = PsstextShapes,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
