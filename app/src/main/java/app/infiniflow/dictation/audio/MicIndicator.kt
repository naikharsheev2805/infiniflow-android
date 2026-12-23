package app.infiniflow.dictation.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Shows a notification while InfiniFlow has the microphone open, and removes it when the microphone is free.
 * Every recorder (the dictation dot, the app's mic button and the keyboard) counts through here.
 */
internal object MicIndicator {
    private const val CHANNEL = "microphone_in_use"
    private const val ID = 11

    @Volatile private var app: Context? = null
    private var users = 0

    fun init(c: Context) {
        if (app == null) app = c.applicationContext
    }

    @Synchronized
    fun begin() {
        users++
        if (users == 1) post()
    }

    @Synchronized
    fun end() {
        if (users == 0) return
        users--
        if (users == 0) cancel()
    }

    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Suppress("DEPRECATION")
    private fun post() {
        val c = app ?: return
        runCatching {
            val mgr = manager(c)
            if (Build.VERSION.SDK_INT >= 26) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Microphone in use", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
                )
            }
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CHANNEL) else Notification.Builder(c)
            val n = b.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("InfiniFlow is using the microphone")
                .setContentText("Dictation is recording. It stops when you finish or cancel.")
                .setOngoing(true)
                .build()
            mgr.notify(ID, n)
        }
    }

    private fun cancel() {
        val c = app ?: return
        runCatching { manager(c).cancel(ID) }
    }
}
