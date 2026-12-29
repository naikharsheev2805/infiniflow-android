package app.infiniflow.dictation.ui.compose

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infiniflow.dictation.updates.Updates
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the Settings "Check for updates" row shows under its text: a progress indicator while a check runs,
 * then the time the last check finished. Classic uses a spinner; Control Room uses a terminal-style bar.
 */
@Composable
fun UpdateCheckStatus() {
    val checking = Updates.checking
    val last = Updates.lastChecked
    val style = LocalStyle.current
    Column(Modifier.padding(top = 4.dp)) {
        if (checking) {
            if (style == Style.CONTROL_ROOM) ControlRoomChecking() else ClassicChecking()
        } else if (last != 0L) {
            Text(
                "Last checked ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(last))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ClassicChecking() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Checking for updates…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ControlRoomChecking() {
    // A lit cell sweeps along the bar. It repeats every 1.2 s, so the bar keeps moving while the check runs.
    val cells = 10
    val phase by rememberInfiniteTransition(label = "checking").animateFloat(
        initialValue = 0f,
        targetValue = cells.toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    val lit = phase.toInt().coerceIn(0, cells - 1)
    val bar = (0 until cells).joinToString("") { if (it == lit) "■" else "□" }
    Text(
        "checking_ [$bar]",
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.primary
    )
}
