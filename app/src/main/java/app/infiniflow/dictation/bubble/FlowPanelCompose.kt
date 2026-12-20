package app.infiniflow.dictation.bubble

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The FlowPanel in Compose. Draws from [PanelState]. Step A: hidden until Step B switches it on. */
@Composable
internal fun FlowPanelCompose() {
    val ink = Color(PanelState.ink)
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(text = PanelState.label, color = ink, fontSize = 14.sp)
            Spacer(modifier = Modifier.padding(horizontal = 8.dp))
            Text(text = PanelState.timer, color = ink, fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = PanelState.result, color = ink, fontSize = 16.sp)
        if (PanelState.learn.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = PanelState.learn, color = ink, fontSize = 14.sp)
        }
    }
}
