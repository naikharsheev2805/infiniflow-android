package app.infiniflow.dictation.orb

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Lightweight, Canvas-only FlowDot orb.
 *
 * This is a first-pass native Compose rendering: no bitmaps, shaders, 3D engine,
 * runtime blur, or external animation library required.
 */
enum class FlowOrbState {
    Idle, Listening, Processing, ResultReady, Error
}

private object FlowOrbPalette {
    val coral = Color(0xFFF36B4B)
    val orange = Color(0xFFF07832)
    val amber = Color(0xFFF59A3D)
    val peach = Color(0xFFFFB45C)
    val charcoal = Color(0xFF242222)
    val pale = Color(0xFFFFD2A1)
    val error = Color(0xFFE45B43)
}

/**
 * Draws an animated InfiniFlow-style orb.
 *
 * Suggested sizes:
 * - 48–56.dp inside a compact floating dot
 * - 64–76.dp for a larger expanded Flow Panel mark
 */
@Composable
fun FlowOrb(
    modifier: Modifier = Modifier,
    state: FlowOrbState = FlowOrbState.Idle,
    contentDescription: String? = null
) {
    val transition = rememberInfiniteTransition(label = "flow-orb")

    val speed = when (state) {
        FlowOrbState.Idle -> 1f
        FlowOrbState.Listening -> 1.45f
        FlowOrbState.Processing -> 1.2f
        FlowOrbState.ResultReady -> 0.72f
        FlowOrbState.Error -> 1f
    }

    val rotationA by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween((18000f / speed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring-a"
    )
    val rotationB by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween((26500f / speed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring-b"
    )
    val coreShift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((5200f / speed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core-flow"
    )
    val highlight by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween((7200f / speed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "highlight"
    )

    Canvas(modifier = modifier.clipToBounds()) {
        val side = min(size.width, size.height)
        if (side <= 0f) return@Canvas

        val c = Offset(size.width / 2f, size.height / 2f)
        val r = side * 0.315f
        val isError = state == FlowOrbState.Error
        val main = if (isError) FlowOrbPalette.error else FlowOrbPalette.orange
        val warm = if (isError) Color(0xFFFF9275) else FlowOrbPalette.peach

        // Ambient halo: several inexpensive translucent circles instead of blur.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(main.copy(alpha = 0.20f), main.copy(alpha = 0.07f), Color.Transparent),
                center = c,
                radius = r * 2.05f
            ),
            radius = r * 2.05f,
            center = c
        )

        // Rear orbital: an intentionally imperfect ellipse.
        drawOrbit(
            center = c,
            radiusX = r * 1.72f,
            radiusY = r * 0.57f,
            rotation = rotationA,
            wobble = 0.10f,
            color = FlowOrbPalette.peach,
            alpha = 0.58f,
            strokeWidth = side * 0.012f
        )

        // Spherical body.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFD3A0),
                    warm,
                    main,
                    Color(0xFF8F3D22),
                    FlowOrbPalette.charcoal
                ),
                center = Offset(c.x - r * 0.42f, c.y - r * 0.52f),
                radius = r * 1.78f
            ),
            radius = r,
            center = c
        )

        // Darker lower-right falloff adds a rounded, dimensional edge.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color(0x990F0D0C)),
                center = Offset(c.x + r * 0.55f, c.y + r * 0.58f),
                radius = r * 1.15f
            ),
            radius = r,
            center = c
        )

        // Internal flowing ribbon, clipped to the orb.
        val orbClip = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = c.x - r,
                    top = c.y - r,
                    right = c.x + r,
                    bottom = c.y + r
                )
            )
        }
        clipPath(orbClip) {
            rotate(degrees = coreShift * 7f, pivot = c) {
                val ribbon = Path().apply {
                    moveTo(c.x - r * 1.15f, c.y + r * 0.16f)
                    cubicTo(
                        c.x - r * 0.70f, c.y - r * 0.72f,
                        c.x - r * 0.24f, c.y + r * 0.76f,
                        c.x + r * 0.18f, c.y + r * 0.05f
                    )
                    cubicTo(
                        c.x + r * 0.55f, c.y - r * 0.58f,
                        c.x + r * 0.92f, c.y - r * 0.25f,
                        c.x + r * 1.18f, c.y - r * 0.56f
                    )
                }
                drawPath(
                    path = ribbon,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            FlowOrbPalette.coral.copy(alpha = 0.18f),
                            FlowOrbPalette.peach.copy(alpha = 0.95f),
                            FlowOrbPalette.orange.copy(alpha = 0.78f),
                            FlowOrbPalette.coral.copy(alpha = 0.22f)
                        ),
                        start = Offset(c.x - r, c.y),
                        end = Offset(c.x + r, c.y)
                    ),
                    style = Stroke(width = r * 0.24f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = ribbon,
                    color = Color(0xFFFFD7AA).copy(alpha = 0.55f),
                    style = Stroke(width = r * 0.025f, cap = StrokeCap.Round)
                )
            }

            // A small moving inner glow gives the core life without pulsing the orb.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        FlowOrbPalette.peach.copy(alpha = 0.28f + 0.12f * highlight),
                        Color.Transparent
                    ),
                    center = Offset(c.x + coreShift * r * 0.35f, c.y - r * 0.28f),
                    radius = r * 0.85f
                ),
                radius = r * 0.85f,
                center = Offset(c.x + coreShift * r * 0.35f, c.y - r * 0.28f)
            )
        }

        // Fine rim and a restrained specular highlight.
        drawCircle(
            color = FlowOrbPalette.pale.copy(alpha = 0.42f),
            radius = r,
            center = c,
            style = Stroke(width = side * 0.008f)
        )
        drawArc(
            color = Color.White.copy(alpha = 0.52f),
            startAngle = 205f + highlight * 7f,
            sweepAngle = 62f,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.88f, c.y - r * 0.88f),
            size = Size(r * 1.76f, r * 1.76f),
            style = Stroke(width = side * 0.018f, cap = StrokeCap.Round)
        )

        // Front orbital. A second angle and different eccentricity create depth.
        drawOrbit(
            center = c,
            radiusX = r * 1.58f,
            radiusY = r * 0.48f,
            rotation = rotationB,
            wobble = 0.16f,
            color = if (isError) FlowOrbPalette.error else FlowOrbPalette.orange,
            alpha = 0.92f,
            strokeWidth = side * 0.016f
        )
    }
}

