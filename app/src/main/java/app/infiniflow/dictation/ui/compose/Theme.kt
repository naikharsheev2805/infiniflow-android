package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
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
    // Control Room is always dark, like a terminal. The light setting is ignored while it is on.
    val dark = when {
        Style.from(Settings.uiStyle) == Style.CONTROL_ROOM -> true
        Settings.appearance == "light" -> false
        Settings.appearance == "dark" -> true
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
        MaterialTheme(colorScheme = scheme, shapes = shapesFor(style), typography = typographyFor(style), content = content)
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
internal fun shapesFor(style: Style): Shapes = when (style) {
    Style.CONTROL_ROOM -> SquareShapes
    Style.EDITORIAL -> SquareShapes
    Style.HOLO -> holoShapes()
    Style.WOOD -> woodShapes()
    else -> AppShapes
}

/** Control Room has square corners everywhere. */
private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

/** Control Room is set in monospace, from the headings down to the smallest labels. */
internal fun typographyFor(style: Style): Typography = when (style) {
    Style.CONTROL_ROOM -> monoTypography()
    Style.EDITORIAL -> editorialTypography()
    Style.HOLO -> holoTypography()
    Style.WOOD -> woodTypography()
    else -> Typography()
}

/** Editorial: serif display and headings, sans-serif body. Both are system faces, so no font files ship. */
private fun editorialTypography(): Typography {
    val base = Typography()
    val serif = FontFamily.Serif
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = serif),
        displayMedium = base.displayMedium.copy(fontFamily = serif),
        displaySmall = base.displaySmall.copy(fontFamily = serif),
        headlineLarge = base.headlineLarge.copy(fontFamily = serif),
        headlineMedium = base.headlineMedium.copy(fontFamily = serif),
        headlineSmall = base.headlineSmall.copy(fontFamily = serif),
        titleLarge = base.titleLarge.copy(fontFamily = serif),
    )
}

/**
 * The colour scheme for a style. Both styles keep light and dark palettes apart, with a separate
 * accent per theme and checked contrast. The accent is the primary; tints come from it.
 */
internal fun tonal(dark: Boolean, primary: Color, style: Style = Style.from(Settings.uiStyle)): ColorScheme {
    if (style == Style.CONTROL_ROOM) return controlRoomTonal(dark, primary)
    if (style == Style.EDITORIAL) return editorialNeutrals(dark, tonal(dark, primary, Style.CLASSIC))
    if (style == Style.HOLO) return holoNeutrals(dark)
    if (style == Style.WOOD) return woodNeutrals(dark)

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

/**
 * Editorial neutrals: warm paper in light, warm ink in dark. Dark is not an inversion of light.
 * The accent comes from the Classic scheme.
 */
private fun editorialNeutrals(dark: Boolean, c: ColorScheme): ColorScheme = if (dark) c.copy(
    background = Color(0xFF17150F), surface = Color(0xFF1F1C15), surfaceVariant = Color(0xFF26221A),
    surfaceContainerLow = Color(0xFF1C1912), surfaceContainer = Color(0xFF221E16),
    surfaceContainerHigh = Color(0xFF2A251C), surfaceContainerHighest = Color(0xFF332D22),
    onBackground = Color(0xFFEFE9DC), onSurface = Color(0xFFEFE9DC), onSurfaceVariant = Color(0xFFA39A8A),
    outline = Color(0xFF7C7463), outlineVariant = Color(0xFF3A342A),
) else c.copy(
    background = Color(0xFFF6F1E7), surface = Color(0xFFFBF8F1), surfaceVariant = Color(0xFFEFE8DA),
    surfaceContainerLow = Color(0xFFF9F5EC), surfaceContainer = Color(0xFFF3EDE1),
    surfaceContainerHigh = Color(0xFFEDE6D7), surfaceContainerHighest = Color(0xFFE6DECD),
    onBackground = Color(0xFF1B1A17), onSurface = Color(0xFF1B1A17), onSurfaceVariant = Color(0xFF6B6459),
    outline = Color(0xFF8C8374), outlineVariant = Color(0xFFD8CFBE),
)

/**
 * Holographic palette: deep teal space in dark, pale ice in light. The cyan accent is its own, not the Classic brand.
 */
private fun holoNeutrals(dark: Boolean): ColorScheme = if (dark) darkColorScheme(
    primary = Color(0xFF3DF5FF), onPrimary = Color(0xFF001A1F),
    secondary = Color(0xFF7CF0C8), onSecondary = Color(0xFF00241A),
    background = Color(0xFF06141A), onBackground = Color(0xFFD6F6FF),
    surface = Color(0xFF0A1F28), surfaceVariant = Color(0xFF0E2A35),
    surfaceContainerLow = Color(0xFF081A22), surfaceContainer = Color(0xFF0C2530),
    surfaceContainerHigh = Color(0xFF10303C), surfaceContainerHighest = Color(0xFF153B48),
    onSurface = Color(0xFFD6F6FF), onSurfaceVariant = Color(0xFF7FB8C6),
    outline = Color(0xFF3F7B8A), outlineVariant = Color(0xFF15414F),
) else lightColorScheme(
    primary = Color(0xFF007C8C), onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF1B8A6B), onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFE9F8FB), onBackground = Color(0xFF0A2A33),
    surface = Color(0xFFF4FCFE), surfaceVariant = Color(0xFFD8F1F6),
    surfaceContainerLow = Color(0xFFEEFBFD), surfaceContainer = Color(0xFFE2F6FA),
    surfaceContainerHigh = Color(0xFFD6F1F6), surfaceContainerHighest = Color(0xFFC8EBF2),
    onSurface = Color(0xFF0A2A33), onSurfaceVariant = Color(0xFF3E6F7C),
    outline = Color(0xFF6FA3B1), outlineVariant = Color(0xFFB5DCE5),
)

