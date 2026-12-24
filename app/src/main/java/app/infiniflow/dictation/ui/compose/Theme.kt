package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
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
    Style.SOFT -> SoftShapes
    else -> AppShapes
}

/** Soft UI has generous, rounded corners. */
private val SoftShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Control Room has square corners everywhere. */
private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

/** Control Room is set in monospace, from the headings down to the smallest labels. */
internal fun typographyFor(style: Style): Typography = if (style == Style.CONTROL_ROOM) monoTypography() else Typography()

/**
 * The colour scheme for a style. Both styles keep light and dark palettes apart, with a separate
 * accent per theme and checked contrast. The accent is the primary; tints come from it.
 */
internal fun tonal(dark: Boolean, primary: Color, style: Style = Style.from(Settings.uiStyle)): ColorScheme {
    if (style == Style.CONTROL_ROOM) return controlRoomTonal(dark, primary)
    if (style == Style.SOFT) return softNeutrals(dark, tonal(dark, primary, Style.CLASSIC))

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
 * Soft UI neutrals: a cool blue-grey surface in light, a slate in dark. The accent and its tints come from
 * the Classic scheme, so the accent colours still match the rest of the app.
 */
private fun softNeutrals(dark: Boolean, c: ColorScheme): ColorScheme = if (dark) c.copy(
    background = Color(0xFF22262D), surface = Color(0xFF22262D), surfaceVariant = Color(0xFF2A2F38),
    surfaceContainerLow = Color(0xFF262B33), surfaceContainer = Color(0xFF2A2F38),
    surfaceContainerHigh = Color(0xFF313741), surfaceContainerHighest = Color(0xFF383E4A),
    onBackground = Color(0xFFE6EAF2), onSurface = Color(0xFFE6EAF2), onSurfaceVariant = Color(0xFF9AA3B2),
    outline = Color(0xFF6B7385), outlineVariant = Color(0xFF353B47),
) else c.copy(
    background = Color(0xFFE6EBF2), surface = Color(0xFFE6EBF2), surfaceVariant = Color(0xFFDCE2EB),
    surfaceContainerLow = Color(0xFFE9EEF5), surfaceContainer = Color(0xFFE3E9F1),
    surfaceContainerHigh = Color(0xFFDAE1EB), surfaceContainerHighest = Color(0xFFD2DAE5),
    onBackground = Color(0xFF2B3240), onSurface = Color(0xFF2B3240), onSurfaceVariant = Color(0xFF5E6878),
    outline = Color(0xFF8A94A6), outlineVariant = Color(0xFFCDD5E0),
)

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
