package app.infiniflow.dictation

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Groq calls: Whisper for speech-to-text, and a chat model for cleanup and Command Mode. */
object Groq {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val keyRx = Regex("^[A-Za-z0-9_\\-]{20,}$")

    fun validKey(k: String) = keyRx.matches(k)

    /** Whisper transcription of a complete WAV file. Returns plain text. */
    fun transcribe(wav: ByteArray, key: String, lang: String, hint: String): String {
        if (!validKey(key)) throw IOException("Add your Groq key in Settings")
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", "whisper-large-v3-turbo")
            .addFormDataPart("response_format", "text")
            .addFormDataPart("file", "rec.wav", wav.toRequestBody("audio/wav".toMediaType()))
        if (lang != "auto") body.addFormDataPart("language", lang)
        if (hint.isNotEmpty()) body.addFormDataPart("prompt", hint)

        val req = Request.Builder()
            .url("https://api.groq.com/openai/v1/audio/transcriptions")
            .header("Authorization", "Bearer $key")
            .post(body.build())
            .build()

        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty().trim()
            if (!r.isSuccessful || txt.startsWith("{\"error\"")) {
                throw IOException(txt.take(160).ifEmpty { "transcription failed (${r.code})" })
            }
            return txt
        }
    }

    /**
     * Text cleanup and Command Mode, using the same models as the Windows app.
     */
    fun chat(prompt: String, big: Boolean, key: String): String {
        if (!validKey(key)) throw IOException("Add your Groq key in Settings")
        // Same models as the Windows app: GPT-OSS 20B for fast cleanup, 120B for Command Mode.
        val model = if (big) "openai/gpt-oss-120b" else "openai/gpt-oss-20b"
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("max_completion_tokens", 2000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        payload.put("reasoning_effort", "low")

        val req = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        http.newCall(req).execute().use { r ->
            val j = JSONObject(r.body?.string().orEmpty())
            val t = j.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            if (t.isNullOrBlank()) {
                throw IOException(j.optJSONObject("error")?.optString("message") ?: "empty reply from $model")
            }
            return t.trim()
        }
    }
}