/** Draws a subtly irregular, rotating orbital path. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOrbit(
    center: Offset,
    radiusX: Float,
    radiusY: Float,
    rotation: Float,
    wobble: Float,
    color: Color,
    alpha: Float,
    strokeWidth: Float
) {
    val path = Path().apply {
        moveTo(center.x - radiusX, center.y)
        cubicTo(
            center.x - radiusX * 0.92f, center.y - radiusY * (1f + wobble),
            center.x - radiusX * 0.20f, center.y - radiusY * (0.78f - wobble),
            center.x + radiusX * 0.08f, center.y - radiusY
        )
        cubicTo(
            center.x + radiusX * 0.92f, center.y - radiusY * (1f + wobble),
            center.x + radiusX * 1.08f, center.y + radiusY * 0.36f,
            center.x + radiusX * 0.45f, center.y + radiusY * 0.78f
        )
        cubicTo(
            center.x - radiusX * 0.22f, center.y + radiusY * (1f + wobble),
            center.x - radiusX * 1.12f, center.y + radiusY * 0.55f,
            center.x - radiusX, center.y
        )
    }
    rotate(degrees = rotation, pivot = center) {
        drawPath(
            path = path,
            color = color.copy(alpha = alpha * 0.22f),
            style = Stroke(width = strokeWidth * 2.8f, cap = StrokeCap.Round)
        )
        drawPath(
            path = path,
            color = color.copy(alpha = alpha),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}

/** Convenience preview wrapper. */
@Composable
fun FlowOrbPreview(
    state: FlowOrbState = FlowOrbState.Idle,
    size: Dp = 76.dp
) {
    Box(contentAlignment = Alignment.Center) {
        FlowOrb(
            modifier = Modifier.size(size),
            state = state
        )
    }
}

// ---------- AGSL version (Android 13 and up). The orb body, halo and flow are drawn by a pixel shader. ----------

