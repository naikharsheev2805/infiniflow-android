package app.infiniflow.dictation.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteOrder

/** Decodes an audio file the system can play into the 16 kHz mono float samples the recogniser takes. */
object AudioDecode {

    const val TARGET_RATE = 16000
    private const val TIMEOUT_US = 10_000L

    /** Reads [uri] through the content resolver. Throws if there is no audio track or it cannot be decoded. */
    fun decode(ctx: Context, uri: Uri): FloatArray {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("Cannot open the audio")
        return pfd.use { fd ->
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(fd.fileDescriptor)
                val track = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: throw IllegalArgumentException("No audio track in this file")
                extractor.selectTrack(track)
                decodeTrack(extractor, extractor.getTrackFormat(track))
            } finally {
                extractor.release()
            }
        }
    }

    private fun decodeTrack(extractor: MediaExtractor, format: MediaFormat): FloatArray {
        val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IllegalArgumentException("Unknown audio type")
        val codec = MediaCodec.createDecoderByType(mime)
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        var floatPcm = false
        var resampler: Resampler? = null
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        floatPcm = out.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIndex >= 0 -> {
                        val buf = codec.getOutputBuffer(outIndex)
                        if (buf != null && info.size > 0) {
                            val r = resampler ?: Resampler(rate).also { resampler = it }
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.nativeOrder())
                            if (floatPcm) {
                                val fb = buf.asFloatBuffer()
                                repeat(fb.remaining() / channels) {
                                    var sum = 0f
                                    repeat(channels) { sum += fb.get() }
                                    r.push(sum / channels)
                                }
                            } else {
                                val sb = buf.asShortBuffer()
                                repeat(sb.remaining() / channels) {
                                    var sum = 0f
                                    repeat(channels) { sum += sb.get() / 32768f }
                                    r.push(sum / channels)
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
            return resampler?.finish() ?: FloatArray(0)
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }

    /**
     * Linear resampling to [TARGET_RATE], done as the samples arrive so a long file never needs
     * the whole source held in memory at its original rate.
     */
    private class Resampler(srcRate: Int) {
        private val step = srcRate.toDouble() / TARGET_RATE
        private var out = FloatArray(TARGET_RATE * 10)
        private var size = 0
        private var k = -1L     // index of the last source sample pushed
        private var prev = 0f   // source sample k - 1
        private var j = 0L      // next output sample sits at source position j * step

        fun push(s: Float) {
            k++
            while (j * step < k) {
                val frac = (j * step - (k - 1)).toFloat()
                add(prev + (s - prev) * frac)
                j++
            }
            prev = s
        }

        fun finish(): FloatArray = out.copyOf(size)

        private fun add(v: Float) {
            if (size == out.size) out = out.copyOf(out.size * 2)
            out[size++] = v
        }
    }
}
