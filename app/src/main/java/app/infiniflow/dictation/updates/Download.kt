package app.infiniflow.dictation.updates

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Downloads an update in the background. The partial file lives in the app's own files folder, which the
 * phone's cache cleaners never touch. A download resumes from the bytes already saved, so it can be paused
 * and picked up again days later, after a restart, or after a dropped connection.
 */
object Download {
    private const val WORK = "infiniflow-update-download"
    private const val PREFS = "infiniflow_download"
    private lateinit var app: Context
    internal val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        if (!::app.isInitialized) app = ctx.applicationContext
    }

    /**
     * Goes up by one every time the saved download state changes. The update page reads it, so the page
     * redraws at once when a button is pressed or the download moves on. Without it, the page only
     * refreshed when it was opened again.
     */
    var revision by mutableStateOf(0)
        private set
    private val main = Handler(Looper.getMainLooper())
    private fun changed() {
        main.post { revision++ }
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun folder(): File = File(app.filesDir, "updates").apply { mkdirs() }
    internal fun partFile(v: String) = File(folder(), "InfiniFlow-$v.apk.part")
    private fun doneFile(v: String) = File(folder(), "InfiniFlow-$v.apk")

    fun version(): String? = prefs().getString("version", null)
    fun paused(): Boolean = prefs().getBoolean("paused", false)
    fun status(): String = prefs().getString("status", "").orEmpty()
    internal fun url(): String? = prefs().getString("url", null)
    internal fun size(): Long = prefs().getLong("size", 0L)
    private fun setStatus(s: String) {
        prefs().edit().putString("status", s).apply()
        changed()
    }

    /** Bytes saved so far, and the size of the whole build. */
    fun bytes(): Pair<Long, Long> {
        val v = version() ?: return 0L to 0L
        val total = size()
        val have = if (doneFile(v).exists()) doneFile(v).length() else partFile(v).length()
        return have to total
    }

    /** Saved so far as a fraction, from 0 to 1. */
    fun fraction(): Float {
        val (have, total) = bytes()
        return if (total <= 0L) 0f else (have.toFloat() / total).coerceIn(0f, 1f)
    }

    /** Starts a download, or keeps the saved part of the same build. A different build starts from zero. */
    fun start(url: String, version: String, size: Long) {
        if (version() != version) folder().listFiles()?.forEach { it.delete() }
        prefs().edit()
            .putString("version", version)
            .putString("url", url)
            .putLong("size", size)
            .putBoolean("paused", false)
            .putString("status", "")
            .apply()
        changed()
        enqueue()
    }

    /** Stops the download and keeps every byte saved so far. */
    fun pause() {
        prefs().edit().putBoolean("paused", true).apply()
        WorkManager.getInstance(app).cancelUniqueWork(WORK)
        changed()
    }

    /** Picks the download up from the saved bytes. */
    fun resume() {
        if (version() == null) return
        prefs().edit().putBoolean("paused", false).apply()
        changed()
        enqueue()
    }

    /** Throws the download away, including the saved bytes. */
    fun cancel() {
        WorkManager.getInstance(app).cancelUniqueWork(WORK)
        folder().listFiles()?.forEach { it.delete() }
        prefs().edit().clear().apply()
        changed()
    }

    /** True when the whole build is saved and waiting to be installed. */
    fun ready(): Boolean = version()?.let { doneFile(it).exists() } == true

    /** Installs a finished download again, for example after the install was cancelled. */
    fun installNow(): Boolean {
        val v = version() ?: return false
        val file = doneFile(v)
        return file.exists() && installFile(file, v)
    }

    /** Removes the saved build once it has been installed. */
    internal fun clear() {
        folder().listFiles()?.forEach { it.delete() }
        prefs().edit().clear().apply()
        changed()
    }

    private fun enqueue() {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** Moves a finished download into place and hands it to the system installer. */
    internal fun finish(v: String): ListenableWorker.Result {
        val part = partFile(v)
        val done = doneFile(v)
        if (part.exists() && !part.renameTo(done)) return ListenableWorker.Result.retry()
        // Saved and ready. Nothing installs until the user chooses to.
        if (done.exists()) {
            setStatus("Downloaded. Ready to install.")
            Updates.onDownloaded(v)
        }
        return ListenableWorker.Result.success()
    }

    /** Streams the file into a package-installer session. Android then asks the user to confirm. */
    internal fun installFile(file: File, version: String): Boolean {
        if (!app.packageManager.canRequestPackageInstalls()) {
            setStatus("Allow installs from InfiniFlow, then tap Install now.")
            return false
        }
        return try {
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(app.packageName)
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    FileInputStream(file).use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(app, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION)
                val pi = PendingIntent.getBroadcast(
                    app, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(pi.intentSender)
            }
            setStatus("Installing $version. Confirm on the next screen.")
            true
        } catch (e: Exception) {
            setStatus("Install failed: ${e.message ?: "unknown error"}")
            false
        }
    }
}

/** The background download. It reads the saved bytes, asks for the rest, and stops cleanly when paused. */
class DownloadWorker(context: android.content.Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val v = Download.version() ?: return@withContext Result.failure()
        val url = Download.url() ?: return@withContext Result.failure()
        val total = Download.size()
        val part = Download.partFile(v)
        if (total > 0 && part.length() >= total) return@withContext Download.finish(v)
        val have = part.length()
        val request = Request.Builder().url(url).header("Range", "bytes=$have-").build()
        try {
            Download.client.newCall(request).execute().use { resp ->
                // 416: the server has nothing past the saved bytes, so the file is already whole.
                if (resp.code == 416) return@use
                val body = resp.body
                if (!resp.isSuccessful || body == null) return@withContext Result.retry()
                val append = resp.code == 206 && have > 0
                if (!append) part.delete()
                FileOutputStream(part, append).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A dropped connection keeps the bytes already saved. WorkManager retries with backoff.
            return@withContext Result.retry()
        }
        if (total > 0 && part.length() < total) Result.retry() else Download.finish(v)
    }
}
