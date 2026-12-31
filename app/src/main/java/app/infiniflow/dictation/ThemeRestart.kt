package app.infiniflow.dictation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.ui.MainActivity

/**
 * A colour, appearance or style change needs a restart before the launcher icon and the FlowDot pick it up.
 * The user chooses when: now, or when they close the app.
 */
object ThemeRestart {
    /** True while a change is waiting for a restart. */
    var pending = false
        private set

    /** Called on each change. Settings then asks the user when to restart. */
    fun mark() {
        pending = true
    }

    /** Restarts the whole app now. The icon and the FlowDot come back with it. */
    fun restartNow(ctx: Context) {
        pending = false
        LauncherIcon.follow(ctx)
        val app = ctx.applicationContext
        val launch = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pi = PendingIntent.getActivity(
            app, 0, launch, PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
            .set(AlarmManager.RTC, System.currentTimeMillis() + 400, pi)
        Process.killProcess(Process.myPid())
    }

    /** Called when the app leaves the screen. Applies the change without reopening the app. */
    fun applyOnLeave(ctx: Context) {
        if (!pending) return
        pending = false
        LauncherIcon.follow(ctx)
        FlowDotService.relaunch(ctx)
    }
}
