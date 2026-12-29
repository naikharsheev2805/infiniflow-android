package app.infiniflow.dictation.asr

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.min

/**
 * On-device engine: a Whisper small.en pack run by sherpa-onnx. All audio is cut at pauses by Silero VAD first:
 * silence is never decoded, and the pack repeats itself on unbroken audio over ~30 s.
 *
 * Structure follows the Shruti Android sample (Apache-2.0, see NOTICE.md).
 * Language: the pack decides between its own language and English. It cannot be forced.
 */
class SherpaEngine(private val ctx: Context, packDir: File, pack: String, threads: Int = 2, language: String = "") : AsrEngine {
    override val id = "offline"
    override val onDevice = true

    /** The five languages SenseVoice was trained on. Any other language falls back to its own detection. */
    private val SENSE_VOICE_LANGS = setOf("zh", "en", "ja", "ko", "yue")

    private val dir = packDir.absolutePath
    private val recognizer = OfflineRecognizer(
        assetManager = null,
        config = OfflineRecognizerConfig(
            // Parakeet is a transducer, Whisper is an encoder-decoder. The pack name decides which.
            modelConfig = if (pack.startsWith("omnilingual")) {
                OfflineModelConfig(
                    omnilingual = OfflineOmnilingualAsrCtcModelConfig(model = "$dir/model.int8.onnx"),
                    tokens = "$dir/tokens.txt",
                    numThreads = threads,
                )
            } else if (pack.startsWith("sensevoice")) {
                OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = "$dir/model.int8.onnx",
                        language = if (language in SENSE_VOICE_LANGS) language else "auto",
                        useInverseTextNormalization = true,
                    ),
                    tokens = "$dir/tokens.txt",
                    numThreads = threads,
                )
            } else if (pack.startsWith("parakeet")) {
                OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = "$dir/encoder.int8.onnx",
                        decoder = "$dir/decoder.int8.onnx",
                        joiner = "$dir/joiner.int8.onnx",
                    ),
                    tokens = "$dir/tokens.txt",
                    numThreads = threads,
                    modelType = "nemo_transducer",
                )
            } else {
                OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = "$dir/encoder.int8.onnx",
                        decoder = "$dir/decoder.int8.onnx",
                        // Multilingual packs detect the language themselves (empty means auto). English packs stay English.
                        language = if (pack.endsWith("-multilingual")) language else "en",
                        task = "transcribe",
                    ),
                    tokens = "$dir/tokens.txt",
                    numThreads = threads,
                )
            },
        ),
    )

    /**
     * Every clip goes through the voice detector first, short ones too. Only the parts with speech are decoded.
     * Whisper invents text from silence and background noise (for example Hindi after the user stopped talking),
     * and it cannot tell that the audio had no speech in it. Silence never reaches the model now.
     */
    override fun transcribe(samples: FloatArray, language: String): String {
        return SpeechSplitter.segments(ctx, samples).map { decode(it) }.filter { it.isNotBlank() }.joinToString(" ")
    }

    /** One piece of speech up to ~30 s. */
    fun decode(samples: FloatArray): String {
        if (samples.isEmpty() || samples.all { abs(it) < 1e-4f }) return ""
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    fun release() = recognizer.release()

    companion object {
        const val SAMPLE_RATE = 16000
    }
}

/**
 * Feeds audio to Silero VAD in fixed windows and hands back each finished piece of speech.
 * Pieces never run past 28 s. Single-threaded.
 */
class SpeechSplitter(ctx: Context) {
    private val vad: Vad

    init {
        val vadFile = File(ctx.filesDir, "vad/silero_vad.onnx")
        if (!vadFile.exists()) {
            vadFile.parentFile?.mkdirs()
            try {
                ctx.assets.open("silero_vad.onnx").use { input -> vadFile.outputStream().use { input.copyTo(it) } }
            } catch (e: java.io.FileNotFoundException) {
                throw IOException("Voice detector missing from the app. Long recordings cannot be split.")
            }
        }
        vad = Vad(
            assetManager = null,
            config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = vadFile.absolutePath,
                    threshold = 0.5f,
                    minSilenceDuration = 0.25f,
                    minSpeechDuration = 0.25f,
                    windowSize = WINDOW,
                    maxSpeechDuration = 28f,
                ),
                sampleRate = SherpaEngine.SAMPLE_RATE,
                numThreads = 1,
            ),
        )
    }

    private val pending = FloatArray(WINDOW)
    private var filled = 0

    fun accept(samples: FloatArray, onSpeech: (FloatArray) -> Unit) {
        var i = 0
        while (i < samples.size) {
            val n = min(WINDOW - filled, samples.size - i)
            samples.copyInto(pending, filled, i, i + n)
            filled += n
            i += n
            if (filled == WINDOW) {
                vad.acceptWaveform(pending.copyOf())
                filled = 0
                drain(onSpeech)
            }
        }
    }

    fun finish(onSpeech: (FloatArray) -> Unit) {
        if (filled > 0) {
            pending.fill(0f, filled, WINDOW)
            vad.acceptWaveform(pending.copyOf())
            filled = 0
        }
        vad.flush()
        drain(onSpeech)
    }

    private fun drain(onSpeech: (FloatArray) -> Unit) {
        while (!vad.empty()) {
            onSpeech(vad.front().samples)
            vad.pop()
        }
    }

    fun release() = vad.release()

    companion object {
        const val WINDOW = 512

        /** The speech in [samples], cut into pieces at pauses. Empty when the audio holds no speech. */
        fun segments(ctx: Context, samples: FloatArray): List<FloatArray> {
            val pieces = mutableListOf<FloatArray>()
            val splitter = SpeechSplitter(ctx)
            try {
                var i = 0
                while (i < samples.size) {
                    val end = min(i + WINDOW, samples.size)
                    splitter.accept(samples.copyOfRange(i, end)) { pieces.add(it) }
                    i = end
                }
                splitter.finish { pieces.add(it) }
            } finally {
                splitter.release()
            }
            return pieces
        }
    }
}
