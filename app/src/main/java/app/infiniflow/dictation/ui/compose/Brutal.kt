package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The hard shadow under every framed surface. Always black, so it reads on light and dark backgrounds. */
val BrutalShadow = Color(0xFF141414)

/**
 * The JEE Motion frame: a flat fill, a 2 dp outline in the text colour, and a hard offset shadow to the
 * bottom right. The modifier reserves the space for the shadow on the right and bottom.
 */
fun Modifier.brutal(
    fill: Color,
    radius: Dp = 8.dp,
    offset: Dp = 4.dp,
    borderWidth: Dp = 2.dp,
): Modifier = composed {
    val style = LocalStyle.current
    if (style == Style.ORIGINAL) {
        // Original: a soft filled surface with rounded corners, no outline and no hard shadow.
        return@composed background(fill, RoundedCornerShape(radius))
    }
    if (style == Style.VOICE) {
        // Voice Console: a soft surface with a hairline edge, no hard shadow.
        val edge = MaterialTheme.colorScheme.outlineVariant
        return@composed background(fill, RoundedCornerShape(radius)).border(1.dp, edge, RoundedCornerShape(radius))
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val shadow = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) BrutalShadow else Color(0xFF141313)
    this.padding(end = offset, bottom = offset).drawBehind {
        val off = offset.toPx()
        val bw = borderWidth.toPx()
        val r = CornerRadius(radius.toPx())
        drawRoundRect(shadow, Offset(off, off), size, r)
        drawRoundRect(fill, Offset.Zero, size, r)
        drawRoundRect(ink, Offset(bw / 2f, bw / 2f), Size(size.width - bw, size.height - bw), r, style = Stroke(bw))
    }
}
