package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The keyboard panel. The blue button records while it is held; the status line says what is happening.
 * The three keys below are Delete, Enter and Switch.
 */
@Composable
fun KeyboardPanel(
    status: String,
    micLabel: String,
    onMicDown: () -> Unit,
    onMicUp: () -> Unit,
    onDelete: () -> Unit,
    onEnter: () -> Unit,
    onSwitch: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color(27, 27, 31))
            .padding(8.dp)
    ) {
        Text(
            status,
            color = Color(237, 237, 237),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 6.dp)
        )
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color(47, 111, 237))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        onMicDown()
                        tryAwaitRelease()
                        onMicUp()
                    })
                }
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(micLabel, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyboardKey("Delete", Modifier.weight(1f), onDelete)
            KeyboardKey("Enter", Modifier.weight(1f), onEnter)
            KeyboardKey("Switch", Modifier.weight(1f), onSwitch)
        }
    }
}

@Composable
private fun KeyboardKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .background(Color(54, 54, 60))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color(237, 237, 237), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}
