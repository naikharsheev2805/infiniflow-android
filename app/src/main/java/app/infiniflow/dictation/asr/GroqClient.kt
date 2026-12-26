package app.infiniflow.dictation.asr

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A failure worth retrying: network trouble, rate limit (429) or server error (5xx). */
class RetryableIOException(message: String, val waitMs: Long = 0L) : IOException(message)

/** Cloud calls to Groq: Whisper for speech-to-text, and a small chat model for optional polish. */
object GroqClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val keyRx = Regex("^[A-Za-z0-9_\\-]{20,}$")
    fun validKey(k: String) = keyRx.matches(k)

    /** Up to 3 tries, waiting 1 s then 2 s, for retryable failures only. */
    private fun <T> withRetry(block: () -> T): T {
        var last: IOException? = null
        for (attempt in 0 until 3) {
            try {
                // One Groq call at a time: the phrase and retry workers must not burst the rate limit.
                return synchronized(gate) { block() }
            } catch (e: RetryableIOException) {
                last = e
                if (attempt < 2) Thread.sleep(maxOf(1000L * (attempt + 1), e.waitMs))
            }
        }
        throw last ?: IOException("request failed")
    }

    private val gate = Any()

    /** Groq sometimes sends a reply that is not JSON. That must count as a failed try, not crash the caller. */
    private fun parseReply(raw: String): JSONObject = try {
        JSONObject(raw)
    } catch (e: org.json.JSONException) {
        throw IOException("Groq sent an unreadable reply")
    }

    /** How long Groq asks us to wait after a 429 (Retry-After, in seconds), capped at 20 s. */
    private fun retryAfterMs(r: okhttp3.Response): Long =
        ((r.header("Retry-After")?.toDoubleOrNull() ?: 0.0) * 1000).toLong().coerceIn(0L, 20_000L)

    private fun send(req: Request): okhttp3.Response = try {
        http.newCall(req).execute()
    } catch (e: IOException) {
        throw RetryableIOException(e.message ?: "network error")
    }

    /** Whisper on a complete WAV file. Returns plain text. */
    fun transcribe(wav: ByteArray, key: String, language: String): String {
        if (!validKey(key)) throw IOException("Add your Groq key in InfiniFlow settings")
        return withRetry {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("model", "whisper-large-v3-turbo")
                .addFormDataPart("response_format", "verbose_json")
                .addFormDataPart("file", "rec.wav", wav.toRequestBody("audio/wav".toMediaType()))
            if (language != "auto") body.addFormDataPart("language", language)

            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/audio/transcriptions")
                .header("Authorization", "Bearer $key")
                .post(body.build())
                .build()

            send(req).use { r ->
                val raw = r.body?.string().orEmpty().trim()
                if (r.code == 429 || r.code in 500..599) throw RetryableIOException("Groq is busy (${r.code}). Try again.", retryAfterMs(r))
                if (!r.isSuccessful) throw IOException(raw.take(160).ifEmpty { "transcription failed (${r.code})" })
                val j = parseReply(raw)
                if (j.has("error")) throw IOException(j.optJSONObject("error")?.optString("message") ?: "transcription failed")
                // Each segment says how likely it is to be silence or noise. If none looks like speech, return nothing.
                val segs = j.optJSONArray("segments")
                val speechy = segs == null || segs.length() == 0 || (0 until segs.length()).any { i ->
                    val seg = segs.getJSONObject(i)
                    seg.optDouble("no_speech_prob", 0.0) < 0.5 && seg.optDouble("avg_logprob", 0.0) > -1.0
                }
                if (speechy) j.optString("text").trim() else ""
            }
        }
    }

    /** One chat completion for the optional polish step. The prompt must not contain anything the model should act on. */
    fun polish(prompt: String, key: String): String {
        if (!validKey(key)) throw IOException("Add your Groq key in InfiniFlow settings")
        val payload = JSONObject()
            .put("model", "openai/gpt-oss-20b")
            .put("temperature", 0.1)
            .put("max_completion_tokens", 1500)
            .put("reasoning_effort", "low")
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        return withRetry {
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/chat/completions")
                .header("Authorization", "Bearer $key")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            send(req).use { r ->
                val raw = r.body?.string().orEmpty()
                if (r.code == 429 || r.code in 500..599) throw RetryableIOException("Groq is busy (${r.code}). Try again.", retryAfterMs(r))
                val j = parseReply(raw)
                val text = j.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                if (text.isNullOrBlank()) throw IOException(j.optJSONObject("error")?.optString("message") ?: "empty reply")
                text.trim()
            }
        }
    }
}
