package app.infiniflow.dictation.auth

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** A signed-in account. The tokens stay on this phone. */
data class Account(
    val email: String,
    val name: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

/** A sign-in problem, with a message fit to show the user. */
class AuthException(message: String) : Exception(message)

/**
 * Sign-in through Supabase. Three ways in: Google (in the browser, with PKCE), a 6-digit code emailed to
 * the user, or the link in that same email. Google and the email link both return to [CALLBACK].
 */
object Auth {
    private const val SUPABASE_URL = "https://pamcldobstqvipwuzhrk.supabase.co"
    private const val PUBLISHABLE_KEY = "sb_publishable_2rBSpRvW6HZzqP6DQNErDA_VJNtGX-k"

    /** Must be listed under Redirect URLs in the Supabase dashboard, or Supabase will not send users back here. */
    const val CALLBACK = "infiniflow://auth-callback"

    /** The signed-in account, or null. Compose reads this, so the screens change when it does. */
    var account by mutableStateOf<Account?>(null)
        private set

    /** True when the user chose to carry on without an account. */
    var guest by mutableStateOf(false)
        private set

    /** The last sign-in problem, shown on the sign-in screen. Cleared when the next step starts. */
    var error by mutableStateOf("")

    /** The sign-in screen shows until the user is signed in or has chosen guest. */
    val needsSignIn: Boolean get() = account == null && !guest

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val random = SecureRandom()
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var prefs: SharedPreferences
    private var handledCallback: String? = null

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("auth", Context.MODE_PRIVATE)
        guest = prefs.getBoolean("guest", false)
        val access = prefs.getString("access", null)
        if (access != null) {
            account = Account(
                email = prefs.getString("email", "").orEmpty(),
                name = prefs.getString("name", "").orEmpty(),
                accessToken = access,
                refreshToken = prefs.getString("refresh", "").orEmpty(),
                expiresAt = prefs.getLong("expires", 0L),
            )
        }
    }

    /** Emails a 6-digit code. The same email also carries a link that signs in on this phone. */
    fun sendEmailCode(email: String, done: (Boolean) -> Unit) {
        error = ""
        main.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    post(
                        "otp?redirect_to=${Uri.encode(CALLBACK)}",
                        JSONObject().put("email", email).put("create_user", true),
                        bearer = null,
                    )
                }
            }
            result.onSuccess { done(true) }.onFailure {
                error = explain(it)
                done(false)
            }
        }
    }

    /** Checks the 6-digit code from the email. On success the account is set and the app opens. */
    fun verifyEmailCode(email: String, code: String, done: (Boolean) -> Unit) {
        error = ""
        main.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    post(
                        "verify",
                        JSONObject().put("type", "email").put("email", email).put("token", code),
                        bearer = null,
                    )
                }
            }
            result.mapCatching { save(it, email) }
                .onSuccess { done(true) }
                .onFailure {
                    error = explain(it)
                    done(false)
                }
        }
    }

    /** Opens Google sign-in in the browser. Google returns to [CALLBACK] with a one-time code. */
    fun startGoogle(ctx: Context) {
        error = ""
        val verifier = base64Url(ByteArray(32).also { random.nextBytes(it) })
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        prefs.edit().putString("verifier", verifier).apply()
        val url = "$SUPABASE_URL/auth/v1/authorize?provider=google" +
            "&redirect_to=${Uri.encode(CALLBACK)}&code_challenge=$challenge&code_challenge_method=s256"
        // A Custom Tab opens the sign-in inside the app (not a separate browser window).
        runCatching {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(ctx, Uri.parse(url))
        }.recoverCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { error = "No browser found to sign in with Google." }
    }

    /**
     * Handles a return from the browser: Google's code, or the tokens from the email link.
     * Called when the app opens from [CALLBACK], including when it is already running.
     */
    fun handle(uri: Uri?) {
        if (uri == null || uri.scheme != "infiniflow" || uri.host != "auth-callback") return
        // Each return is used once. The activity can be re-created with the same intent, and a PKCE code
        // is single-use, so exchanging it twice fails and shows a false error.
        val raw = uri.toString()
        if (raw == handledCallback) return
        handledCallback = raw
        val params = fragmentParams(uri.encodedFragment)
        val problem = (uri.getQueryParameter("error_description") ?: params["error_description"])?.replace('+', ' ')
        main.launch {
            if (problem != null) {
                error = problem
                return@launch
            }
            val code = uri.getQueryParameter("code")
            if (code != null) {
                val verifier = prefs.getString("verifier", null).orEmpty()
                prefs.edit().remove("verifier").apply()
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        post(
                            "token?grant_type=pkce",
                            JSONObject().put("auth_code", code).put("code_verifier", verifier),
                            bearer = null,
                        )
                    }
                }
                result.mapCatching { save(it) }.onFailure { error = explain(it) }
                return@launch
            }
            val token = params["access_token"] ?: return@launch
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    JSONObject()
                        .put("access_token", token)
                        .put("refresh_token", params["refresh_token"].orEmpty())
                        .put("expires_in", params["expires_in"]?.toLongOrNull() ?: 3600L)
                        .put("user", getUser(token))
                }
            }
            result.mapCatching { save(it) }.onFailure { error = explain(it) }
        }
    }

    /** Renews the session when it is close to expiring. A rejected refresh token signs the user out. */
    fun refreshIfNeeded() {
        val acc = account ?: return
        if (acc.expiresAt - System.currentTimeMillis() / 1000 > 300) return
        main.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    post(
                        "token?grant_type=refresh_token",
                        JSONObject().put("refresh_token", acc.refreshToken),
                        bearer = null,
                    )
                }
            }
            result.mapCatching { save(it, acc.email) }.onFailure {
                if (it is AuthException) forgetLocally()
            }
        }
    }

    /** Signs out here, then tells Supabase to end the session. */
    fun signOut() {
        val token = account?.accessToken
        forgetLocally()
        if (token != null) {
            main.launch {
                withContext(Dispatchers.IO) { runCatching { post("logout", JSONObject(), bearer = token) } }
            }
        }
    }

    /** Carries on without an account. */
    fun continueAsGuest() {
        guest = true
        prefs.edit().putBoolean("guest", true).apply()
    }

    /** Leaves guest mode, so the sign-in screen shows again. */
    fun leaveGuest() {
        guest = false
        prefs.edit().putBoolean("guest", false).apply()
    }

    private fun save(session: JSONObject, fallbackEmail: String = "") {
        val user = session.optJSONObject("user")
        val meta = user?.optJSONObject("user_metadata")
        val email = user?.optString("email").orEmpty().ifEmpty { fallbackEmail }
        val name = meta?.optString("full_name").orEmpty().ifEmpty { meta?.optString("name").orEmpty() }
        val acc = Account(
            email = email,
            name = name,
            accessToken = session.getString("access_token"),
            refreshToken = session.optString("refresh_token"),
            expiresAt = System.currentTimeMillis() / 1000 + session.optLong("expires_in", 3600L),
        )
        prefs.edit()
            .putString("access", acc.accessToken)
            .putString("refresh", acc.refreshToken)
            .putLong("expires", acc.expiresAt)
            .putString("email", acc.email)
            .putString("name", acc.name)
            .putBoolean("guest", false)
            .apply()
        guest = false
        account = acc
        error = ""
        app.infiniflow.dictation.Features.refresh()
    }

    private fun forgetLocally() {
        prefs.edit().clear().apply()
        app.infiniflow.dictation.Features.forget()
        account = null
        guest = false
        error = ""
    }

    private fun post(path: String, body: JSONObject, bearer: String?): JSONObject {
        val request = Request.Builder()
            .url("$SUPABASE_URL/auth/v1/$path")
            .header("apikey", PUBLISHABLE_KEY)
            .header("Authorization", "Bearer ${bearer ?: PUBLISHABLE_KEY}")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return send(request)
    }

    private fun getUser(token: String): JSONObject = send(
        Request.Builder()
            .url("$SUPABASE_URL/auth/v1/user")
            .header("apikey", PUBLISHABLE_KEY)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    )

    private fun send(request: Request): JSONObject {
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (!response.isSuccessful) throw AuthException(readable(parsed, response.code))
            return parsed
        }
    }

    private fun readable(body: JSONObject, code: Int): String {
        val msg = listOf("msg", "error_description", "error_message", "message", "error")
            .map { body.optString(it) }
            .firstOrNull { it.isNotBlank() }
            ?: return "Something went wrong ($code). Try again."
        return when {
            msg.contains("expired", ignoreCase = true) || msg.contains("invalid", ignoreCase = true) ->
                "That code didn't work. It may have expired. Ask for a new one."
            msg.contains("rate", ignoreCase = true) -> "Too many tries. Wait a minute, then try again."
            else -> msg
        }
    }

    private fun explain(t: Throwable): String = when (t) {
        is AuthException -> t.message.orEmpty()
        is IOException -> "No connection. Check your internet and try again."
        else -> "Something went wrong. Try again."
    }

    private fun fragmentParams(fragment: String?): Map<String, String> {
        if (fragment.isNullOrBlank()) return emptyMap()
        return fragment.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i) to Uri.decode(part.substring(i + 1)).replace('+', ' ')
        }.toMap()
    }

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
