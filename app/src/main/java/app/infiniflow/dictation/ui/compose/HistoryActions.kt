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
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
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
        FlowTextButton("Set alarm", onClick = { VoiceAlarm.set(ctx, alarm, text) })
    }
    FlowTextButton("Translate", onClick = { translating = true })
    if (translating) {
        TranslateDialog(text) { translating = false }
    }
}

/** Reads "remind me at 6 pm to call mum" and similar, giving the hour and minute to set. */
internal object VoiceAlarm {
    /** A reminder found in a dictation: the time (24-hour clock) and what to be reminded of. */
    data class Reminder(val hour: Int, val minute: Int, val task: String)

    // "remind me to call Didi at 4.30 pm" (task first)
    private val taskFirst = Regex(
        """(?i)\bremind me(?:\s+to)?\s+(.+?)\s+(?:at|by)\s+(\d{1,2})(?:[:.](\d{2}))?\s*(a\.?\s?m\.?|p\.?\s?m\.?)?(?!\d)"""
    )
    // "remind me at 6 pm to call mum" (time first)
    private val timeFirst = Regex(
        """(?i)\bremind me\s+(?:at|by)\s+(\d{1,2})(?:[:.](\d{2}))?\s*(a\.?\s?m\.?|p\.?\s?m\.?)?(?!\d)(?:\s+(?:to\s+)?(.+))?"""
    )

    /** Finds a reminder time in the text, or returns null when there is none. */
    fun parse(text: String): Reminder? {
        taskFirst.find(text)?.let { m ->
            return build(m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[1])
        }
        timeFirst.find(text)?.let { m ->
            return build(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        }
        return null
    }

    private fun build(hourText: String, minuteText: String, meridiemText: String, taskText: String): Reminder? {
        var hour = hourText.toIntOrNull() ?: return null
        val minute = if (minuteText.isEmpty()) 0 else minuteText.toInt()
        val meridiem = meridiemText.lowercase().replace(".", "").replace(" ", "")
        if (minute !in 0..59) return null
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return null
            if (meridiem == "pm" && hour < 12) hour += 12
            if (meridiem == "am" && hour == 12) hour = 0
        } else if (hour !in 0..23) {
            return null
        }
        val task = taskText.trim().trimEnd('.', ',', '!').ifBlank { "Reminder" }
        return Reminder(hour, minute, task.take(80))
    }

    /** Opens the clock app with the alarm filled in. The user confirms it there. */
    fun set(ctx: Context, reminder: Reminder, text: String) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, reminder.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, reminder.minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, reminder.task.ifBlank { text.take(80) })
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

    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = if (controlRoom) androidx.compose.ui.graphics.RectangleShape else AlertDialogDefaults.shape,
        title = {
            val label = target?.let { "Translate to ${it.name}" } ?: "Translate to"
            if (controlRoom) Text("> ${label.uppercase()}", fontFamily = mono, color = MaterialTheme.colorScheme.primary)
            else Text(label)
        },
        text = {
            when {
                problem != null -> Text(problem!!, fontFamily = if (controlRoom) mono else null)
                busy -> Text("Translating…", fontFamily = if (controlRoom) mono else null)
                result != null -> Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(result!!, fontFamily = if (controlRoom) mono else null)
                }
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(Languages.all.drop(1)) { lang ->
                        Text(
                            if (controlRoom) "[ ] ${lang.name}" else lang.name,
                            fontFamily = if (controlRoom) mono else null,
                            modifier = Modifier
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
                }) { Text(if (controlRoom) "[ copy ]" else "Copy", fontFamily = if (controlRoom) mono else null) }
            } else {
                TextButton(onClick = onDismiss) { Text(if (controlRoom) "[ close ]" else "Close", fontFamily = if (controlRoom) mono else null) }
            }
        },
        dismissButton = {
            if (target != null) {
                TextButton(onClick = {
                    target = null
                    result = null
                    problem = null
                }) { Text(if (controlRoom) "[ other language ]" else "Other language", fontFamily = if (controlRoom) mono else null) }
            }
        }
    )
}
