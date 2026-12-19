package app.infiniflow.dictation.asr

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.audio.Wav
import app.infiniflow.dictation.models.ModelManager
import java.io.IOException

/**
 * One interface for every speech engine. The rest of the app only calls [AsrRouter.transcribe].
 * Audio is 16 kHz mono float samples in [-1, 1].
 */
interface AsrEngine {
    val id: String
    val onDevice: Boolean
    fun transcribe(samples: FloatArray, language: String): String
}

/**
 * Chooses the engine from settings. Only one on-device model is kept in memory, and it is
 * released after 60 seconds without use, so the phone's RAM stays free for other apps.
 */
object AsrRouter {
    private val main = Handler(Looper.getMainLooper())
    private var offline: SherpaEngine? = null
    private val unloadLater = Runnable { synchronized(this) { offline?.release(); offline = null } }

    /** Returns the transcript. Throws IOException with a message the user can act on. */
    @Synchronized
    fun transcribe(ctx: Context, samples: FloatArray, language: String): String {
        return if (Settings.engine == "offline") {
            val pack = Settings.pack
            if (!ModelManager.isInstalled(ctx, pack)) {
                throw IOException("The offline model is not downloaded yet. Open InfiniFlow > Offline model.")
            }
            val engine = offline ?: SherpaEngine(ctx, ModelManager.packDir(ctx, pack)).also { offline = it }
            main.removeCallbacks(unloadLater)
            main.postDelayed(unloadLater, 60_000L)
            engine.transcribe(samples, language)
        } else {
            val key = Settings.groqKey
            if (!GroqClient.validKey(key)) throw IOException("Add your Groq key in InfiniFlow settings, or switch to the offline engine.")
            GroqClient.transcribe(Wav.fromSamples(samples), key, language)
        }
    }
}
