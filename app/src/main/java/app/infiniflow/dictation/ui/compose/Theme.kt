package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.ui.Ui

/** The warm palette from the TORQ reference: tonal surfaces, never pure black. The accent is the only colour choice. */
@Composable
fun InfiniFlowTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val accent = Color(Ui.accentFor(Settings.accent, dark))
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF1F1E1D),
            background = Color(0xFF262624),
            onBackground = Color(0xFFF0EEE6),
            surface = Color(0xFF30302E),
            onSurface = Color(0xFFF0EEE6),
            surfaceVariant = Color(0xFF3A3A37),
            onSurfaceVariant = Color(0xFFA5A39A),
            outline = Color(0xFF434240),
            outlineVariant = Color(0xFF434240),
            error = Color(0xFFE5484D)
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color(0xFFFFFFFF),
            background = Color(0xFFF5F4EE),
            onBackground = Color(0xFF1F1E1D),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF1F1E1D),
            surfaceVariant = Color(0xFFEEECE4),
            onSurfaceVariant = Color(0xFF6E6A60),
            outline = Color(0xFFE4E2D9),
            outlineVariant = Color(0xFFE4E2D9),
            error = Color(0xFFD93A3F)
        )
    }
    MaterialTheme(colorScheme = scheme, typography = appTypography(), content = content)
}

/** Serif for headings, the system sans-serif for everything else. */
private fun appTypography(): Typography {
    val base = Typography()
    return base.copy(
        headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 30.sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 26.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium)
    )
}
