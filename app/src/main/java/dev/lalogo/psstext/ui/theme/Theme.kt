package dev.lalogo.psstext.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.lalogo.psstext.data.ThemeMode

/** One shape set: 12, 20 and 28 dp. Rows and chips use small. Cards use medium. Sheets and dialogs use large. */
val PsstextShapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp))

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Dynamic color is always available: minSdk is 31. Alpha Material 3 Expressive calls stay in ui/theme and ui/components. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PsstextTheme(theme: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialExpressiveTheme(
        colorScheme = if (theme.isDark()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        shapes = PsstextShapes,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
