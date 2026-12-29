package app.infiniflow.dictation.updates

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infiniflow.dictation.Features
import app.infiniflow.dictation.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/** One build of the app, as published on GitHub Releases. */
class Release(
    val version: String,
    val notes: List<String>,
    val prerelease: Boolean,
    val apkUrl: String,
    val apkSize: Long,
) {
    /** The label for the release: LATEST for a public build, otherwise its kind. */
    val channel: String
        get() = when {
            !prerelease -> "LATEST"
            version.contains("alpha", ignoreCase = true) -> "ALPHA"
            version.contains("beta", ignoreCase = true) -> "BETA"
            else -> "PRE-RELEASE"
        }
}

/**
 * In-app updates. Builds come from GitHub Releases (tags app-v<version>). Admins see every build; everyone
 * else sees only the public releases. The app never installs silently: Android shows its own confirmation.
 */
object Updates {
    private const val REPO = "naikharsheev2805/infiniflow-android"
    private const val TAG_PREFIX = "app-v"
    private const val PREFS = "infiniflow_updates"
    /** While the app is open it checks every minute. Conditional requests keep this inside GitHub's rate limit. */
    private const val CHECK_EVERY = 60L * 1000
    private val periodic = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh(force = true, shown = false)
            periodic.postDelayed(this, CHECK_EVERY)
        }
    }

    /** Called when the app comes to the front: check now, then every 10 minutes until it leaves. */
    fun startChecking() {
        periodic.removeCallbacks(tick)
        periodic.post(tick)
    }

    /** Called when the app goes to the back: stop the 10-minute checks. */
    fun stopChecking() {
        periodic.removeCallbacks(tick)
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val main = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    /** Counts the checks. Only the newest check may update the state, so a slow older check can't overwrite it. */
    private var generation = 0

    var installedVersion by mutableStateOf("")
        private set
    /** The newer build on offer, or null. The pill and the update page read this. */
    var available by mutableStateOf<Release?>(null)
        private set
    /** The notes of the build that was just installed. Shown once, in a dialog. */
    var whatsNew by mutableStateOf<Release?>(null)
        private set
    /** The version that is downloaded and waiting to be installed, or empty. */
    var readyVersion by mutableStateOf("")
        private set
    /** The ready dialog was closed with Later. It returns the next time the app opens. */
    var readyDismissed by mutableStateOf(false)
    var pageOpen by mutableStateOf(false)
    /** A message for the update page, such as a missing permission. */
    var status by mutableStateOf("")
        private set

    /** True while a check started from the Settings button is running. Drives the indicator on that row. */
    var checking by mutableStateOf(false)
        private set

    /** When the last check finished (ms since epoch), or 0 if none has finished in this session. */
    var lastChecked by mutableStateOf(0L)
        private set

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        Download.init(ctx)
        if (Download.ready()) readyVersion = Download.version().orEmpty()
        installedVersion = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
        // A saved build that this app already is (or is older than) was installed. Drop it, so no prompt returns.
        if (readyVersion.isNotEmpty() && installedVersion.isNotEmpty() && !isNewer(readyVersion, installedVersion)) {
            readyVersion = ""
            Download.clear()
        }
    }

    /**
     * Looks for a newer build, and for the notes of the installed one. Runs at most every six hours, unless
     * forced. The notes check always runs once after an update, so the what's-new dialog is never missed.
     */
    fun refresh(force: Boolean = false, shown: Boolean = force) {
        val p = prefs ?: return
        val installed = installedVersion
        if (installed.isEmpty()) return
        val now = System.currentTimeMillis()
        val seen = p.getString("seen", "").orEmpty()
        val needNotes = seen.isNotEmpty() && seen != installed
        if (!force && !needNotes && now - p.getLong("lastCheck", 0L) < CHECK_EVERY) return
        p.edit().putLong("lastCheck", now).apply()
        val admin = Features.isAdmin
        val mine = ++generation
        // Only a check the user asked for shows progress. The background checks run every minute and stay quiet.
        if (shown) checking = true
        Thread {
            try {
                val all = fetchAll()
                // The newest eligible build by version number, not whichever the list shows first.
                val pick = all.filter { admin || !it.prerelease }
                    .maxWithOrNull { a, b -> if (isNewer(a.version, b.version)) 1 else if (isNewer(b.version, a.version)) -1 else 0 }
                    ?.takeIf { isNewer(it.version, installed) }
                val notes = if (needNotes) all.firstOrNull { it.version == installed } else null
                if (seen.isEmpty()) p.edit().putString("seen", installed).apply()
                main.post {
                    if (mine != generation) return@post
                    checking = false
                    lastChecked = System.currentTimeMillis()
                    if (status.startsWith("Couldn't check")) status = ""
                    available = pick
                    // Only the newest build is kept. A saved build of any other version is deleted, cancelled or not.
                    val saved = Download.version()
                    if (saved != null && saved != pick?.version) {
                        Download.cancel()
                        readyVersion = ""
                    }
                    // The newest build downloads by itself when the setting is on.
                    if (pick != null && Settings.autoDownloadUpdates && Download.version() != pick.version) {
                        Download.start(pick.apkUrl, pick.version, pick.apkSize)
                    }
                    whatsNew = notes
                }
            } catch (e: Exception) {
                // No network, or GitHub is unavailable: keep what is already shown, and say why on the update page.
                main.post {
                    if (mine != generation) return@post
                    checking = false
                    lastChecked = System.currentTimeMillis()
                    status = "Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }.start()
    }

    /** Called when the what's-new dialog is closed. It will not show again for this version. */
    fun dismissWhatsNew() {
        prefs?.edit()?.putString("seen", installedVersion)?.apply()
        whatsNew = null
    }

    /** Starts the background download for a build. Android asks for the install once it is saved. */
    fun install(ctx: Context, r: Release) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            status = "Allow installs from InfiniFlow, then tap Download again."
            ctx.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        status = ""
        Download.start(r.apkUrl, r.version, r.apkSize)
    }

    /** Called from the download worker when a build is fully saved. It is not installed yet. */
    internal fun onDownloaded(version: String) {
        main.post {
            readyVersion = version
            readyDismissed = false
        }
    }

    internal fun onInstalled() {
        status = "Installed. Open InfiniFlow to finish."
    }

    internal fun onInstallFailed(message: String) {
        status = message
    }

    /** The message for the update page: this session's message, or the download's saved one. */
    fun statusText(): String = status.ifEmpty { Download.status() }

    /** Lists the app's releases, newest first. Builds without an APK are skipped. */
    private fun fetchAll(): List<Release> {
        // A conditional request: when nothing changed GitHub answers 304, which does not count against the
        // unauthenticated rate limit. So the app can check every minute and still stay well inside it.
        val p = prefs
        val cached = p?.getString("releasesJson", null)
        val req = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases?per_page=30")
            .header("Accept", "application/vnd.github+json")
            .apply { p?.getString("etag", null)?.let { if (cached != null) header("If-None-Match", it) } }
            .build()
        http.newCall(req).execute().use { resp ->
            if (resp.code == 304 && cached != null) return parseReleases(cached)
            if (!resp.isSuccessful) error("GitHub ${resp.code}")
            val body = resp.body?.string().orEmpty()
            p?.edit()?.putString("releasesJson", body)?.putString("etag", resp.header("ETag"))?.apply()
            return parseReleases(body)
        }
    }

    private fun parseReleases(body: String): List<Release> {
        run {
            val rows = JSONArray(body)
            val out = ArrayList<Release>()
            for (i in 0 until rows.length()) {
                val o = rows.getJSONObject(i)
                val tag = o.optString("tag_name")
                if (!tag.startsWith(TAG_PREFIX) || o.optBoolean("draft")) continue
                val assets = o.optJSONArray("assets") ?: continue
                var url: String? = null
                var size = 0L
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name").endsWith(".apk")) {
                        url = a.optString("browser_download_url")
                        size = a.optLong("size")
                        break
                    }
                }
                val apk = url ?: continue
                val notes = o.optString("body").lines()
                    .map { it.trim() }
                    .filter { it.startsWith("- ") }
                    .map { it.removePrefix("- ").trim() }
                out.add(Release(tag.removePrefix(TAG_PREFIX), notes, o.optBoolean("prerelease"), apk, size))
            }
            return out
        }
    }

    /** True when version [a] is newer than [b]. Only the number part counts, so "10.2.91-alpha" is 10.2.91. */
    internal fun isNewer(a: String, b: String): Boolean {
        val x = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }
}
