package app.infiniflow.dictation.ui.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.Languages
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient

/** The actions under a dictation on Home: set an alarm from a spoken reminder, and translate. */
@Composable
internal fun HistoryActions(text: String) {
    val ctx = LocalContext.current
    var translating by remember { mutableStateOf(false) }
    val alarm = if (Settings.voiceAlarms) VoiceAlarm.parse(text) else null
    if (alarm != null) {
        TextButton(onClick = { VoiceAlarm.set(ctx, alarm.first, alarm.second, text) }) { Text("Set alarm") }
    }
    TextButton(onClick = { translating = true }) { Text("Translate") }
    if (translating) {
        TranslateDialog(text) { translating = false }
    }
}

/** Reads "remind me at 6 pm to call mum" and similar, giving the hour and minute to set. */
internal object VoiceAlarm {
    private val remindRx = Regex("""(?i)\bremind me (?:at|by) (\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?""")

    /** Returns (hour 0-23, minute 0-59), or null when the text holds no reminder time. */
    fun parse(text: String): Pair<Int, Int>? {
        val m = remindRx.find(text) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = if (m.groupValues[2].isEmpty()) 0 else m.groupValues[2].toInt()
        val meridiem = m.groupValues[3].lowercase().replace(".", "")
        if (minute !in 0..59) return null
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return null
            if (meridiem == "pm" && hour < 12) hour += 12
            if (meridiem == "am" && hour == 12) hour = 0
        } else if (hour !in 0..23) {
            return null
        }
        return hour to minute
    }

    /** Opens the clock app with the alarm filled in. The user confirms it there. */
    fun set(ctx: Context, hour: Int, minute: Int, text: String) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, text.take(80))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toastMsg(ctx, "No clock app found to set the alarm")
        }
    }
}

private fun translatePrompt(text: String, language: String): String =
    "Translate the text between the markers into $language. Keep the meaning and tone. " +
        "Reply with only the translation, no notes and no quotes.\n\n<<<\n$text\n>>>"

@Composable
private fun TranslateDialog(text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var target by remember { mutableStateOf<Languages.Lang?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun translateTo(lang: Languages.Lang) {
        target = lang
        result = null
        problem = null
        val key = Settings.groqKey
        if (!GroqClient.validKey(key)) {
            problem = "Add your Groq key in InfiniFlow settings to translate."
            return
        }
        busy = true
        Thread {
            val out = runCatching { GroqClient.polish(translatePrompt(text, lang.name), key) }
            Handler(Looper.getMainLooper()).post {
                busy = false
                out.onSuccess { result = it }.onFailure { problem = it.message ?: "Translation failed" }
            }
        }.start()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(target?.let { "Translate to ${it.name}" } ?: "Translate to") },
        text = {
            when {
                problem != null -> Text(problem!!)
                busy -> Text("Translating…")
                result != null -> Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(result!!)
                }
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(Languages.all.drop(1)) { lang ->
                        Text(
                            lang.name,
                            Modifier
                                .fillMaxWidth()
                                .clickable { translateTo(lang) }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val done = result
            if (done != null) {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow translation", done))
                    toastMsg(ctx, "Copied")
                    onDismiss()
                }) { Text("Copy") }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (target != null) {
                TextButton(onClick = {
                    target = null
                    result = null
                    problem = null
                }) { Text("Other language") }
            }
        }
    )
}
