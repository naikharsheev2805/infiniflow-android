package app.infiniflow.dictation.bubble

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The FlowPanel's state. The service writes here wherever it writes to the panel's views,
 * so the Compose panel shows the same thing. Step A: the views still show the panel; this only mirrors them.
 */
internal object PanelState {
    var label by mutableStateOf("Listening")
    var timer by mutableStateOf("0:00")
    var level by mutableStateOf(0f)
    var result by mutableStateOf("")
    var learn by mutableStateOf("")
    var ink by mutableStateOf(0xFF1C1B1F.toInt())
}
