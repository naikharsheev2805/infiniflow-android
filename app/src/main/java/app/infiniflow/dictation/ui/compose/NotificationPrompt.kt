package app.infiniflow.dictation.ui.compose

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings as AndroidSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily

/**
 * Asks once, on the third time the app opens, whether the user wants to turn off FlowDot's notification.
 * Android requires that notification while FlowDot dictates, so the question explains that it is not ours.
 */
object NotificationPrompt {
    private const val PREFS = "infiniflow_prompts"
    private const val ASK_ON_OPEN = 3

    private var prefs: SharedPreferences? = null
    /** True once this process has counted an open, so a rotation does not count again. */
    private var counted = false

    /** True while the question is on screen. */
    var due by mutableStateOf(false)
        private set

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** Counts one open of the app. Called once when the main screen is created. */
    fun countOpen() {
        val p = prefs ?: return
        if (counted) return
        counted = true
        if (p.getBoolean("asked", false)) return
        val opens = p.getInt("opens", 0) + 1
        p.edit().putInt("opens", opens).apply()
        if (opens == ASK_ON_OPEN) due = true
    }

    /** The user answered either way. The question does not come back. */
    fun answered() {
        prefs?.edit()?.putBoolean("asked", true)?.apply()
        due = false
    }
}

/** The question itself, in the style the user has chosen. Shows only when [NotificationPrompt.due] is set. */
@Composable
fun NotificationPromptDialog() {
    if (!NotificationPrompt.due) return
    val ctx = LocalContext.current
    val body = "Android requires FlowDot to show a notification while it dictates, so it can keep working. " +
        "This notification is not an alert from us, and it is not something we chose to send. " +
        "Do you want to turn notifications off? If you do, FlowDot may stop working on some phones."

    val openSettings = {
        val intent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)
        runCatching { ctx.startActivity(intent) }
        NotificationPrompt.answered()
    }
    val keepOn = { NotificationPrompt.answered() }

    if (LocalStyle.current == Style.CONTROL_ROOM) {
        val mono = FontFamily.Monospace
        AlertDialog(
            onDismissRequest = keepOn,
            shape = RectangleShape,
            title = { Text("> NOTIFICATIONS", fontFamily = mono, color = MaterialTheme.colorScheme.primary) },
            text = { Text(body, fontFamily = mono, color = MaterialTheme.colorScheme.onSurface) },
            confirmButton = { TextButton(onClick = openSettings) { Text("[ TURN OFF ]", fontFamily = mono) } },
            dismissButton = { TextButton(onClick = keepOn) { Text("[ KEEP ON ]", fontFamily = mono) } }
        )
    } else {
        AlertDialog(
            onDismissRequest = keepOn,
            title = { Text("Turn off notifications?") },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = openSettings) { Text("Turn off") } },
            dismissButton = { TextButton(onClick = keepOn) { Text("Keep on") } }
        )
    }
}
