package app.infiniflow.dictation.ui.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infiniflow.dictation.R

/** The four looks of FlowDot: the idle orb, the icon shown when a text field is focused, the listening pill and the result card. */
enum class FlowState { DOT, ICON, LISTEN, RESULT }

private val FlowBg = Color(0xFF262624)
private val FlowInk = Color(0xFFF0EEE6)
private val FlowMute = Color(0xFFA8A49A)
private val FlowAccent = Color(0xFFD97757)
private val FlowHighlight = Color(0xFFF2B49A)
private val FlowTile = Color(0xFF171517)
private val FlowRim = Color(0x33F0EEE6)
private val OvershootEasing = androidx.compose.animation.core.CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/**
 * The whole FlowDot. Tap and drag are handled here; the service owns the state and the window.
 * [frame] changes every tick while listening so the bars keep moving.
 */
@Composable
fun FlowDotContent(
    state: FlowState,
    label: String,
    timer: String,
    level: Float,
    frame: Int,
    result: String,
    onTap: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onCopy: () -> Unit,
    onDone: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Cross-fade between the four looks instead of snapping.
        AnimatedContent(
            targetState = state,
            contentAlignment = Alignment.Center,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
            label = "flowdot"
        ) { s ->
            when (s) {
                FlowState.DOT -> Orb()
                FlowState.ICON -> IconTile()
                FlowState.LISTEN -> ListenPill(label, timer, level, frame)
                FlowState.RESULT -> ResultCard(result, onCopy, onDone)
            }
        }
    }
}

/** The idle orb: a lit sphere with a soft rim that breathes gently. */
@Composable
private fun Orb() {
    val transition = rememberInfiniteTransition(label = "orb")
    val breathe by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )
    val radius = with(LocalDensity.current) { 13.dp.toPx() }
    Box(
        Modifier
            .size(26.dp)
            .graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(FlowHighlight, FlowAccent, lerp(FlowAccent, FlowBg, 0.45f)),
                    radius = radius
                )
            )
            .border(1.dp, Color(0x66F0EEE6), CircleShape)
    )
}

/** The InfiniFlow mark on a dark tile, shown briefly when a text field gets focus. */
@Composable
private fun IconTile() {
    Box(
        Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(FlowTile)
            .padding(3.dp)
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** The frosted listening pill: a live dot, the label, nine bars that follow the voice, and the timer. Tap anywhere to stop. */
@Composable
private fun ListenPill(label: String, timer: String, level: Float, frame: Int) {
    val transition = rememberInfiniteTransition(label = "live")
    val live by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "live"
    )
    Row(
        Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(lerp(FlowBg, FlowAccent, 0.16f), FlowBg)))
            .border(1.dp, FlowRim, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer { alpha = live }
                .clip(CircleShape)
                .background(FlowHighlight)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = FlowInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(
            Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Bars(level, frame)
        }
        Text(timer, color = FlowMute, fontSize = 12.sp)
    }
}

/** Nine bars. Each wobbles on its own so the wave looks alive, scaled by the real loudness. */
@Composable
private fun Bars(level: Float, frame: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 9) {
            val wobble = 0.35f + 0.65f * (((i * 37 + frame) % 10) / 9f)
            val target = (0.18f + level * wobble * 1.2f).coerceIn(0.18f, 1f)
            val h by animateFloatAsState(targetValue = target, animationSpec = tween(90), label = "bar")
            Box(
                Modifier
                    .width(3.dp)
                    .height(16.dp * h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(FlowHighlight)
            )
        }
    }
}

/** The result card: the dictated text, with Copy and Done. */
@Composable
private fun ResultCard(text: String, onCopy: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(lerp(FlowBg, FlowAccent, 0.16f), FlowBg)))
            .border(1.dp, FlowRim, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Text(text, color = FlowInk, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowChip("Copy", onCopy)
            FlowChip("Done", onDone)
        }
    }
}

@Composable
private fun FlowChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(FlowAccent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
