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
    private var offlineLang = ""
    private var offlinePack: String? = null
    private val unloadLater = Runnable { synchronized(this) { offline?.release(); offline = null } }

    /** Returns the transcript. Throws IOException with a message the user can act on. */
    fun transcribe(ctx: Context, samples: FloatArray, language: String, rate: Int = 16000): String {
        // Every route ends here. Letters from writing systems the user did not pick are removed, whichever engine wrote them.
        return TextGuard.stripForeign(route(ctx, samples, language, rate), Settings.languages)
    }

    private fun route(ctx: Context, samples: FloatArray, language: String, rate: Int): String {
        // Noise comes out first, so the voice detector and the recognizer hear the voice on its own.
        val quiet = Denoiser.clean(ctx, samples, rate)
        if (Settings.engine == "offline") return transcribeOffline(ctx, quiet, language)
        // Only speech goes to the cloud, and to the on-device fallback. Silence and background noise make the
        // model invent text in other languages, and a clip with no speech is not sent at all.
        val speech = if (rate == SherpaEngine.SAMPLE_RATE) speechOnly(ctx, quiet) else quiet
        if (speech.isEmpty()) return ""
        val key = Settings.groqKey
        if (!GroqClient.validKey(key)) throw IOException("Add your Groq key in InfiniFlow settings, or switch to the offline engine.")
        // Groq said it is busy: stop calling it for a minute, so the retries do not keep the limit full.
        if (System.currentTimeMillis() < cloudPausedUntil) {
            return offlineOrThrow(ctx, speech, language, "Groq is busy, paused for a minute.")
        }
        val wav = Wav.fromSamples(speech, rate)
        var last: IOException? = null
        // Two cloud tries. If both fail, the on-device model takes over when one is installed.
        for (attempt in 0 until 2) {
            try {
                return fittingCloud(wav, key, language)
            } catch (e: IOException) {
                last = e
                if (e.message?.contains("(429)") == true) {
                    cloudPausedUntil = System.currentTimeMillis() + 60_000L
                    break
                }
                if (attempt == 0) Thread.sleep(1000L)
            }
        }
        return offlineOrThrow(ctx, speech, language, "Cloud dictation failed twice (${last?.message ?: "unknown error"}).")
    }

    /**
     * Cloud speech in the languages the user picked. With several languages, auto-detect often guesses
     * a language the user never speaks (Korean from background noise). So if the first answer is in a
     * writing system the user did not pick, ask again for each chosen language and keep the first that fits.
     */
    private fun fittingCloud(wav: ByteArray, key: String, language: String): String {
        val picked = Settings.languages.ifEmpty { setOf("en") }
        val first = TextGuard.clean(GroqClient.transcribe(wav, key, if (picked.size == 1) picked.first() else "auto"))
        if (TextGuard.fitsLanguages(first, picked)) return first
        for (lang in picked.sortedBy { it == "en" }) {
            val again = TextGuard.clean(GroqClient.transcribe(wav, key, lang))
            if (TextGuard.fitsLanguages(again, picked)) return again
        }
        // Nothing fits: keep the words that do, and drop the foreign letters.
        return TextGuard.stripForeign(first, picked)
    }

    /** Until this time, cloud calls are skipped (Groq asked us to slow down). */
    @Volatile private var cloudPausedUntil = 0L

    /**
     * The speech in the clip, joined with a fifth of a second of pause between pieces. Empty if there is no speech.
     * If the voice detector is missing from the build, the whole clip is kept.
     */
    private fun speechOnly(ctx: Context, samples: FloatArray): FloatArray {
        val parts = try {
            SpeechSplitter.segments(ctx, samples)
        } catch (e: IOException) {
            return samples
        }
        if (parts.isEmpty()) return FloatArray(0)
        val gap = SherpaEngine.SAMPLE_RATE / 5
        val out = FloatArray(parts.sumOf { it.size } + gap * (parts.size - 1))
        var at = 0
        parts.forEachIndexed { k, part ->
            if (k > 0) at += gap
            part.copyInto(out, at)
            at += part.size
        }
        return out
    }

    private fun offlineOrThrow(ctx: Context, samples: FloatArray, language: String, reason: String): String {
        if (ModelManager.speechPackFor(ctx, Settings.languages) != null) return transcribeOffline(ctx, samples, language)
        throw IOException("$reason Download an offline model in Settings to dictate without the connection.")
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
        val pack = ModelManager.speechPackFor(ctx, Settings.languages)
            ?: throw IOException("No offline model fits your languages. Download one in Settings.")
        // One language picked: tell Whisper which one to expect, so it cannot drift into another script.
        // Several picked: empty means Whisper detects it, and the script check keeps only the picked ones.
        val lang = Settings.languages.singleOrNull()?.takeIf { it.isNotBlank() && it != "auto" } ?: ""
        if (offline == null || offlinePack != pack || offlineLang != lang) {
            offline?.release()
            offline = SherpaEngine(ctx, ModelManager.packDir(ctx, pack), pack, language = lang)
            offlinePack = pack
            offlineLang = lang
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
