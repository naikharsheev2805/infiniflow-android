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
/** The shapes of a style: hard-edged frames use the classic radii, the original look uses softer ones. */
internal fun shapesFor(style: Style): Shapes = when (style) {
    Style.ORIGINAL -> OriginalShapes
    Style.VOICE -> VoiceShapes
    Style.CLASSIC -> AppShapes
}

private val VoiceShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val OriginalShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * The colour scheme for a style. Both styles keep light and dark palettes apart, with a separate
 * accent per theme and checked contrast. The accent is the primary; tints come from it.
 */
internal fun tonal(dark: Boolean, primary: Color, style: Style = Style.from(Settings.uiStyle)): ColorScheme {
    if (style == Style.ORIGINAL) return originalTonal(dark, primary)
    if (style == Style.VOICE) return voiceTonal(dark, primary)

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

/** The original palette: warm charcoal in dark, cream in light. Contrast is checked for every text pair. */
private fun originalTonal(dark: Boolean, primary: Color): ColorScheme {
    val base = if (dark) {
        darkColorScheme(
            background = Color(0xFF262624),
            surface = Color(0xFF30302E),
            surfaceContainerLow = Color(0xFF2B2B29),
            surfaceContainer = Color(0xFF30302E),
            surfaceContainerHigh = Color(0xFF3A3A37),
            surfaceContainerHighest = Color(0xFF3F3F3C),
            onBackground = Color(0xFFF0EEE6),
            onSurface = Color(0xFFF0EEE6),
            onSurfaceVariant = Color(0xFFB0ADA3),
            outline = Color(0xFF7A7870),
            outlineVariant = Color(0xFF434240),
        )
    } else {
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

/** Voice Console: dark-first charcoal, cool mist in light, and the accent kept for the voice and the actions. */
private fun voiceTonal(dark: Boolean, primary: Color): ColorScheme {
    val base = if (dark) {
        darkColorScheme(
            background = Color(0xFF181716),
            surface = Color(0xFF201F1E),
            surfaceContainerLow = Color(0xFF1C1B1A),
            surfaceContainer = Color(0xFF252422),
            surfaceContainerHigh = Color(0xFF2C2B29),
            surfaceContainerHighest = Color(0xFF343331),
            onBackground = Color(0xFFF2F0EC),
            onSurface = Color(0xFFF2F0EC),
            onSurfaceVariant = Color(0xFFADA9A0),
            outline = Color(0xFF5E5C57),
            outlineVariant = Color(0xFF3A3937),
        )
    } else {
        lightColorScheme(
            background = Color(0xFFEEF1EF),
            surface = Color(0xFFF8FAF9),
            surfaceContainerLow = Color(0xFFF2F4F3),
            surfaceContainer = Color(0xFFE9ECEB),
            surfaceContainerHigh = Color(0xFFE0E4E2),
            surfaceContainerHighest = Color(0xFFD6DBD9),
            onBackground = Color(0xFF16191A),
            onSurface = Color(0xFF16191A),
            onSurfaceVariant = Color(0xFF4F5654),
            outline = Color(0xFF8A928F),
            outlineVariant = Color(0xFFD0D6D3),
        )
    }
    val container = lerp(base.surface, primary, if (dark) 0.22f else 0.18f)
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
