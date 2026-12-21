package app.infiniflow.dictation.bubble

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/** Brand colours, from the InfiniFlow brand sheet. */
private object Brand {
    val coral = Color(0xFFF36B4B)
    val orange = Color(0xFFF07832)
    val amber = Color(0xFFF59A3D)
    val golden = Color(0xFFFFB45C)
    val charcoal = Color(0xFF242222)
    val paperDark = Color(0xFF1E1D1D)
    val paperLight = Color(0xFFFBF8F4)
    val muted = Color(0xFF8A847C)
}

/** The FlowPanel in Compose: the brand waveform, the live text, and the same buttons as before. */
@Composable
internal fun FlowPanelCompose() {
    val dark = PanelState.dark
    val ink = Color(PanelState.ink)
    val surface = if (dark) Brand.paperDark else Brand.paperLight
    val mode = PanelState.mode

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(surface)
            .border(1.dp, Brand.coral.copy(alpha = 0.25f), RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Header: the state label on the left, the timer on the right
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (mode == "LEARN") "Learn a word" else PanelState.label,
                color = Brand.coral,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(text = PanelState.timer, color = Brand.muted, fontSize = 13.sp)
        }

        if (mode == "LISTEN") {
            Spacer(modifier = Modifier.height(10.dp))
            Waveform(level = PanelState.level)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (mode == "LEARN") PanelState.learn else PanelState.result,
            color = ink,
            fontSize = 16.sp,
            lineHeight = 24.sp
        )

        if (mode == "LEARN" && PanelState.learn.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Yes, always", primary = true, onClick = PanelState.onAcceptLearn)
                Spacer(modifier = Modifier.size(10.dp))
                Chip("Not now", primary = false, onClick = PanelState.onDismissLearn)
            }
        }

        if (mode == "LISTEN") {
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StopButton(onClick = PanelState.onStop)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Cancel",
                    color = Brand.muted,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { PanelState.onCancel() }.padding(8.dp)
                )
            }
        }

        if (mode == "RESULT") {
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Copy", primary = false, onClick = PanelState.onCopy)
                Spacer(modifier = Modifier.size(10.dp))
                Chip("Done", primary = true, onClick = PanelState.onDone)
            }
        }
    }
}

/** Eleven rounded lines that rise and fall with the voice, as in the brand's waveform motif. */
@Composable
private fun Waveform(level: Float) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase: Float by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val brush = Brush.horizontalGradient(listOf(Brand.coral, Brand.amber, Brand.golden))
    Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
        val count = 14
        val slot = size.width / count
        val lineW = slot * 0.5f
        val amp = (0.2f + 0.8f * level.coerceIn(0f, 1f))
        for (i in 0 until count) {
            val wave = 0.5f + 0.5f * sin(phase + i * 0.7f)
            val h = (0.12f + 0.88f * amp * wave) * size.height
            val cx = slot * (i + 0.5f)
            drawRoundRect(
                brush = brush,
                topLeft = Offset(cx - lineW / 2, (size.height - h) / 2),
                size = Size(lineW, h),
                cornerRadius = CornerRadius(lineW / 2, lineW / 2)
            )
        }
    }
}

/** The orange stop button: the brand gradient, with a white square. */
@Composable
private fun StopButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Brand.coral, Brand.amber)))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.size(16.dp).background(Color.White, RoundedCornerShape(4.dp)))
    }
}

/** A pill button: solid coral for the main action, outlined for the other. */
@Composable
private fun Chip(text: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val base = Modifier.clip(shape).clickable { onClick() }
    if (primary) {
        Box(
            modifier = base.background(Brush.linearGradient(listOf(Brand.coral, Brand.amber)), shape)
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(text = text, color = Color.White, fontSize = 14.sp)
        }
    } else {
        Box(
            modifier = base.border(1.dp, Brand.muted.copy(alpha = 0.5f), shape)
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(text = text, color = Brand.muted, fontSize = 14.sp)
        }
    }
}
