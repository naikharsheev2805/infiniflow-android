package app.infiniflow.dictation.ime

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.inputmethodservice.InputMethodService
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.audio.Recorder

/**
 * A keyboard with a dictation mic. Once it is chosen as the keyboard, it shows in every text field.
 * Tap the mic to start, tap again to stop. The words are cleaned up and typed into the field.
 */
class DictationKeyboardService : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Recorder()
    private var listening = false
    private var busy = false
    private var status: TextView? = null
    private var micButton: Button? = null

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(17, 20, 24))
            setPadding(24, 20, 24, 20)
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            text = "Tap the mic and speak"
        }
        root.addView(status)

        micButton = Button(this).apply {
            text = "Mic"
            setOnClickListener { toggle() }
        }
        root.addView(micButton)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "Space"
            setOnClickListener { currentInputConnection?.commitText(" ", 1) }
        })
        row.addView(Button(this).apply {
            text = "Delete"
            setOnClickListener { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
        })
        row.addView(Button(this).apply {
            text = "Enter"
            setOnClickListener { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
        })
        row.addView(Button(this).apply {
            text = "Keyboards"
            setOnClickListener {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }
        })
        root.addView(row)
        return root
    }

    override fun onFinishInput() {
        super.onFinishInput()
        // The field went away mid-take: stop listening and drop the audio.
        if (listening) {
            recorder.stop()
            listening = false
            setButton("Mic")
        }
    }

    private fun toggle() {
        if (busy) return
        if (listening) stopAndType() else startListening()
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Allow the microphone in the InfiniFlow app first, then try again.")
            return
        }
        if (!recorder.start()) {
            say("The microphone is busy. Try again in a moment.")
            return
        }
        listening = true
        setButton("Stop")
        say("Listening... tap Stop when you finish.")
    }

    private fun stopAndType() {
        val samples = recorder.stop()
        listening = false
        busy = true
        setButton("Mic")
        say("Transcribing...")
        Thread {
            try {
                val raw = AsrRouter.transcribe(applicationContext, samples, Settings.language)
                val result = Dictation.finish(applicationContext, raw, samples, Dictation.styleFor(null))
                val text = result.cleaned.ifBlank { result.raw }.trim()
                main.post {
                    if (text.isNotEmpty()) currentInputConnection?.commitText("$text ", 1)
                    say(if (text.isEmpty()) "Nothing was heard." else "Typed. Tap the mic for more.")
                }
            } catch (t: Throwable) {
                main.post { say("Couldn't transcribe: ${(t.message ?: t.javaClass.simpleName).take(160)}") }
            } finally {
                busy = false
            }
        }.start()
    }

    private fun setButton(label: String) {
        main.post { micButton?.text = label }
    }

    private fun say(message: String) {
        main.post { status?.text = message }
    }
}
