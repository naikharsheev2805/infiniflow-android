package app.infiniflow.dictation.audio

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * InfiniFlow no longer posts its own "using the microphone" notification. Android shows its own microphone
 * dot in the status bar while any app records, so nothing is listed in the notification shade for it.
 * This clears the notification and channel that older builds created.
 */
internal object MicIndicator {
    private const val CHANNEL = "microphone_in_use"
    private const val ID = 11

    @Suppress("DEPRECATION")
    fun init(c: Context) {
        runCatching {
            val mgr = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.cancel(ID)
            if (Build.VERSION.SDK_INT >= 26) mgr.deleteNotificationChannel(CHANNEL)
        }
    }
}