/** Holographic corners are cut, not rounded. */
private fun holoShapes() = Shapes(
    extraSmall = androidx.compose.foundation.shape.CutCornerShape(4.dp),
    small = androidx.compose.foundation.shape.CutCornerShape(6.dp),
    medium = androidx.compose.foundation.shape.CutCornerShape(10.dp),
    large = androidx.compose.foundation.shape.CutCornerShape(14.dp),
    extraLarge = androidx.compose.foundation.shape.CutCornerShape(18.dp),
)

/** Holographic: monospaced labels and titles, a sans body. */
private fun holoTypography(): Typography {
    val b = Typography()
    val mono = FontFamily.Monospace
    return b.copy(
        labelLarge = b.labelLarge.copy(fontFamily = mono),
        labelMedium = b.labelMedium.copy(fontFamily = mono),
        labelSmall = b.labelSmall.copy(fontFamily = mono),
        titleSmall = b.titleSmall.copy(fontFamily = mono),
        titleMedium = b.titleMedium.copy(fontFamily = mono),
    )
}

/**
 * Wood HUD palette: dark walnut and parchment in dark mode, warm oak and cream in light mode.
 */
private fun woodNeutrals(dark: Boolean): ColorScheme = if (dark) darkColorScheme(
    primary = Color(0xFFE0A85C), onPrimary = Color(0xFF2A1A08),
    secondary = Color(0xFF8FB96B), onSecondary = Color(0xFF14230A),
    background = Color(0xFF2B1D10), onBackground = Color(0xFFF3E3C4),
    surface = Color(0xFF3A2814), surfaceVariant = Color(0xFF4A3319),
    surfaceContainerLow = Color(0xFF32200F), surfaceContainer = Color(0xFF3E2A16),
    surfaceContainerHigh = Color(0xFF4A3319), surfaceContainerHighest = Color(0xFF573C1F),
    onSurface = Color(0xFFF3E3C4), onSurfaceVariant = Color(0xFFCDB58E),
    outline = Color(0xFF8A6A40), outlineVariant = Color(0xFF5A4124),
) else lightColorScheme(
    primary = Color(0xFF8A4B14), onPrimary = Color(0xFFFFF6E6),
    secondary = Color(0xFF4F7A2E), onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFEAD9B8), onBackground = Color(0xFF2B1D10),
    surface = Color(0xFFF6EBD3), surfaceVariant = Color(0xFFE3CDA2),
    surfaceContainerLow = Color(0xFFF1E3C6), surfaceContainer = Color(0xFFEBD9B4),
    surfaceContainerHigh = Color(0xFFE3CDA2), surfaceContainerHighest = Color(0xFFD9BF92),
    onSurface = Color(0xFF2B1D10), onSurfaceVariant = Color(0xFF5E4426),
    outline = Color(0xFF8A6A40), outlineVariant = Color(0xFFB99A6A),
)

