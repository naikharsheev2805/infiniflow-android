package app.infiniflow.dictation

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Saves the user's data to the InfiniFlow Supabase project, under an anonymous account created
 * on first use. The Groq key and audio are never sent here. Every call runs off the main thread,
 * and a failure is recorded instead of crashing the app.
 */
object Cloud {
    private const val URL = "https://pamcldobstqvipwuzhrk.supabase.co"
    private const val KEY = "sb_publishable_2rBSpRvW6HZzqP6DQNErDA_VJNtGX-k"
    private val JSON = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile var lastError: String? = null

    /** Saves one dictation, after it has been added to the local history. */
    fun pushDictation(h: Hist) = async {
        val (token, uid) = session()
        val row = JSONObject()
            .put("user_id", uid)
            .put("created_at", Instant.ofEpochMilli(h.t).toString())
            .put("raw_text", h.raw)
            .put("output", h.out)
            .put("words", h.words)
            .put("seconds", h.secs)
            .put("mode", h.mode)
        call("POST", "$URL/rest/v1/dictations", JSONArray().put(row).toString(), token, "return=minimal")
    }

    /** Saves the style and language settings. Upserts on user_id, so there is one row per user. */
    fun pushSettings() = async {
        val (token, uid) = session()
        val row = JSONObject()
            .put("user_id", uid)
            .put("mode", Prefs.mode)
            .put("lang", Prefs.lang)
            .put("ai_clean", Prefs.aiClean)
            .put("wake", Prefs.wake)
            .put("custom", Prefs.custom)
            .put("theme", Prefs.theme)
            .put("ambient", Prefs.ambient)
            .put("updated_at", Instant.now().toString())
        call("POST", "$URL/rest/v1/settings", JSONArray().put(row).toString(), token,
            "resolution=merge-duplicates,return=minimal")
    }

    /** Replaces the dictionary and snippets online with the current lists. */
    fun pushLists() = async {
        val (token, uid) = session()
        replaceRows(token, uid, "dictionary_entries", Prefs.dict.map {
            JSONObject().put("user_id", uid).put("heard", it.from).put("written", it.to)
        })
        replaceRows(token, uid, "snippets", Prefs.snips.map {
            JSONObject().put("user_id", uid).put("trigger_phrase", it.from).put("expansion", it.to)
        })
    }

    private fun replaceRows(token: String, uid: String, table: String, rows: List<JSONObject>) {
        call("DELETE", "$URL/rest/v1/$table?user_id=eq.$uid", null, token, "return=minimal")
        if (rows.isNotEmpty()) {
            call("POST", "$URL/rest/v1/$table", JSONArray(rows).toString(), token, "return=minimal")
        }
    }

    /** Returns a valid access token and the user id. Refreshes the session, or signs in anonymously the first time. */
    @Synchronized
    private fun session(): Pair<String, String> {
        val now = System.currentTimeMillis()
        if (Prefs.cloudAccess.isNotEmpty() && Prefs.cloudUser.isNotEmpty() && now < Prefs.cloudExpiry - 60_000) {
            return Prefs.cloudAccess to Prefs.cloudUser
        }
        val refreshed: String? = if (Prefs.cloudRefresh.isNotEmpty()) {
            runCatching {
                call("POST", "$URL/auth/v1/token?grant_type=refresh_token",
                    JSONObject().put("refresh_token", Prefs.cloudRefresh).toString(), null)
            }.getOrNull()
        } else null
        val body = refreshed ?: call("POST", "$URL/auth/v1/signup", "{}", null)
        val j = JSONObject(body)
        Prefs.cloudAccess = j.getString("access_token")
        Prefs.cloudRefresh = j.getString("refresh_token")
        Prefs.cloudUser = j.getJSONObject("user").getString("id")
        Prefs.cloudExpiry = now + j.optLong("expires_in", 3600L) * 1000L
        return Prefs.cloudAccess to Prefs.cloudUser
    }

    private fun call(method: String, url: String, body: String?, token: String?, prefer: String? = null): String {
        val builder = Request.Builder().url(url).header("apikey", KEY)
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (prefer != null) builder.header("Prefer", prefer)
        when (method) {
            "POST" -> builder.post((body ?: "").toRequestBody(JSON))
            "DELETE" -> builder.delete()
            else -> builder.get()
        }
        http.newCall(builder.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}: ${text.take(160)}")
            return text
        }
    }

    /** Runs a sync on a background thread. */
    private fun async(block: () -> Unit) {
        Thread {
            try {
                block()
                lastError = null
            } catch (e: Throwable) {
                lastError = e.message ?: e.toString()
            }
        }.start()
    }
}
