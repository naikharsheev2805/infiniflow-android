package app.infiniflow.dictation

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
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
            "PUT" -> builder.put((body ?: "").toRequestBody(JSON))
            "DELETE" -> builder.delete()
            else -> builder.get()
        }
        http.newCall(builder.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException(readableError(r.code, text))
            return text
        }
    }

    private fun saveSession(text: String, contact: String?): Boolean {
        val j = JSONObject(text)
        val access = j.optString("access_token")
        if (access.isEmpty()) return false
        val now = System.currentTimeMillis()
        Prefs.cloudAccess = access
        Prefs.cloudRefresh = j.optString("refresh_token")
        Prefs.cloudUser = j.getJSONObject("user").getString("id")
        Prefs.cloudExpiry = now + j.optLong("expires_in", 3600L) * 1000L
        if (contact != null) {
            Prefs.cloudContact = contact
            Prefs.cloudLinked = true
        }
        return true
    }

    /**
     * Sends a sign-in code to an email address. If this phone's anonymous account can take the email,
     * its data is kept. Returns the verification type to use with [verifyCode].
     */
    fun sendEmailCode(email: String): String {
        val (token, _) = session()
        return try {
            call("PUT", "$URL/auth/v1/user", JSONObject().put("email", email).toString(), token)
            "email_change"
        } catch (e: IOException) {
            call("POST", "$URL/auth/v1/otp", JSONObject().put("email", email).put("create_user", true).toString(), null)
            "email"
        }
    }

    /** Sends a sign-in code to a phone number (international format, e.g. +91...). Needs an SMS provider in Supabase. */
    fun sendPhoneCode(phone: String): String {
        val (token, _) = session()
        return try {
            call("PUT", "$URL/auth/v1/user", JSONObject().put("phone", phone).toString(), token)
            "phone_change"
        } catch (e: IOException) {
            call("POST", "$URL/auth/v1/otp", JSONObject().put("phone", phone).put("create_user", true).toString(), null)
            "sms"
        }
    }

    /** Checks the code and signs this phone in. Call [restore] afterwards to bring back saved data. */
    fun verifyCode(contact: String, isPhone: Boolean, code: String, type: String) {
        val body = JSONObject().put("type", type).put("token", code)
        if (isPhone) body.put("phone", contact) else body.put("email", contact)
        val text = call("POST", "$URL/auth/v1/verify", body.toString(), null)
        if (!saveSession(text, contact)) throw IOException("Sign-in failed. Check the code and try again.")
    }

    /** Signs out. Data on this phone stays; the phone starts a new anonymous account. */
    fun signOut() {
        Prefs.cloudAccess = ""
        Prefs.cloudRefresh = ""
        Prefs.cloudUser = ""
        Prefs.cloudExpiry = 0L
        Prefs.cloudContact = ""
        Prefs.cloudLinked = false
    }

    /**
     * Brings back everything saved under the signed-in account: settings, dictionary, snippets, and history.
     * Lists and settings from the account replace the local ones. History is merged, so nothing local is lost.
     */
    fun restore() {
        val (token, uid) = session()
        val filter = "user_id=eq.$uid"
        val settings = JSONArray(call("GET", "$URL/rest/v1/settings?$filter&select=*", null, token))
        if (settings.length() > 0) {
            val s = settings.getJSONObject(0)
            Prefs.mode = s.optString("mode", Prefs.mode)
            Prefs.lang = s.optString("lang", Prefs.lang)
            Prefs.aiClean = s.optBoolean("ai_clean", Prefs.aiClean)
            Prefs.wake = s.optString("wake", Prefs.wake)
            Prefs.custom = s.optString("custom", Prefs.custom)
            Prefs.theme = s.optString("theme", Prefs.theme)
            Prefs.ambient = s.optBoolean("ambient", Prefs.ambient)
        }
        val dict = JSONArray(call("GET", "$URL/rest/v1/dictionary_entries?$filter&select=heard,written&order=id", null, token))
        if (dict.length() > 0) {
            Prefs.dict = (0 until dict.length()).map {
                val o = dict.getJSONObject(it)
                Rule(o.getString("heard"), o.getString("written"))
            }
        }
        val snips = JSONArray(call("GET", "$URL/rest/v1/snippets?$filter&select=trigger_phrase,expansion&order=id", null, token))
        if (snips.length() > 0) {
            Prefs.snips = (0 until snips.length()).map {
                val o = snips.getJSONObject(it)
                Rule(o.getString("trigger_phrase"), o.getString("expansion"))
            }
        }
        val hist = JSONArray(call("GET",
            "$URL/rest/v1/dictations?$filter&select=created_at,raw_text,output,words,seconds,mode&order=created_at.desc&limit=500",
            null, token))
        val fromServer = (0 until hist.length()).map {
            val o = hist.getJSONObject(it)
            Hist(
                OffsetDateTime.parse(o.getString("created_at")).toInstant().toEpochMilli(),
                o.getString("raw_text"), o.getString("output"), o.getInt("words"),
                o.getDouble("seconds"), o.getString("mode")
            )
        }
        Prefs.history = (fromServer + Prefs.history).distinctBy { it.t }.sortedByDescending { it.t }
    }

    /** Runs [restore] in the background, then calls [done] with an error message or null. */
    fun restoreAsync(done: (String?) -> Unit) {
        Thread {
            val err = try { restore(); null } catch (e: Throwable) { e.message ?: e.toString() }
            done(err)
        }.start()
    }

    /** The server's reason in plain words, without raw JSON or links. */
    private fun readableError(code: Int, body: String): String {
        val j = runCatching { JSONObject(body) }.getOrNull()
        val msg = listOf("msg", "error_description", "message", "error")
            .firstNotNullOfOrNull { k -> j?.optString(k)?.takeIf { it.isNotBlank() } }
            ?: body.take(120)
        val hint = when {
            msg.contains("anonymous", ignoreCase = true) ->
                " Turn on Anonymous sign-ins in Supabase: Authentication > Sign In / Providers."
            msg.contains("phone", ignoreCase = true) && msg.contains("provider", ignoreCase = true) ->
                " Phone sign-in needs an SMS provider set up in Supabase."
            msg.contains("rate", ignoreCase = true) ->
                " Too many attempts. Wait a few minutes and try again."
            else -> ""
        }
        return "Error $code: $msg.$hint"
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
