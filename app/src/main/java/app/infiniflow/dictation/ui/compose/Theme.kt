package app.infiniflow.dictation.ui.compose

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import app.infiniflow.dictation.Appearance
import app.infiniflow.dictation.Settings

/** Bumped when the theme or accent changes, so the whole app rebuilds its colours. */
object Looks {
    var revision by mutableIntStateOf(0)
        private set

    fun changed() {
        revision++
    }
}

/**
 * The app theme. Colours come from the chosen accent (orange by default), in the chosen light or dark
 * appearance. "Wallpaper" uses the phone's own colours on Android 12 and later.
 */
@Composable
fun InfiniFlowTheme(content: @Composable () -> Unit) {
    // Read the revision so the theme rebuilds when the user changes it.
    val revision = Looks.revision
    val context = LocalContext.current
    val dark = when (Settings.appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val id = Settings.accent
    val scheme = if (id == "wallpaper" && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        tonal(dark, Color(Appearance.primary(dark, id)))
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, content = content)
}

/** Tight corners, as on the JEE Motion desk. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/** Default Material 3 roles, with the accent as the primary colour and tints drawn from it. */
private fun tonal(dark: Boolean, primary: Color): ColorScheme {
    // Dark surfaces use the warm charcoal palette of the JEEPYQ reference: a deep base, lifted cards, soft cream text.
    // JEE Motion look: cream paper with ink-black outlines in light; charcoal with cream ink in dark.
    val base = if (dark) {
        darkColorScheme(
            background = Color(0xFF1C1B19),
            surface = Color(0xFF262522),
            surfaceContainerLow = Color(0xFF211F1D),
            surfaceContainer = Color(0xFF2B2A27),
            surfaceContainerHigh = Color(0xFF3A3935),
            surfaceContainerHighest = Color(0xFF484641),
            onBackground = Color(0xFFF1EEE6),
            onSurface = Color(0xFFF1EEE6),
            onSurfaceVariant = Color(0xFFB8B4AA),
            outline = Color(0xFFF1EEE6),
            outlineVariant = Color(0xFF4A4843),
        )
    } else {
        lightColorScheme(
            background = Color(0xFFEFEDE7),
            surface = Color(0xFFF3F1EC),
            surfaceContainerLow = Color(0xFFEAE7E0),
            surfaceContainer = Color(0xFFE2DED6),
            surfaceContainerHigh = Color(0xFFC6C1B9),
            surfaceContainerHighest = Color(0xFFB9B3AA),
            onBackground = Color(0xFF141414),
            onSurface = Color(0xFF141414),
            onSurfaceVariant = Color(0xFF4A463F),
            outline = Color(0xFF141414),
            outlineVariant = Color(0xFFB9B3AA),
        )
    }
    // Dark containers are pushed a little deeper, so the tint reads on a dark background.
    // Light containers are lifted towards white, so the tint stays pastel.
    val container = lerp(base.surface, primary, if (dark) 0.22f else 0.20f)
    val on = if (dark) Color(0xFF2B1305) else Color.White
    return base.copy(
        primary = primary,
        onPrimary = on,
        primaryContainer = container,
        onPrimaryContainer = base.onSurface,
        secondary = primary,
        onSecondary = on,
        secondaryContainer = container,
        onSecondaryContainer = base.onSurface,
        surfaceTint = primary,
    )
}
