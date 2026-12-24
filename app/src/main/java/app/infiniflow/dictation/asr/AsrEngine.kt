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
    private var offlinePack: String? = null
    private val unloadLater = Runnable { synchronized(this) { offline?.release(); offline = null } }

    /** Returns the transcript. Throws IOException with a message the user can act on. */
    @Synchronized
    fun transcribe(ctx: Context, samples: FloatArray, language: String, rate: Int = 16000): String {
        return if (Settings.engine == "offline") {
            transcribeOffline(ctx, samples, language)
        } else {
            val key = Settings.groqKey
            if (!GroqClient.validKey(key)) throw IOException("Add your Groq key in InfiniFlow settings, or switch to the offline engine.")
            TextGuard.clean(GroqClient.transcribe(Wav.fromSamples(samples, rate), key, language))
        }
    }

    /** Frees the loaded offline model if it is [pack]. Called before that pack's files are deleted. */
    @Synchronized
    fun unloadOffline(pack: String) {
        if (offlinePack != pack) return
        main.removeCallbacks(unloadLater)
        offline?.release()
        offline = null
        offlinePack = null
    }

    /** Runs the on-device model, whatever the chosen engine is. Used when the internet stays down. */
    @Synchronized
    fun transcribeOffline(ctx: Context, samples: FloatArray, language: String): String {
        val pack = Settings.pack
        if (!ModelManager.isInstalled(ctx, pack)) {
            throw IOException("The offline model is not downloaded yet. Open InfiniFlow > Offline model.")
        }
        if (offline == null || offlinePack != pack) {
            offline?.release()
            offline = SherpaEngine(ctx, ModelManager.packDir(ctx, pack), pack)
            offlinePack = pack
        }
        val engine = offline!!
        main.removeCallbacks(unloadLater)
        main.postDelayed(unloadLater, 60_000L)
        return TextGuard.clean(engine.transcribe(samples, language))
    }

    /**
     * Halves the sample rate (16 kHz to 8 kHz) by averaging pairs of samples.
     * Half the data to send, which suits a weak link. Speech stays clear enough for the cloud model.
     */
    fun halveRate(samples: FloatArray): FloatArray =
        FloatArray(samples.size / 2) { i -> (samples[2 * i] + samples[2 * i + 1]) / 2f }
}
