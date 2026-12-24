package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.CompositionLocalProvider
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
    val style = Style.from(Settings.uiStyle)
    // Offline: the whole app is desaturated, so it reads as "not online" at a glance.
    val offline = Settings.engine == "offline"
    val scheme0 = if (id == "wallpaper" && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        tonal(dark, Color(Appearance.primary(dark, id)), style)
    }
    val scheme = if (offline) scheme0.desaturated(OFFLINE_DESATURATION) else scheme0
    val semantic = if (offline) semanticFor(dark).desaturated(OFFLINE_DESATURATION) else semanticFor(dark)
    CompositionLocalProvider(LocalSemantic provides semantic, LocalStyle provides style) {
        MaterialTheme(colorScheme = scheme, shapes = shapesFor(style), content = content)
    }
}

/** Tight corners, as on the JEE Motion desk. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/**
 * The colour roles. Light and dark each have their own surfaces and text colours, so light mode never
 * borrows a dark tone. The accent is the primary, and its tints are drawn from the same theme.
 */
internal fun shapesFor(style: Style): Shapes = AppShapes

/**
 * The colour scheme for a style. Both styles keep light and dark palettes apart, with a separate
 * accent per theme and checked contrast. The accent is the primary; tints come from it.
 */
internal fun tonal(dark: Boolean, primary: Color, style: Style = Style.from(Settings.uiStyle)): ColorScheme {

    // The neutrals are the flow panel's brand palette. Dark mode uses dull black (#1E1D1D), never pitch black.
    val base = if (dark) {
        darkColorScheme(
            background = Color(0xFF1E1D1D),
            surface = Color(0xFF1E1D1D),
            surfaceContainerLow = Color(0xFF232222),
            surfaceContainer = Color(0xFF262424),
            surfaceContainerHigh = Color(0xFF2E2C2C),
            surfaceContainerHighest = Color(0xFF383636),
            onBackground = Color(0xFFEFEBE2),
            onSurface = Color(0xFFEFEBE2),
            onSurfaceVariant = Color(0xFFA7A195),
            outline = Color(0xFF8C867A),
            outlineVariant = Color(0xFF3F3C37),
        )
    } else {
        lightColorScheme(
            background = Color(0xFFFBF8F4),
            surface = Color(0xFFFBF8F4),
            surfaceContainerLow = Color(0xFFF5F1EA),
            surfaceContainer = Color(0xFFF0EBE2),
            surfaceContainerHigh = Color(0xFFE9E2D6),
            surfaceContainerHighest = Color(0xFFE0D8C9),
            onBackground = Color(0xFF1E1B18),
            onSurface = Color(0xFF1E1B18),
            onSurfaceVariant = Color(0xFF5C554C),
            outline = Color(0xFF1E1B18),
            outlineVariant = Color(0xFFD8CDBA),
        )
    }
    // Containers are tinted from the accent: light tints lift towards cream, dark tints deepen into ink.
    val container = if (dark) lerp(base.surfaceContainer, primary, 0.28f) else lerp(Color(0xFFFFF4E6), primary, 0.16f)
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

/** How far the offline app is pulled toward grey: 0 keeps the colours, 1 makes them grey. */
private const val OFFLINE_DESATURATION = 0.7f

/** Mixes a colour toward its own grey. f = 0 keeps it, f = 1 makes it grey. */
internal fun Color.desaturate(f: Float): Color {
    val g = 0.299f * red + 0.587f * green + 0.114f * blue
    return Color(red + (g - red) * f, green + (g - green) * f, blue + (g - blue) * f, alpha)
}

internal fun ColorScheme.desaturated(f: Float): ColorScheme = copy(
    primary = primary.desaturate(f), onPrimary = onPrimary.desaturate(f),
    primaryContainer = primaryContainer.desaturate(f), onPrimaryContainer = onPrimaryContainer.desaturate(f),
    secondary = secondary.desaturate(f), onSecondary = onSecondary.desaturate(f),
    secondaryContainer = secondaryContainer.desaturate(f), onSecondaryContainer = onSecondaryContainer.desaturate(f),
    background = background.desaturate(f), onBackground = onBackground.desaturate(f),
    surface = surface.desaturate(f), onSurface = onSurface.desaturate(f),
    onSurfaceVariant = onSurfaceVariant.desaturate(f),
    surfaceContainerLow = surfaceContainerLow.desaturate(f), surfaceContainer = surfaceContainer.desaturate(f),
    surfaceContainerHigh = surfaceContainerHigh.desaturate(f), surfaceContainerHighest = surfaceContainerHighest.desaturate(f),
    outline = outline.desaturate(f), outlineVariant = outlineVariant.desaturate(f),
    surfaceTint = surfaceTint.desaturate(f),
)
