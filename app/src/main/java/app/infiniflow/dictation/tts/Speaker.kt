package app.infiniflow.dictation.tts

import android.content.Context
import android.speech.tts.TextToSpeech

/** Reads a dictation aloud with the phone's own text-to-speech. Only used when Read back is on. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    @Synchronized
    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        val engine = tts
        if (engine == null) {
            // The engine starts asynchronously, so the first text waits for it.
            pending = text
            tts = TextToSpeech(ctx.applicationContext) { status ->
                synchronized(Speaker) {
                    ready = status == TextToSpeech.SUCCESS
                    val waiting = pending
                    pending = null
                    if (ready && waiting != null) tts?.speak(waiting, TextToSpeech.QUEUE_FLUSH, null, "infiniflow")
                }
            }
            return
        }
        if (ready) engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "infiniflow") else pending = text
    }
}
