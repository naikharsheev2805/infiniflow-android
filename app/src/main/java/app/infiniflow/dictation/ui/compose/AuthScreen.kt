package app.infiniflow.dictation.ui.compose

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.auth.Auth
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class AuthStep { CHOOSE, EMAIL, CODE }

/**
 * The first screen after the splash, until the user signs in or chooses guest. Google, or an email code
 * (or the link in the email) signs in. Everything moves in on one entrance, and steps slide between each other.
 */
@Composable
fun AuthScreen() {
    val ctx = LocalContext.current
    val cr = LocalStyle.current == Style.CONTROL_ROOM
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val gridInk = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val reduced = remember {
        AndroidSettings.Global.getFloat(ctx.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    // One entrance for the whole screen. Each piece follows it with a small delay (see staggered()).
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (reduced) enter.snapTo(1f) else enter.animateTo(1f, tween(1400, easing = FastOutSlowInEasing))
    }

    var step by remember { mutableStateOf(AuthStep.CHOOSE) }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorNonce by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val shake = remember { Animatable(0f) }

    // Leaving a step clears the message from the last one, and the field of the new step takes focus.
    LaunchedEffect(step) {
        Auth.error = ""
        if (step != AuthStep.CHOOSE) {
            delay(380)
            runCatching { focus.requestFocus() }
        }
    }

    // A wrong code shakes the cells, a few times, and quickly.
    LaunchedEffect(errorNonce) {
        if (errorNonce > 0) {
            for (v in listOf(-12f, 12f, -8f, 8f, -3f, 3f, 0f)) shake.animateTo(v, tween(55))
        }
    }

    // Typing the sixth digit checks the code straight away.
    LaunchedEffect(code) {
        if (code.length == 6 && !busy && step == AuthStep.CODE) {
            busy = true
            Auth.verifyEmailCode(email, code) { ok ->
                busy = false
                if (!ok) {
                    code = ""
                    errorNonce++
                }
            }
        }
    }

    fun sendCode() {
        if (busy) return
        val address = email.trim()
        if (!address.contains('@') || address.length < 5) {
            Auth.error = "Enter a valid email address."
            return
        }
        email = address
        busy = true
        Auth.sendEmailCode(address) { ok ->
            busy = false
            if (ok) {
                code = ""
                step = AuthStep.CODE
            }
        }
    }

    fun resendCode() {
        if (busy) return
        busy = true
        code = ""
        Auth.sendEmailCode(email) { busy = false }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                if (!cr) {
                    // Classic: the same faint paper grid as the rest of the app.
                    val cell = 28.dp.toPx()
                    var x = 0f
                    while (x < size.width) { drawLine(gridInk, Offset(x, 0f), Offset(x, size.height), 1f); x += cell }
                    var y = 0f
                    while (y < size.height) { drawLine(gridInk, Offset(0f, y), Offset(size.width, y), 1f); y += cell }
                }
            }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            InfinityMark(draw = enter.value)
            Spacer(Modifier.height(22.dp))
            Text(
                "InfiniFlow",
                fontFamily = if (cr) null else FriendlyFont,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineLarge,
                color = accent,
                modifier = Modifier.staggered(enter.value, 1)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Sign in to continue, or carry on as a guest.",
                style = MaterialTheme.typography.bodyLarge,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.staggered(enter.value, 2)
            )
            Spacer(Modifier.weight(1.2f))

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { it / 5 * dir } + fadeIn(tween(280)))
                        .togetherWith(
                            slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 5 * dir } + fadeOut(tween(200))
                        ) using SizeTransform(clip = false)
                },
                label = "auth-step"
            ) { current ->
                when (current) {
                    AuthStep.CHOOSE -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AuthButton(
                            label = "Continue with Google",
                            primary = true,
                            modifier = Modifier.staggered(enter.value, 3),
                            onClick = { Auth.startGoogle(ctx) }
                        )
                        AuthButton(
                            label = "Continue with email",
                            modifier = Modifier.staggered(enter.value, 4),
                            onClick = { step = AuthStep.EMAIL }
                        )
                        TextLink(
                            label = "Continue as guest",
                            modifier = Modifier.staggered(enter.value, 5).fillMaxWidth(),
                            onClick = { Auth.continueAsGuest() }
                        )
                    }

                    AuthStep.EMAIL -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            "Sign in with email",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        EmailField(
                            value = email,
                            focus = focus,
                            onChange = { email = it.replace(" ", "") },
                            onSend = { sendCode() }
                        )
                        AuthButton(
                            label = "Send code",
                            primary = true,
                            busy = busy,
                            onClick = { sendCode() }
                        )
                        TextLink(label = "Back", onClick = { step = AuthStep.CHOOSE })
                    }

                    AuthStep.CODE -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            "Enter your code",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "We sent a 6-digit code to $email. You can also tap the link in that email on this phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted,
                            textAlign = TextAlign.Center
                        )
                        CodeEntry(
                            code = code,
                            enabled = !busy,
                            focus = focus,
                            shakeX = shake.value,
                            onChange = { code = it }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextLink(label = "Resend code", onClick = { resendCode() })
                            TextLink(label = "Different email", onClick = { step = AuthStep.EMAIL })
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            AnimatedVisibility(
                visible = Auth.error.isNotEmpty(),
                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Text(
                    Auth.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** The infinity mark: it draws itself in, then breathes. A hard shadow sits under it, as on the app's frames. */
@Composable
private fun InfinityMark(draw: Float) {
    val accent = MaterialTheme.colorScheme.primary
    val breath = rememberInfiniteTransition(label = "breath")
    val pulse by breath.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    Canvas(Modifier.size(124.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }) {
        val a = size.width * 0.40f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = lemniscate(a, cx, cy, draw.coerceIn(0f, 1f))
        translate(left = 4.dp.toPx(), top = 4.dp.toPx()) { drawPath(path, BrutalShadow, style = stroke) }
        drawPath(path, accent, style = stroke)
    }
}

/** The infinity curve, traced up to [progress] (0 to 1) of the way round. */
private fun lemniscate(a: Float, cx: Float, cy: Float, progress: Float): Path {
    val path = Path()
    val steps = 180
    for (i in 0..steps) {
        val t = (2.0 * PI * progress * i / steps).toFloat()
        val d = 1f + sin(t) * sin(t)
        val x = cx + a * cos(t) / d
        val y = cy + a * sin(t) * cos(t) / d
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

/** Fades and rises one piece in, a little after the one before it. */
private fun Modifier.staggered(enter: Float, index: Int): Modifier = graphicsLayer {
    val p = ((enter - 0.18f - index * 0.12f) / 0.45f).coerceIn(0f, 1f)
    val eased = 1f - (1f - p) * (1f - p) * (1f - p)
    alpha = eased
    translationY = (1f - eased) * 36.dp.toPx()
}

/** A full-width button in the app's frame. The primary one is filled with the accent. Pressing it sinks slightly. */
@Composable
private fun AuthButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press"
    )
    val haptic = LocalHapticFeedback.current
    val fill = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val ink = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = source, indication = null, enabled = !busy) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Row(
            Modifier.fillMaxSize().brutal(fill = fill, radius = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (busy) {
                CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(label, style = MaterialTheme.typography.titleMedium, color = ink)
        }
    }
}

/** The email field, in the app's frame. The keyboard's Send button sends the code. */
@Composable
private fun EmailField(value: String, focus: FocusRequester, onChange: (String) -> Unit, onSend: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = ink),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .brutal(fill = MaterialTheme.colorScheme.surfaceContainer, radius = 16.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text("you@example.com", style = MaterialTheme.typography.titleMedium, color = muted)
                }
                inner()
            }
        }
    )
}

