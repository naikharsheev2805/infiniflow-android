package app.infiniflow.dictation

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Records 16 kHz mono 16-bit PCM. Keeps the whole recording for the final transcription,
 * and also hands out chunks for live text. [level] drives the island's bars.
 */
class Recorder {
    private val rate = 16000
    private val pending = ByteArrayOutputStream()   // audio not yet handed out as a live chunk
    private val all = ByteArrayOutputStream()        // the complete recording
    private var rec: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    /** Loudest sample heard in this recording, 0 to 32767. */
    @Volatile var peakAmp: Int = 0
        private set

    /** False when the recording is essentially silent. Whisper invents text for silence, so don't send it. */
    fun heardSomething(): Boolean = peakAmp >= 1200

    /** Loudness of the most recent buffer, 0 to 1. */
    @Volatile var level: Float = 0f
        private set

    @SuppressLint("MissingPermission") // the caller checks RECORD_AUDIO first
    fun start(): Boolean {
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }

        synchronized(pending) { pending.reset() }
        synchronized(all) { all.reset() }
        peakAmp = 0
        rec = r
        running = true
        r.startRecording()
        thread = Thread {
            val buf = ByteArray(3200)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    synchronized(pending) { pending.write(buf, 0, n) }
                    synchronized(all) { all.write(buf, 0, n) }
                    level = peak(buf, n)
                }
            }
        }.also { it.start() }
        return true
    }

    /** Stops recording. The complete audio stays available through [fullWav]. */
    fun stop() {
        running = false
        thread?.join(2000)
        rec?.let {
            try { it.stop() } catch (e: IllegalStateException) { }
            it.release()
        }
        rec = null
        level = 0f
    }

    /** Takes the audio recorded since the last call, as WAV, for a live chunk. Recording continues. */
    fun drainWav(): ByteArray {
        val data = synchronized(pending) {
            val bytes = pending.toByteArray()
            pending.reset()
            bytes
        }
        return wav(data)
    }

    /** The complete recording as WAV. Use this for the final transcription. */
    fun fullWav(): ByteArray = wav(synchronized(all) { all.toByteArray() })

    private fun peak(buf: ByteArray, n: Int): Float {
        var m = 0
        var i = 0
        while (i + 1 < n) {
            val s = (buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)
            val a = if (s < 0) -s else s
            if (a > m) m = a
            i += 2
        }
        if (m > peakAmp) peakAmp = m
        return (m / 12000f).coerceIn(0f, 1f)
    }

    private fun wav(data: ByteArray): ByteArray {
        val b = ByteBuffer.allocate(44 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data.size).put(data)
        return b.array()
    }
}
