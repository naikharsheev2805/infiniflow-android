package app.infiniflow.dictation

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infiniflow.dictation.auth.Auth
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Feature flags, read from the InfiniFlow database. A feature at stage "admin_testing" is shown to admins only.
 * Once it is approved, its stage becomes "live" and everyone sees it. Admins are the accounts with
 * profiles.is_admin set. The database enforces who may change a stage, so the app's checks are only for display.
 */
object Features {
    private const val URL = "https://pamcldobstqvipwuzhrk.supabase.co"
    private const val KEY = "sb_publishable_2rBSpRvW6HZzqP6DQNErDA_VJNtGX-k"

    const val LIVE = "live"
    const val TESTING = "admin_testing"

    class Flag(val key: String, val title: String, val stage: String)

    /** Every flag and its stage. Compose reads this, so the screens update when it changes. */
    val flags = mutableStateListOf<Flag>()

    /** True when the signed-in account is an admin. Guests are never admins. */
    var isAdmin by mutableStateOf(false)
        private set

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val main = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null

    private val changedFlow = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Goes up whenever a flag, the admin status, or a preview switch changes, so screens redraw. */
    val changed: kotlinx.coroutines.flow.StateFlow<Int> = changedFlow
    private fun bump() { changedFlow.value = changedFlow.value + 1 }

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("features", Context.MODE_PRIVATE)
        prefs = p
        // Show the last known flags straight away, then refresh from the server.
        runCatching {
            val arr = JSONArray(p.getString("flags", "[]"))
            flags.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                flags.add(Flag(o.getString("key"), o.optString("title"), o.optString("stage")))
            }
        }
        isAdmin = p.getBoolean("admin", false)
        bump()
    }

    /** Whether a feature is on for the current user: live for everyone, or any stage for admins. */
    fun enabled(key: String): Boolean {
        // An admin with the preview switch on sees the feature. Switched off, the admin sees what the public sees.
        if (isAdmin && preview(key)) return true
        return flags.any { it.key == key && it.stage == LIVE }
    }

    /** Admin's own preview switch for a feature. It only changes what this admin sees, never the public stage. */
    fun preview(key: String): Boolean = try {
        prefs?.getBoolean("preview.$key", true) ?: true
    } catch (e: Exception) {
        true
    }

    fun setPreview(key: String, on: Boolean) {
        try {
            prefs?.edit()?.putBoolean("preview.$key", on)?.apply()
        } catch (e: Exception) {
        }
        bump()
    }

    /** Reloads the flags and the admin status for the current account. Guests get the public flags only. */
    fun refresh() {
        val account = Auth.account
        val token = account?.accessToken ?: KEY
        thread(isDaemon = true) {
            runCatching {
                val rows = JSONArray(call("GET", "rest/v1/feature_flags?select=key,title,stage&order=key", null, token))
                val list = (0 until rows.length()).map { i ->
                    val o = rows.getJSONObject(i)
                    Flag(o.getString("key"), o.optString("title"), o.optString("stage"))
                }
                val admin = account != null &&
                    call("POST", "rest/v1/rpc/is_admin", "{}", token).trim() == "true"
                main.post {
                    apply(list, admin)
                    // Admin status is known now, so check for updates again with the right channel.
                    app.infiniflow.dictation.updates.Updates.refresh(force = true)
                }
            }
        }
    }

    /** Moves a feature to a stage. Only admins can do this: the database refuses it for anyone else. */
    fun setStage(key: String, stage: String, done: (Boolean) -> Unit) {
        val token = Auth.account?.accessToken
        if (token == null) {
            done(false)
            return
        }
        thread(isDaemon = true) {
            val ok = runCatching {
                // Prefer=return=representation returns the changed row. An empty list means the database refused it.
                val rows = JSONArray(
                    call(
                        "PATCH",
                        "rest/v1/feature_flags?key=eq.$key",
                        JSONObject().put("stage", stage).toString(),
                        token,
                        prefer = "return=representation"
                    )
                )
                rows.length() > 0
            }.getOrDefault(false)
            main.post {
                if (ok) {
                    val i = flags.indexOfFirst { it.key == key }
                    if (i >= 0) flags[i] = Flag(key, flags[i].title, stage)
                    save()
                }
                if (ok) bump()
                done(ok)
            }
        }
    }

    /** Clears the admin status when the user signs out, so it does not carry over to the next account. */
    fun forget() {
        isAdmin = false
        prefs?.edit()?.remove("admin")?.apply()
    }

    private fun apply(list: List<Flag>, admin: Boolean) {
        flags.clear()
        flags.addAll(list)
        isAdmin = admin
        bump()
        save()
    }

    private fun save() {
        val arr = JSONArray()
        flags.forEach { arr.put(JSONObject().put("key", it.key).put("title", it.title).put("stage", it.stage)) }
        prefs?.edit()?.putString("flags", arr.toString())?.putBoolean("admin", isAdmin)?.apply()
    }

    private fun call(method: String, path: String, body: String?, token: String, prefer: String? = null): String {
        val builder = Request.Builder()
            .url("$URL/$path")
            .header("apikey", KEY)
            .header("Authorization", "Bearer $token")
        if (prefer != null) builder.header("Prefer", prefer)
        when (method) {
            "GET" -> builder.get()
            else -> builder.method(method, (body ?: "").toRequestBody(jsonType))
        }
        http.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return text
        }
    }
}
