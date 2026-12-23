package app.infiniflow.dictation.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/** Records 16 kHz mono 16-bit PCM. The caller must already hold RECORD_AUDIO. */
class Recorder {
    private val rate = 16000
    private val out = ByteArrayOutputStream()
    private var rec: AudioRecord? = null
    /** True while this recorder is counted as using the microphone. */
    private var indicated = false
    private var thread: Thread? = null
    // Each start() makes a new session. A reader thread keeps going only while its own session is current,
    // so an old microphone handle can never keep recording after a newer one has started or stopped.
    @Volatile private var session: Any? = null

    /** Called on the recorder thread each time a phrase ends (a pause after speech). Bytes are 16-bit PCM. */
    @Volatile var onPhrase: ((ByteArray) -> Unit)? = null

    /** Short phrases only while the connection is weak. Normal dictation uses longer phrases, which are faster to finish. */
    @Volatile var fastCut: Boolean = false

    /** Samples already handed out as phrases. What is left after stop() is the last phrase. */
    @Volatile var committedSamples = 0
        private set
    private var phraseStart = 0
    private var speaking = false
    private var quietMs = 0

    /** Loudness of the latest buffer, 0 to 1, for a level meter. */
    @Volatile var level: Float = 0f
        private set

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        // Close anything still open from an earlier take before opening the microphone again.
        stop()
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return false
        }
        synchronized(out) { out.reset() }
        phraseStart = 0
        committedSamples = 0
        speaking = false
        quietMs = 0
        rec = r
        val me = Any()
        session = me
        r.startRecording()
        thread = Thread {
            val buf = ByteArray(3200)
            while (session === me) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    synchronized(out) { out.write(buf, 0, n) }
                    level = peakOf(buf, n)
                    track(buf, n)
                }
            }
        }.also { it.start() }
        indicated = true
            MicIndicator.begin()
            return true
    }

    /** Stops and returns everything recorded, as float samples in [-1, 1]. */
    fun stop(): FloatArray {
        if (indicated) { indicated = false; MicIndicator.end() }
        session = null
        thread?.join(2000)
        thread = null
        // Always release the microphone, even if the reader thread was slow to finish.
        rec?.let {
            try { it.stop() } catch (_: IllegalStateException) {}
            try { it.release() } catch (_: Exception) {}
        }
        rec = null
        level = 0f
        val bytes = synchronized(out) { out.toByteArray() }
        val n = bytes.size / 2
        return FloatArray(n) { i ->
            val lo = bytes[2 * i].toInt() and 0xff
            val hi = bytes[2 * i + 1].toInt()
            ((hi shl 8) or lo).toShort() / 32768f
        }
    }

    /** Finds pauses: a phrase ends at a short pause (about 0.2 s) once it has half a second of speech, or after 6 seconds. */
    private fun track(buf: ByteArray, n: Int) {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < n) {
            val v = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xff)).toShort().toInt() / 32768.0
            sum += v * v
            count++
            i += 2
        }
        val loud = count > 0 && Math.sqrt(sum / count) > 0.012
        val ms = n / 32 // 16 kHz, two bytes per sample
        if (loud) {
            speaking = true
            quietMs = 0
        } else {
            quietMs += ms
        }
        val total = synchronized(out) { out.size() }
        val spanMs = (total - phraseStart) / 32
        // A phrase is cut at a short pause once it has at least half a second of speech,
        // or after a longer pause, or after six seconds.
        val cut = if (fastCut) {
            (quietMs >= 220 && spanMs >= 500) || quietMs >= 600 || spanMs >= 6000
        } else {
            (quietMs >= 450 && spanMs >= 1200) || quietMs >= 800 || spanMs >= 9000
        }
        if (speaking && cut) {
            val piece = synchronized(out) { out.toByteArray() }.copyOfRange(phraseStart, total)
            phraseStart = total
            committedSamples = total / 2
            speaking = false
            quietMs = 0
            onPhrase?.invoke(piece)
        }
    }

    private fun peakOf(b: ByteArray, n: Int): Float {
        var peak = 0
        var i = 0
        while (i + 1 < n) {
            val s = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)).toShort().toInt()
            val a = abs(s)
            if (a > peak) peak = a
            i += 2
        }
        return peak / 32768f
    }

    companion object {
        /** True when the take has real sound in it. Speech models invent text for silence, so skip those. */
        /** True when the phrase is loud enough to be speech: its overall loudness, not one loud click. */
        fun heardSomething(samples: FloatArray): Boolean {
            if (samples.isEmpty()) return false
            val rms = kotlin.math.sqrt(samples.sumOf { (it * it).toDouble() } / samples.size)
            return rms > 0.012 && samples.any { abs(it) > 0.05f }
        }
    }
}
