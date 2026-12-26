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

    @Synchronized
    fun clean(ctx: Context, prompt: String): String? {
        if (!ModelManager.isInstalled(ctx, pack())) return null
        val file = ModelManager.requiredFiles(ctx, pack()).first()
        val model = engine ?: LlmInference.createFromOptions(
            ctx.applicationContext,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(java.io.File(ModelManager.packDir(ctx, pack()), file).absolutePath)
                .setMaxTokens(1024)
                .build()
        ).also { engine = it }
        main.removeCallbacks(unloadLater)
        main.postDelayed(unloadLater, 60_000L)

        val session = LlmInferenceSession.createFromOptions(
            model,
            LlmInferenceSession.LlmInferenceSessionOptions.builder()
                .setTemperature(0.2f)
                .setTopK(40)
                .build()
        )
        session.use { s ->
            s.addQueryChunk(prompt)
            return s.generateResponse().trim()
        }
    }

    @Synchronized
    fun unload() {
        engine?.close()
        engine = null
    }
}
