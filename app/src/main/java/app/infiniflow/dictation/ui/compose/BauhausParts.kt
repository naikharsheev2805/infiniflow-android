package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp

/**
 * A Bauhaus form: a circle, then a square, then a triangle, repeating. Tabs use it to mark their place.
 * Colours come from the theme (red, blue, yellow), unless [tint] is given.
 */
@Composable
fun BauhausGlyph(index: Int, diameter: Dp, tint: Color? = null) {
    val scheme = MaterialTheme.colorScheme
    val colour = tint ?: when (index % 3) {
        0 -> scheme.primary
        1 -> scheme.secondary
        else -> scheme.tertiary
    }
    Canvas(Modifier.size(diameter)) {
        val w = this.size.width
        val h = this.size.height
        when (index % 3) {
            0 -> drawCircle(colour, radius = w / 2f, center = Offset(w / 2f, h / 2f))
            1 -> drawRect(colour, Offset.Zero, Size(w, h))
            else -> drawPath(
                Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                },
                colour
            )
        }
    }
}
