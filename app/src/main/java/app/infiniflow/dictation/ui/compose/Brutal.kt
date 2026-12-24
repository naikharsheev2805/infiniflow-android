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
 * Soft UI: a raised surface. A few faint shadow layers fall to the bottom right, with a light edge on the
 * top left. No hard outline. The modifier reserves the same space for the shadow as the brutal frame.
 */
private fun Modifier.softRaised(fill: Color, radius: Dp, offset: Dp): Modifier = composed {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowInk = if (dark) Color(0xFF000000) else Color(0xFF8E9AAE)
    val lightEdge = if (dark) Color(0xFF3E4656) else Color(0xFFFFFFFF)
    val pad = offset * 2
    this.padding(end = pad, bottom = pad).drawBehind {
        val r = CornerRadius(radius.toPx())
        val off = offset.toPx()
        val w = size.width - pad.toPx()
        val h = size.height - pad.toPx()
        // Shadow: layers that grow outward, so the edge fades rather than cutting off.
        for (i in 3 downTo 1) {
            val grow = off * i / 3f
            drawRoundRect(
                color = shadowInk.copy(alpha = 0.09f),
                topLeft = Offset(off - grow, off - grow),
                size = Size(w + grow * 2f, h + grow * 2f),
                cornerRadius = CornerRadius(r.x + grow),
            )
        }
        drawRoundRect(fill, Offset.Zero, Size(w, h), r)
        val edge = 1.dp.toPx()
        drawRoundRect(
            color = lightEdge.copy(alpha = 0.7f),
            topLeft = Offset(edge / 2f, edge / 2f),
            size = Size(w - edge, h - edge),
            cornerRadius = r,
            style = Stroke(edge),
        )
    }
}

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
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        // Control Room: square frames with a hairline edge. Only the round controls keep their curve.
        val corner = if (radius >= 20.dp) radius else 0.dp
        val edge = MaterialTheme.colorScheme.outlineVariant
        return@composed background(fill, RoundedCornerShape(corner)).border(1.dp, edge, RoundedCornerShape(corner))
    }
    if (LocalStyle.current == Style.SOFT) return@composed softRaised(fill, radius, offset)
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
