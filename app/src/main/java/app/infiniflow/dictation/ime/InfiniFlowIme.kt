package app.infiniflow.dictation.ime

import android.Manifest
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.audio.Recorder
import app.infiniflow.dictation.ui.compose.ComposeHost
import app.infiniflow.dictation.ui.compose.KeyboardPanel
import java.util.concurrent.Executors

/**
 * The keyboard. Hold the blue button, speak, release: the text is written into the focused field.
 * The panel is Jetpack Compose. Recording uses the microphone permission granted to the InfiniFlow app.
 */
class InfiniFlowIme : InputMethodService() {

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Recorder()
    private val host = ComposeHost()
    private var recording = false

    private var status by mutableStateOf("Hold the mic and speak")
    private var micLabel by mutableStateOf("Hold to talk")

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        host.create()
    }

    override fun onCreateInputView(): View {
        return ComposeView(this).apply {
            host.attach(this)
            setContent {
                KeyboardPanel(
                    status = status,
                    micLabel = micLabel,
                    onMicDown = ::beginRecording,
                    onMicUp = ::endRecording,
                    onDelete = { currentInputConnection?.deleteSurroundingText(1, 0) },
                    onEnter = { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) },
                    onSwitch = { switchToPreviousInputMethod() }
                )
            }
        }
    }

    private fun setStatus(msg: String) {
        status = msg
    }

    private fun beginRecording() {
        if (recording) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Open InfiniFlow and allow the microphone")
            return
        }
        if (!recorder.start()) {
            setStatus("Microphone is busy. Try again.")
            return
        }
        recording = true
        micLabel = "Release to stop"
        setStatus("Listening...")
    }

    private fun endRecording() {
        if (!recording) return
        recording = false
        micLabel = "Hold to talk"
        val samples = recorder.stop()
        if (!Recorder.heardSomething(samples)) {
            setStatus("I didn't hear anything")
            return
        }
        setStatus("Working...")
        val style = Dictation.styleFor(currentInputEditorInfo?.packageName)
        val app = applicationContext
        worker.execute {
            try {
                val result = Dictation.process(app, samples, style)
                main.post {
                    if (result.cleaned.isBlank()) {
                        setStatus("Nothing to insert")
                    } else {
                        currentInputConnection?.commitText(result.cleaned + " ", 1)
                        setStatus("Inserted")
                    }
                }
            } catch (e: Exception) {
                main.post { setStatus(e.message ?: "Something went wrong") }
            }
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        if (recording) {
            recording = false
            recorder.stop()
            micLabel = "Hold to talk"
        }
    }

    override fun onDestroy() {
        host.destroy()
        worker.shutdown()
        super.onDestroy()
    }
}
