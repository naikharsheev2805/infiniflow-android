package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

/**
 * The Voice Console signature: a row of bars that shows the shape of a voice. It is decoration only.
 * It never reads the microphone, and it never changes what the app does.
 */
@Composable
fun VoiceWaveform(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp)) {
        val count = 36
        val slot = size.width / count
        for (i in 0 until count) {
            val h = size.height * (0.18f + 0.82f * abs(sin(i * 0.55f) * sin(i * 0.17f + 1f)))
            val x = slot * i + slot / 2f
            drawLine(color.copy(alpha = 0.85f), Offset(x, (size.height - h) / 2f), Offset(x, (size.height + h) / 2f), slot * 0.4f, StrokeCap.Round)
        }
    }
}
