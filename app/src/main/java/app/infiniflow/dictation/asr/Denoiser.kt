package app.infiniflow.dictation.asr

import android.content.Context
import android.util.Log
import app.infiniflow.dictation.bubble.FlowLog
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig

/**
 * Noise reduction before speech recognition. DPDFNet 8 (sherpa-onnx speech enhancement, 16 kHz, 3.5M parameters)
 * removes background noise, hum and room sound and keeps the voice. The model ships in the app's assets.
 * If the model cannot load or run on a clip, that clip's audio is used unchanged, so dictation still works.
 */
object Denoiser {
    private const val TAG = "Denoiser"
    private const val MODEL = "dpdfnet8.onnx"
    private const val SAMPLE_RATE = 16000

    private var engine: OfflineSpeechDenoiser? = null
    private var unavailable = false

    @Synchronized
    fun clean(ctx: Context, samples: FloatArray, rate: Int): FloatArray {
        if (rate != SAMPLE_RATE || samples.isEmpty() || unavailable) return samples
        return try {
            val e = engine ?: create(ctx).also { engine = it }
            val out = e.run(samples, SAMPLE_RATE).samples
            // A result that is far too short, or holds NaN, means the model failed on this clip: keep the original.
            if (out.size < samples.size / 2 || out.any { it.isNaN() }) {
                FlowLog.log("denoise: bad output (${out.size} for ${samples.size}), kept the original audio")
                samples
            } else {
                out
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Noise reduction skipped", t)
            FlowLog.log("denoise: skipped (${t.javaClass.simpleName}: ${t.message})")
            // If the model could not even load, stop trying until the app restarts.
            if (engine == null) unavailable = true
            samples
        }
    }

    private fun create(ctx: Context): OfflineSpeechDenoiser {
        val config = OfflineSpeechDenoiserConfig(
            model = OfflineSpeechDenoiserModelConfig(
                dpdfnet = OfflineSpeechDenoiserDpdfNetModelConfig(model = MODEL),
                numThreads = 2,
            )
        )
        return OfflineSpeechDenoiser(ctx.assets, config)
    }
}