/** Six cells for the emailed code. Tapping them opens the keyboard; a wrong code shakes them. */
@Composable
private fun CodeEntry(code: String, enabled: Boolean, focus: FocusRequester, shakeX: Float, onChange: (String) -> Unit) {
    BasicTextField(
        value = code,
        onValueChange = { if (enabled) onChange(it.filter(Char::isDigit).take(6)) },
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.offset(x = shakeX.dp).focusRequester(focus),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in 0 until 6) {
                        CodeCell(
                            char = code.getOrNull(i)?.toString().orEmpty(),
                            active = enabled && i == minOf(code.length, 5)
                        )
                    }
                }
                // The real input sits on top, invisible, so taps on the cells open the keyboard.
                Box(Modifier.matchParentSize().alpha(0f)) { inner() }
            }
        }
    )
}

@Composable
private fun CodeCell(char: String, active: Boolean) {
    val edge by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(180),
        label = "edge"
    )
    val pop by animateFloatAsState(
        targetValue = if (char.isEmpty()) 1f else 1.06f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 450f),
        label = "pop"
    )
    val shape = if (LocalStyle.current == Style.CONTROL_ROOM) RectangleShape else RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(width = 42.dp, height = 56.dp)
            .graphicsLayer { scaleX = pop; scaleY = pop }
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .border(2.dp, edge, shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            char,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TextLink(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp)
    )
}
