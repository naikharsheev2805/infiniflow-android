package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CRC_LINE = Color(0xFF4A4C46)
private val CRC_MUTED = Color(0xFF6F7068)
private val CRC_DIM = Color(0xFF2A2C28)

/** A switch. In Control Room it is a bracket tag: [ ON ] or [ OFF ]. Other styles keep the Material switch. */
@Composable
fun FlowSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: a square track with a thick edge. On, it is filled red with a round thumb.
        val scheme = MaterialTheme.colorScheme
        val edge = if (enabled) scheme.onSurface else scheme.outlineVariant
        Box(
            modifier
                .size(width = 52.dp, height = 28.dp)
                .border(2.dp, edge)
                .background(if (checked) scheme.primary else Color.Transparent)
                .clickable(enabled = enabled) { onCheckedChange(!checked) }
                .padding(4.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.size(16.dp).background(if (checked) scheme.onPrimary else edge, CircleShape))
        }
        return
    }
    if (LocalStyle.current != Style.CONTROL_ROOM) {
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
        return
    }
    Text(
        if (checked) "[ ON ]" else "[ OFF ]",
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        color = if (checked) MaterialTheme.colorScheme.primary else CRC_MUTED,
        modifier = modifier
            .border(1.dp, CRC_LINE)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

/** A slider. In Control Room it is a row of rectangular segments you tap or drag. Other styles keep the Material slider. */
@Composable
fun FlowSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: a thin flat track with a square thumb, both in the primary colour.
        val scheme = MaterialTheme.colorScheme
        val ink = if (enabled) scheme.primary else scheme.outlineVariant
        val span = valueRange.endInclusive - valueRange.start
        val fraction = if (span <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
        fun setAt(x: Float, width: Float) {
            if (!enabled || width <= 0f) return
            onValueChange(valueRange.start + (x / width).coerceIn(0f, 1f) * span)
        }
        Canvas(
            modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { setAt(it.x, size.width.toFloat()) }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures { change, _ -> setAt(change.position.x, size.width.toFloat()) }
                }
        ) {
            val mid = size.height / 2f
            val track = 4.dp.toPx()
            drawRect(scheme.outline, Offset(0f, mid - track / 2f), Size(size.width, track))
            val x = size.width * fraction
            drawRect(ink, Offset(0f, mid - track / 2f), Size(x, track))
            val thumb = 16.dp.toPx()
            drawRect(ink, Offset(x - thumb / 2f, mid - thumb / 2f), Size(thumb, thumb))
        }
        return
    }
    if (LocalStyle.current != Style.CONTROL_ROOM) {
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, modifier = modifier, enabled = enabled)
        return
    }
    val lit = MaterialTheme.colorScheme.primary
    val span = valueRange.endInclusive - valueRange.start
    val fraction = if (span <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val segments = 24
    fun setAt(x: Float, width: Float) {
        if (!enabled || width <= 0f) return
        onValueChange(valueRange.start + (x / width).coerceIn(0f, 1f) * span)
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(valueRange) {
                detectTapGestures { setAt(it.x, size.width.toFloat()) }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ -> setAt(change.position.x, size.width.toFloat()) }
            }
    ) {
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (segments - 1)) / segments
        for (i in 0 until segments) {
            val on = (i + 0.5f) / segments <= fraction
            drawRect(if (on) lit else CRC_DIM, Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}
