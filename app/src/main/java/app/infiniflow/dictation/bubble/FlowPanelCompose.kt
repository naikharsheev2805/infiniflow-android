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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.random.Random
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

/**
 * The FlowPanel in Compose. The listening controls sit at the top: cancel, the sound lines, and done.
 * No state label, and only one set of sound lines.
 */
@Composable
internal fun FlowPanelCompose() {
    val dark = PanelState.dark
    val ink = Color(PanelState.ink)
    val accent = Color(PanelState.accent)
    val surface = if (dark) Brand.paperDark else Brand.paperLight
    val mode = PanelState.mode

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(surface)
            // Dark theme: a soft accent edge. Light theme: a darker grey edge, so it reads on any wallpaper.
            .border(1.dp, if (dark) accent.copy(alpha = 0.3f) else Color(0xFF5E574F).copy(alpha = 0.45f), RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        if (mode == "LISTEN") {
            // Cancel, the sound lines, and done, at the top of the panel.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                RoundButton(
                    icon = Icons.Rounded.Close,
                    background = accent.copy(alpha = 0.16f),
                    tint = accent,
                    onClick = PanelState.onCancel
                )
                Spacer(modifier = Modifier.size(10.dp))
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .width(128.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Waveform(level = PanelState.level, accent = accent)
                }
                Spacer(modifier = Modifier.size(10.dp))
                RoundButton(
                    icon = Icons.Rounded.Check,
                    background = accent,
                    tint = Color.White,
                    onClick = PanelState.onStop
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                // Status dot: accent while listening, amber while working, red on error.
                val dotColour = when (PanelState.status) {
                    "listening" -> accent
                    "working" -> Color(0xFFF59A3D)
                    "error" -> Color(0xFFE45B43)
                    else -> Brand.muted
                }
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColour))
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = PanelState.timer, color = Brand.muted, fontSize = 13.sp)
            }
        }

        if (mode == "LEARN") {
            Text(text = PanelState.learn, color = ink, fontSize = 16.sp, lineHeight = 24.sp)
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Yes, always", primary = true, accent = accent, onClick = PanelState.onAcceptLearn)
                Spacer(modifier = Modifier.size(10.dp))
                Chip("Not now", primary = false, accent = accent, onClick = PanelState.onDismissLearn)
            }
        } else {
            WordFlow(text = PanelState.result, ink = ink)
        }

        if (PanelState.notice.isNotEmpty() && PanelState.error.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = PanelState.notice, color = Color(0xFFF59A3D), fontSize = 13.sp)
        }

        if (PanelState.error.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = PanelState.error, color = Color(0xFFE45B43), fontSize = 14.sp, lineHeight = 20.sp)
            if (PanelState.packMissing) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Download the InfiniFlow offline pack in Settings, so dictation keeps flowing when you're offline.",
                    color = Brand.muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Retry", primary = true, accent = accent, onClick = PanelState.onRetry)
                Spacer(modifier = Modifier.size(10.dp))
                Chip("Transcribe later", primary = false, accent = accent, onClick = PanelState.onLater)
            }
        }

        if (mode == "RESULT") {
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Copy", primary = false, accent = accent, onClick = PanelState.onCopy)
                Spacer(modifier = Modifier.size(10.dp))
                Chip("Done", primary = true, accent = accent, onClick = PanelState.onDone)
            }
        }
    }
}

/**
 * The sound lines, as in the classic panel: fourteen thin rounded lines. Each line picks its own
 * random height, and they ease towards it with the voice level. Taller in the middle.
 */
@Composable
private fun Waveform(level: Float, accent: Color) {
    val count = 14
    val goals = remember { FloatArray(count) }
    val lines = remember { FloatArray(count) }
    val currentLevel by rememberUpdatedState(level)
    var frame by remember { mutableIntStateOf(0) }

    // A new level arrives about every 90 ms: a random third of the lines pick a new target.
    LaunchedEffect(level) {
        for (i in 0 until count) {
            if (Random.nextFloat() < 0.35f) goals[i] = 0.35f + 0.4f * Random.nextFloat()
        }
    }
    // Every frame, the lines ease towards their targets.
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            val voice = (currentLevel * 2.5f).coerceIn(0f, 1f)
            for (i in 0 until count) lines[i] += (goals[i] * voice - lines[i]) * 0.3f
            frame++
        }
    }

    Canvas(modifier = Modifier.width(96.dp).height(28.dp)) {
        if (frame < 0) return@Canvas  // reading the frame counter makes the canvas redraw every frame
        val slot = size.width / count
        val lineW = slot * 0.45f
        val minH = size.height * 0.10f
        for (i in 0 until count) {
            val shape = 0.5f + 0.5f * sin(PI.toFloat() * (i + 0.5f) / count)
            val h = minH + (size.height - minH) * (lines[i] * shape).coerceIn(0f, 1f)
            val cx = slot * (i + 0.5f)
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - lineW / 2, (size.height - h) / 2),
                size = Size(lineW, h),
                cornerRadius = CornerRadius(lineW / 2, lineW / 2)
            )
        }
    }
}

/** The orange stop button: the brand gradient, with a white square. */
@Composable
private fun StopButton(accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(accent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.size(16.dp).background(Color.White, RoundedCornerShape(4.dp)))
    }
}

/** A round icon button. */
@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, background: Color, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(background)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** A pill button: solid coral for the main action, outlined for the other. */
@Composable
private fun Chip(text: String, primary: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val base = Modifier.clip(shape).clickable { onClick() }
    if (primary) {
        Box(
            modifier = base.background(accent, shape)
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


/**
 * The live text, one word at a time. Each new word fades in, with a short stagger, so a whole
 * sentence never appears at once.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WordFlow(text: String, ink: Color) {
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    val previous = remember { IntArray(1) }
    val base = previous[0]
    SideEffect { previous[0] = words.size }
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        words.forEachIndexed { index, word ->
            val delayMs = if (index >= base) (index - base) * 70L else 0L
            key(index) { FadeWord(word = word, ink = ink, delayMs = delayMs) }
        }
    }
}

@Composable
private fun FadeWord(word: String, ink: Color, delayMs: Long) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs)
        fade.animateTo(1f, tween(180))
    }
    Text(
        text = word,
        color = ink,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        modifier = Modifier.graphicsLayer { alpha = fade.value }
    )
}
