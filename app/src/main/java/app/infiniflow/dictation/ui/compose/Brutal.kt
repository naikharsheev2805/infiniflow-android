package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A solid, offset shadow behind a rounded shape: the hard edge of the new style. */
fun Modifier.hardShadow(radius: Dp, offset: Dp = 4.dp, colour: Color = Color(0xFF111111)): Modifier = this.drawBehind {
    val o = offset.toPx()
    drawRoundRect(
        color = colour,
        topLeft = Offset(o, o),
        size = size,
        cornerRadius = CornerRadius(radius.toPx())
    )
}
