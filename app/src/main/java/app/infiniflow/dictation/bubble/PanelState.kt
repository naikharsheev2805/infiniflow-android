package app.infiniflow.dictation.bubble

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The FlowPanel's state. The service writes here, and the Compose panel draws from it.
 * Button actions are set by the service, so the Compose buttons do exactly what the old ones did.
 */
internal object PanelState {
    /** "LISTEN", "RESULT", "LEARN", or empty when the panel is closed. */
    var mode by mutableStateOf("")
    var label by mutableStateOf("Listening")
    var timer by mutableStateOf("0:00")
    var level by mutableStateOf(0f)
    var result by mutableStateOf("")
    var learn by mutableStateOf("")
    var ink by mutableStateOf(0xFF1C1B1F.toInt())
    /** The FlowDot's accent colour, so the panel's orange matches the dot. */
    var accent by mutableStateOf(0xFFF07832.toInt())
    /** True for a dark panel background, which is the case when the dot's ink is light. */
    var dark by mutableStateOf(false)

    var onStop: () -> Unit = {}
    var onCancel: () -> Unit = {}
    var onCopy: () -> Unit = {}
    var onDone: () -> Unit = {}
    var onAcceptLearn: () -> Unit = {}
    var onDismissLearn: () -> Unit = {}
    var onRetry: () -> Unit = {}
    var onLater: () -> Unit = {}

    /** "listening", "working", "error", or empty. Drives the small status dot. */
    var status by mutableStateOf("")
    /** Processing stage for the Control Room panel: 0 analysing, 1 fillers, 2 dictionary, 3 correcting, 4 finalising. */
    var stage by mutableStateOf(0)
    /** Drags the panel by a number of pixels. Set by the service. */
    var onDrag: (Float, Float) -> Unit = { _, _ -> }
    /** The error message, if a phrase could not be transcribed. Empty when there is none. */
    var error by mutableStateOf("")
    /** True when the offline pack is not installed, so the panel asks for it. */
    var packMissing by mutableStateOf(false)
    /** A short notice, such as a connection that has dropped and is being retried. */
    var notice by mutableStateOf("")
}
