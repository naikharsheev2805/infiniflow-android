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

/** Softer corners everywhere: nothing in the app is sharp-cornered. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Default Material 3 roles, with the accent as the primary colour and tints drawn from it. */
private fun tonal(dark: Boolean, primary: Color): ColorScheme {
    // Dark surfaces use the warm charcoal palette of the JEEPYQ reference: a deep base, lifted cards, soft cream text.
    val base = if (dark) {
        darkColorScheme(
            background = Color(0xFF262624),
            surface = Color(0xFF30302E),
            surfaceContainerLow = Color(0xFF2B2B29),
            surfaceContainer = Color(0xFF30302E),
            surfaceContainerHigh = Color(0xFF3A3A37),
            surfaceContainerHighest = Color(0xFF454541),
            onBackground = Color(0xFFF0EEE6),
            onSurface = Color(0xFFF0EEE6),
            onSurfaceVariant = Color(0xFFA5A39A),
            outline = Color(0xFF6B6A63),
            outlineVariant = Color(0xFF434240),
        )
    } else {
        // Light: soft, pastel cream surfaces with warm grey text, easy on the eyes.
        lightColorScheme(
            background = Color(0xFFFBF7F1),
            surface = Color(0xFFFFFCF8),
            surfaceContainerLow = Color(0xFFF9F4EC),
            surfaceContainer = Color(0xFFF5EFE5),
            surfaceContainerHigh = Color(0xFFF0E9DD),
            surfaceContainerHighest = Color(0xFFEAE2D3),
            onBackground = Color(0xFF2B2722),
            onSurface = Color(0xFF2B2722),
            onSurfaceVariant = Color(0xFF6F675C),
            outline = Color(0xFFA59D90),
            outlineVariant = Color(0xFFDED6C8),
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
