package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colours that carry meaning. They are separate from the brand accent, so a recording light or an
 * error never reads as a brand colour. Each pair is checked for contrast: text is at least 4.5:1.
 */
data class SemanticColors(
    val recording: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val dangerFill: Color,
)

private val lightSemantic = SemanticColors(
    recording = Color(0xFFB42318),
    success = Color(0xFF18794E),
    warning = Color(0xFF9A5B00),
    danger = Color(0xFFB3261E),
    dangerFill = Color(0xFFFBE3DA),
)

private val darkSemantic = SemanticColors(
    recording = Color(0xFFFF625A),
    success = Color(0xFF5BC88B),
    warning = Color(0xFFE8B45A),
    danger = Color(0xFFFF817A),
    dangerFill = Color(0xFF4A2220),
)

fun semanticFor(dark: Boolean): SemanticColors = if (dark) darkSemantic else lightSemantic

val LocalSemantic = compositionLocalOf { lightSemantic }

internal fun SemanticColors.desaturated(f: Float): SemanticColors = copy(
    recording = recording.desaturate(f), success = success.desaturate(f), warning = warning.desaturate(f),
    danger = danger.desaturate(f), dangerFill = dangerFill.desaturate(f),
)