/** Wood HUD uses modestly rounded corners, like carved and bevelled panels. */
private fun woodShapes() = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** Wood HUD: bold display and title weights, a heavy label voice. */
private fun woodTypography(): Typography {
    val b = Typography()
    return b.copy(
        titleLarge = b.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = b.titleMedium.copy(fontWeight = FontWeight.Bold),
        labelLarge = b.labelLarge.copy(fontWeight = FontWeight.Bold),
        labelMedium = b.labelMedium.copy(fontWeight = FontWeight.Bold),
    )
}

/**
 * Control Room palette: a charcoal terminal, or a paper console in light. The accent is the output colour.
 * The text accent is a little deeper in light mode, so it passes 4.5:1 on the paper.
 */
private fun controlRoomTonal(dark: Boolean, primary: Color): ColorScheme {
    val base = if (dark) darkColorScheme(
        background = Color(0xFF111110),
        surface = Color(0xFF161514),
        surfaceContainerLow = Color(0xFF151413),
        surfaceContainer = Color(0xFF1B1A19),
        surfaceContainerHigh = Color(0xFF22211F),
        surfaceContainerHighest = Color(0xFF2A2927),
        onBackground = Color(0xFFE8E6DF),
        onSurface = Color(0xFFE8E6DF),
        onSurfaceVariant = Color(0xFF9A978E),
        outline = Color(0xFF5C5A54),
        outlineVariant = Color(0xFF2E2D2A),
    ) else lightColorScheme(
        background = Color(0xFFF1F0EA),
        surface = Color(0xFFFAF9F5),
        surfaceContainerLow = Color(0xFFF6F5F0),
        surfaceContainer = Color(0xFFEDEBE4),
        surfaceContainerHigh = Color(0xFFE4E1D8),
        surfaceContainerHighest = Color(0xFFD9D5CA),
        onBackground = Color(0xFF1B1B19),
        onSurface = Color(0xFF1B1B19),
        onSurfaceVariant = Color(0xFF5A5850),
        outline = Color(0xFF8F8C82),
        outlineVariant = Color(0xFFD3CFC4),
    )
    val on = if (dark) Color(0xFF2B1305) else Color.White
    val container = lerp(base.surface, primary, if (dark) 0.22f else 0.14f)
    return base.copy(
        primary = primary,
        onPrimary = on,
        primaryContainer = container,
        onPrimaryContainer = base.onSurface,
        secondary = primary,
        onSecondary = on,
        secondaryContainer = container,
        onSecondaryContainer = base.onSurface,
        tertiary = if (dark) primary else lerp(primary, Color.Black, 0.18f),
        surfaceTint = primary,
    )
}

private fun monoTypography(): Typography {
    val m = FontFamily.Monospace
    return Typography(
        displayLarge = TextStyle(fontFamily = m, fontSize = 40.sp),
        displayMedium = TextStyle(fontFamily = m, fontSize = 36.sp),
        displaySmall = TextStyle(fontFamily = m, fontSize = 32.sp),
        headlineLarge = TextStyle(fontFamily = m, fontSize = 28.sp),
        headlineMedium = TextStyle(fontFamily = m, fontSize = 24.sp),
        headlineSmall = TextStyle(fontFamily = m, fontSize = 20.sp),
        titleLarge = TextStyle(fontFamily = m, fontSize = 18.sp),
        titleMedium = TextStyle(fontFamily = m, fontSize = 16.sp),
        titleSmall = TextStyle(fontFamily = m, fontSize = 14.sp),
        bodyLarge = TextStyle(fontFamily = m, fontSize = 15.sp),
        bodyMedium = TextStyle(fontFamily = m, fontSize = 14.sp),
        bodySmall = TextStyle(fontFamily = m, fontSize = 12.sp),
        labelLarge = TextStyle(fontFamily = m, fontSize = 13.sp),
        labelMedium = TextStyle(fontFamily = m, fontSize = 12.sp),
        labelSmall = TextStyle(fontFamily = m, fontSize = 11.sp),
    )
}
