package app.infiniflow.dictation.updates

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infiniflow.dictation.Features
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
)

/**
 * In-app updates. Builds come from GitHub Releases (tags app-v<version>). Admins see every build; everyone
 * else sees only the public releases. The app never installs silently: Android shows its own confirmation.
 */
object Updates {
    private const val REPO = "naikharsheev2805/infiniflow-android"
    private const val TAG_PREFIX = "app-v"
    private const val PREFS = "infiniflow_updates"
    private const val SIX_HOURS = 6L * 60 * 60 * 1000

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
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
    var pageOpen by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var progress by mutableStateOf(-1f)
        private set
    var status by mutableStateOf("")
        private set

    fun init(ctx: Context) {
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        installedVersion = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Looks for a newer build, and for the notes of the installed one. Runs at most every six hours, unless
     * forced. The notes check always runs once after an update, so the what's-new dialog is never missed.
     */
    fun refresh(force: Boolean = false) {
        val p = prefs ?: return
        val installed = installedVersion
        if (installed.isEmpty()) return
        val now = System.currentTimeMillis()
        val seen = p.getString("seen", "").orEmpty()
        val needNotes = seen.isNotEmpty() && seen != installed
        if (!force && !needNotes && now - p.getLong("lastCheck", 0L) < SIX_HOURS) return
        p.edit().putLong("lastCheck", now).apply()
        val admin = Features.isAdmin
        val mine = ++generation
        Thread {
            try {
                val all = fetchAll()
                val pick = all.firstOrNull { admin || !it.prerelease }?.takeIf { isNewer(it.version, installed) }
                val notes = if (needNotes) all.firstOrNull { it.version == installed } else null
                if (seen.isEmpty()) p.edit().putString("seen", installed).apply()
                main.post {
                    if (mine != generation) return@post
                    available = pick
                    whatsNew = notes
                }
            } catch (_: Exception) {
                // No network, or GitHub is unavailable: keep what is already shown.
            }
        }.start()
    }

    /** Called when the what's-new dialog is closed. It will not show again for this version. */
    fun dismissWhatsNew() {
        prefs?.edit()?.putString("seen", installedVersion)?.apply()
        whatsNew = null
    }

    /** Downloads the build into a package-installer session, then asks Android to confirm the install. */
    fun install(ctx: Context, r: Release) {
        if (busy) return
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            status = "Allow installs from InfiniFlow, then tap Download and install again."
            ctx.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        busy = true
        progress = 0f
        status = "Downloading ${r.version}…"
        val app = ctx.applicationContext
        Thread {
            try {
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    http.newCall(Request.Builder().url(r.apkUrl).build()).execute().use { resp ->
                        if (!resp.isSuccessful) error("download failed (${resp.code})")
                        val body = resp.body ?: error("empty download")
                        val total = body.contentLength().takeIf { it > 0 } ?: r.apkSize
                        session.openWrite("base.apk", 0, total).use { out ->
                            body.byteStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                var done = 0L
                                var lastShown = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    if (total > 0 && done - lastShown > total / 50) {
                                        lastShown = done
                                        val p = done.toFloat() / total
                                        main.post { progress = p }
                                    }
                                }
                                session.fsync(out)
                            }
                        }
                    }
                    val intent = Intent(app, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION)
                    val pi = PendingIntent.getBroadcast(
                        app, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    session.commit(pi.intentSender)
                }
                main.post {
                    progress = 1f
                    status = "Installing ${r.version}. Confirm on the next screen."
                }
            } catch (e: Exception) {
                main.post {
                    busy = false
                    progress = -1f
                    status = "Update failed: ${e.message ?: "unknown error"}"
                }
            }
        }.start()
    }

    internal fun onInstalled() {
        busy = false
        progress = 1f
        status = "Installed. Open InfiniFlow to finish."
    }

    internal fun onInstallFailed(message: String) {
        busy = false
        progress = -1f
        status = message
    }

    /** Lists the app's releases, newest first. Builds without an APK are skipped. */
    private fun fetchAll(): List<Release> {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases?per_page=30")
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("GitHub ${resp.code}")
            val rows = JSONArray(resp.body?.string().orEmpty())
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

    /** True when version [a] is newer than [b], comparing dot-separated numbers. */
    internal fun isNewer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }
}
