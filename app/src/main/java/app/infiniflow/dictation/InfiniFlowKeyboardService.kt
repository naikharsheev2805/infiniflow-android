package app.infiniflow.dictation

import android.Manifest
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hold-free dictation keyboard. Tap the mic to start, tap again to stop;
 * the text is inserted at the cursor via commitText().
 */
class InfiniFlowKeyboardService : InputMethodService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recorder: Recorder? = null
    private var root: LinearLayout? = null
    private var status: TextView? = null
    private var micBtn: Button? = null
    private val keyBtns = mutableListOf<Button>()
    private var busy = false

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
    }

    override fun onDestroy() {
        recorder?.stop()
        recorder = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onFinishInput() {
        recorder?.stop()
        recorder = null
        super.onFinishInput()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Ambient re-reads the app you're in every time the keyboard appears.
        if (Prefs.ambient) Ambient.refresh(this) { paint(it) }
        else paint(Themes.resolve(Prefs.theme, this))
    }

    override fun onCreateInputView(): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 16)
        }
        root = r

        status = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            text = "Tap the mic and speak"
        }
        r.addView(status)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(keyBtn("🌐", 1f) { switchToPreviousInputMethod() })

        val mic = Button(this).apply {
            text = "🎙  Tap to talk"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f).apply {
                setMargins(6, 6, 6, 6)
            }
            setOnClickListener { toggleRec() }
        }
        micBtn = mic
        row.addView(mic)

        row.addView(keyBtn("⌫", 1f) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) })
        row.addView(keyBtn("⏎", 1f) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) })

        r.addView(row)
        paint(Themes.resolve(Prefs.theme, this))
        return r
    }

    /** Applies a palette to every view. Called on open and again after an Ambient refresh. */
    private fun paint(p: Palette) {
        root?.setBackgroundColor(p.bg)
        status?.setTextColor(p.mute)
        keyBtns.forEach {
            it.setBackgroundColor(p.card)
            it.setTextColor(p.ink)
        }
        micBtn?.setBackgroundColor(p.accent)
        micBtn?.setTextColor(0xFFFFFFFF.toInt())
    }

    private fun keyBtn(label: String, weight: Float, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
                setMargins(6, 6, 6, 6)
            }
            setOnClickListener { onClick() }
        }
        keyBtns.add(b)
        return b
    }

    private fun say(msg: String) { status?.text = msg }

    private fun toggleRec() {
        if (recorder != null) stopRec() else startRec()
    }

    private fun startRec() {
        if (busy) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Open InfiniFlow and allow the microphone first")
            return
        }
        if (!Groq.validKey(Prefs.groqKey)) {
            say("Add your Groq key in InfiniFlow Settings")
            return
        }
        val r = Recorder()
        if (!r.start()) { say("Microphone unavailable"); return }
        recorder = r
        micBtn?.text = "⏹  Tap to stop"
        say("Listening…")
    }

    private fun stopRec() {
        val r = recorder ?: return
        recorder = null
        micBtn?.text = "🎙  Tap to talk"
        r.stop()
        if (!r.heardSomething()) {
            say("Nothing heard")
            return
        }
        val wav = r.fullWav()
        val secs = (wav.size - 44) / 32000.0
        if (secs < 0.4) { say("Too short, tap stop after you speak"); return }

        // Read the selection on the main thread, before background work starts.
        val sel = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()

        busy = true
        say("Transcribing…")
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    Groq.transcribe(wav, Prefs.groqKey, Prefs.lang, Pipeline.hint())
                }
                if (raw.isBlank()) { say("Heard nothing. Check your microphone."); return@launch }

                say("Polishing…")
                val res = withContext(Dispatchers.IO) { Pipeline.run(raw, sel) }
                if (res == null) { say("Command Mode could not reach Groq. Check your key."); return@launch }
                if (res.text.isBlank()) { say(Pipeline.lastNote ?: "Heard nothing. Check your microphone."); return@launch }

                commit(res, raw, secs)
            } catch (e: Exception) {
                say("Something went wrong: ${e.message?.take(120) ?: e.javaClass.simpleName}")
            } finally {
                busy = false
            }
        }
    }

    private fun commit(res: Out, raw: String, secs: Double) {
        val ic = currentInputConnection
        if (ic == null) { say("Tap into a text field first"); return }
        // commitText replaces any selection, which is how Command Mode rewrites in place.
        ic.commitText(res.text, 1)
        if (res.enter) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        Prefs.addHistory(
            Hist(System.currentTimeMillis(), raw, res.text, Pipeline.words(res.text), secs, Prefs.mode)
        )
        say("Pasted ${Pipeline.words(res.text)} words")
    }
}
