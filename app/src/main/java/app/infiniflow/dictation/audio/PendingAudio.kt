package app.infiniflow.dictation.audio

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.data.HistoryBus
import java.util.concurrent.Executors

/**
 * Sends pending clips when the connection is back. It waits for a validated network instead of retrying on a timer.
 * Clips go in the order they were recorded. A clip is deleted only after its text is in history.
 */
object PendingAudio {
    private val worker = Executors.newSingleThreadExecutor()
    private var registered = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var appCtx: Context? = null

    /** Set by the live dictation so it can retry its own failed phrases when the connection is back. */
    @Volatile var onBack: (() -> Unit)? = null

    /** One retry at a time: a new failure replaces the timer instead of adding another. */
    private val retryTask = Runnable { appCtx?.let { drain(it) } }

    /** Call once at start-up. Sends anything waiting, and again every time a network comes back. */
    fun start(ctx: Context) {
        if (registered) return
        registered = true
        val app = ctx.applicationContext
        appCtx = app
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
                // Skip a clip a live dictation or another pass already has.
                if (!AudioStore.claim(clip.id)) continue
                try {
                    val samples = AudioStore.samples(ctx, clip.id)
                    if (samples == null) {
                        AudioStore.remove(ctx, clip.id)
                        continue
                    }
                    val raw = AsrRouter.transcribe(ctx, samples, Settings.language, 16000).trim()
                    // Dictation.finish writes the history entry (when history is on), linked to the audio when it is kept.
                    val keep = Settings.keepAudio && app.infiniflow.dictation.Features.enabled("saved_audio")
                    Dictation.finish(ctx, raw, samples, Dictation.styleFor(null), if (keep) clip.id else null)
                    if (keep) AudioStore.markKept(ctx, clip.id) else AudioStore.remove(ctx, clip.id)
                    HistoryBus.changed()
                } catch (e: Exception) {
                    failed = true
                    break
                } finally {
                    AudioStore.release(clip.id)
                }
            }
            // Still failing: try again in 15 seconds. The timer is replaced, never stacked.
            if (failed) {
                handler.removeCallbacks(retryTask)
                handler.postDelayed(retryTask, 15_000L)
            }
        }
    }
}
