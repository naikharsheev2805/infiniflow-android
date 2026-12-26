package app.infiniflow.dictation.audio

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.data.Db
import java.util.concurrent.Executors

/**
 * Sends pending clips when the connection is back. It waits for the network instead of retrying on a timer.
 * Clips go in the order they were recorded. A clip is deleted once its text is in history.
 */
object PendingAudio {
    private val worker = Executors.newSingleThreadExecutor()
    private var registered = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Set by the live dictation so it can retry its own failed phrases when the connection is back. */
    @Volatile var onBack: (() -> Unit)? = null

    /** Call once at start-up. Sends anything waiting, and again every time a network comes back. */
    fun start(ctx: Context) {
        if (registered) return
        registered = true
        val app = ctx.applicationContext
        AudioStore.clearOldOnce(app)
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            // Only a validated network counts: a bare "available" can be a connection that still cannot reach anything.
            override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) {
                if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    drain(app)
                    handler.post { onBack?.invoke() }
                }
            }
        })
        drain(app)
    }

    /** Transcribes every pending clip, in order, and stops at the first one that still fails. */
    fun drain(ctx: Context) {
        worker.execute {
            var failed = false
            for (clip in AudioStore.pending(ctx)) {
                if (AudioStore.inFlight.contains(clip.id)) continue
                val samples = AudioStore.samples(ctx, clip.id)
                if (samples == null) {
                    AudioStore.remove(ctx, clip.id)
                    continue
                }
                val raw = runCatching { AsrRouter.transcribe(ctx, samples, Settings.language, 16000).trim() }.getOrNull()
                if (raw == null) {
                    failed = true
                    break
                }
                val result = Dictation.finish(ctx, raw, samples, Dictation.styleFor(null))
                val words = result.cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
                Db.get(ctx).addHistory(clip.createdMs, result.raw, result.cleaned, Dictation.styleFor(null), Settings.engine, words, clip.seconds, 0)
                AudioStore.remove(ctx, clip.id)
            }
            // Still waiting: try again in 15 seconds, while clips remain, instead of waiting for the next network event.
            if (failed) {
                handler.postDelayed({ drain(ctx) }, 15_000L)
            }
        }
    }
}
