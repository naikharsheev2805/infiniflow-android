package app.infiniflow.dictation.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.infiniflow.dictation.models.ModelManager
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession

/**
 * On-device language model for the "device" cleanup engine. Runs only when the user chose it and the
 * Gemma pack is installed. The model is loaded on first use and unloaded after a minute idle.
 */
object LlmCleaner {
    /** The cleanup pack chosen in Settings, as listed in models/manifest.json. */
    fun pack(): String = app.infiniflow.dictation.Settings.cleanupModel

    /** Cleanup packs are the Gemma models. Speech packs never start with "gemma". */
    fun isCleanupPack(name: String): Boolean = name.startsWith("gemma")

    private val main = Handler(Looper.getMainLooper())
    private var engine: LlmInference? = null
    private val unloadLater = Runnable { unload() }

    /** Free memory the model needs before it is loaded. Below this, the rules clean up instead, so the app does not crash. */
    private const val MIN_FREE_BYTES = 1_200_000_000L

    /** Phones with less RAM than this unload the model straight after each use, so it does not stay in memory. */
    private const val SMALL_PHONE_BYTES = 6_000_000_000L

    private fun freeBytes(ctx: Context): Long {
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem
    }

    /**
     * Runs the model on [prompt]. Any failure, including running out of memory, comes back as an
     * ordinary exception, so the caller can fall back to the rules instead of crashing the app.
     */
    @Synchronized
    fun clean(ctx: Context, prompt: String): String? {
        if (!ModelManager.isInstalled(ctx, pack())) return null
        val free = freeBytes(ctx)
        if (engine == null && free < MIN_FREE_BYTES) {
            throw IllegalStateException("Not enough free memory for the on-device model (${free / 1_000_000} MB free). Using the rules instead.")
        }
        try {
            val file = ModelManager.requiredFiles(ctx, pack()).first()
            val model = engine ?: LlmInference.createFromOptions(
                ctx.applicationContext,
                LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(java.io.File(ModelManager.packDir(ctx, pack()), file).absolutePath)
                    .setMaxTokens(1024)
                    .build()
            ).also { engine = it }
            main.removeCallbacks(unloadLater)

            val session = LlmInferenceSession.createFromOptions(
                model,
                LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTemperature(0.2f)
                    .setTopK(40)
                    .build()
            )
            val reply = session.use { s ->
                s.addQueryChunk(prompt)
                s.generateResponse().trim()
            }
            if (isSmallPhone(ctx)) unload() else main.postDelayed(unloadLater, 60_000L)
            return reply
        } catch (t: Throwable) {
            // Out-of-memory and native errors are not Exceptions; rewrap them so the caller's fallback runs.
            unload()
            throw IllegalStateException("On-device model failed: ${t.javaClass.simpleName}: ${(t.message ?: "").take(160)}", t)
        }
    }

    private fun isSmallPhone(ctx: Context): Boolean {
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem < SMALL_PHONE_BYTES
    }

    @Synchronized
    fun unload() {
        engine?.close()
        engine = null
    }
}
