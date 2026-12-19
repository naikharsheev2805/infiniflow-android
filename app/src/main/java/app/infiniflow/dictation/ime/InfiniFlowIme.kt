package app.infiniflow.dictation.ime

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.audio.Recorder
import java.util.concurrent.Executors

/**
 * The keyboard. Hold the blue button, speak, release: the text is written into the focused field.
 * Recording uses the microphone permission granted to the InfiniFlow app.
 */
class InfiniFlowIme : InputMethodService() {

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Recorder()
    private var recording = false
    private var status: TextView? = null
    private var mic: TextView? = null

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(27, 27, 31))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        status = TextView(this).apply {
            text = "Hold the mic and speak"
            setTextColor(Color.rgb(237, 237, 237))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        mic = TextView(this).apply {
            text = "Hold to talk"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(47, 111, 237))
            setPadding(dp(12), dp(18), dp(12), dp(18))
            setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> beginRecording()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endRecording()
                }
                true
            }
        }
        root.addView(mic, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        row.addView(key("Delete") { currentInputConnection?.deleteSurroundingText(1, 0) })
        row.addView(key("Enter") { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) })
        row.addView(key("Switch") { switchToPreviousInputMethod() })
        root.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return root
    }

    private fun key(label: String, onTap: () -> Unit): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(237, 237, 237))
        setBackgroundColor(Color.rgb(54, 54, 60))
        setPadding(dp(6), dp(12), dp(6), dp(12))
        setOnClickListener { onTap() }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
    }

    private fun setStatus(msg: String) {
        status?.text = msg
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
        mic?.text = "Release to stop"
        setStatus("Listening...")
    }

    private fun endRecording() {
        if (!recording) return
        recording = false
        mic?.text = "Hold to talk"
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

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        if (recording) {
            recording = false
            recorder.stop()
            mic?.text = "Hold to talk"
        }
    }

    override fun onDestroy() {
        recorder.stop()
        worker.shutdown()
        super.onDestroy()
    }
}