private const val ORB_SHADER = """
uniform float2 size;
uniform float time;
uniform float radius;
uniform float4 mainColor;
uniform float4 warmColor;
uniform float4 paleColor;

half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 p = (coord - c) / radius;        // -1..1 across the orb
    float d = length(p);

    // Soft ambient halo, outside the orb only.
    float halo = smoothstep(2.05, 0.9, d) * 0.22;
    if (d >= 1.0) {
        return half4(half3(mainColor.rgb * halo), half(halo));
    }

    // Sphere normal and a warm key light from the upper left.
    float z = sqrt(max(0.0, 1.0 - d * d));
    float3 n = float3(p.x, -p.y, z);
    float3 L = normalize(float3(-0.5, -0.6, 0.7));
    float diff = clamp(dot(n, L), 0.0, 1.0);

    // Flowing internal light: slow, overlapping waves across the surface.
    float2 q = p * 2.2;
    float w = sin(q.x * 1.7 + time * 0.9) + sin(q.y * 2.1 - time * 0.7) + sin((q.x + q.y) * 1.3 + time * 0.5);
    float flow = 0.5 + 0.5 * sin(w * 1.2);
    float3 col = mix(mainColor.rgb, warmColor.rgb, flow * 0.6);
    col = col * (0.35 + 0.85 * diff);

    // A restrained specular highlight, and a darker rim so the edge feels rounded.
    float3 H = normalize(L + float3(0.0, 0.0, 1.0));
    float spec = pow(clamp(dot(n, H), 0.0, 1.0), 40.0);
    col += spec * paleColor.rgb * 0.7;
    col *= mix(1.0, 0.45, pow(d, 3.0));

    float edge = smoothstep(1.0, 0.97, d);
    return half4(half3(col * edge), half(edge));
}
"""

/**
 * The FlowOrb drawn with an AGSL pixel shader for the body, glow and flow, and the same orbital rings.
 * Needs Android 13 (API 33). Use [FlowOrb] on older phones.
 */
@androidx.annotation.RequiresApi(33)
@Composable
fun FlowOrbAgsl(
    modifier: Modifier = Modifier,
    state: FlowOrbState = FlowOrbState.Idle
) {
    val transition = rememberInfiniteTransition(label = "flow-orb-agsl")
    val speed = when (state) {
        FlowOrbState.Idle -> 1f
        FlowOrbState.Listening -> 1.45f
        FlowOrbState.Processing -> 1.2f
        FlowOrbState.ResultReady -> 0.72f
        FlowOrbState.Error -> 1f
    }
    val time by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween((1_000_000f / speed).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb-time"
    )
    val rotationA by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween((18000f / speed).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "ring-a"
    )
    val rotationB by transition.animateFloat(
        initialValue = 360f, targetValue = 0f,
        animationSpec = infiniteRepeatable(tween((26500f / speed).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "ring-b"
    )

    val shader = remember { android.graphics.RuntimeShader(ORB_SHADER) }
    val isError = state == FlowOrbState.Error
    val main = if (isError) FlowOrbPalette.error else FlowOrbPalette.orange
    val warm = if (isError) Color(0xFFFF9275) else FlowOrbPalette.peach

    Canvas(modifier = modifier.clipToBounds()) {
        val side = min(size.width, size.height)
        if (side <= 0f) return@Canvas
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = side * 0.315f

        // Rear orbit behind the body.
        drawOrbit(c, r * 1.72f, r * 0.57f, rotationA, 0.10f, FlowOrbPalette.peach, 0.58f, side * 0.012f)

        // Body, glow and flow from the shader, covering the whole canvas.
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("mainColor", main.red, main.green, main.blue, 1f)
        shader.setFloatUniform("warmColor", warm.red, warm.green, warm.blue, 1f)
        shader.setFloatUniform("paleColor", FlowOrbPalette.pale.red, FlowOrbPalette.pale.green, FlowOrbPalette.pale.blue, 1f)
        drawRect(brush = androidx.compose.ui.graphics.ShaderBrush(shader))

        // Front orbit in front of the body.
        drawOrbit(c, r * 1.58f, r * 0.48f, rotationB, 0.16f, if (isError) FlowOrbPalette.error else FlowOrbPalette.orange, 0.92f, side * 0.016f)
    }
}
