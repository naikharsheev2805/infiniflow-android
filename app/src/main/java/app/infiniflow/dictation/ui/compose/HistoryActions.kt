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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.Languages
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient

/** The actions under a dictation on Home: set the alarm or alarms from spoken reminders, and translate. */
@Composable
internal fun HistoryActions(text: String) {
    val ctx = LocalContext.current
    var translating by remember { mutableStateOf(false) }
    var choosingAlarms by remember { mutableStateOf(false) }
    val reminders = if (Settings.voiceAlarms) VoiceAlarm.parseAll(text) else emptyList()
    if (reminders.size == 1) {
        FlowTextButton("Set alarm", onClick = { VoiceAlarm.set(ctx, reminders, text) })
    } else if (reminders.size > 1) {
        // Several reminders in one dictation: the user ticks the ones to set.
        FlowTextButton("Set alarms (${reminders.size})", onClick = { choosingAlarms = true })
    }
    FlowTextButton("Translate", onClick = { translating = true })
    if (translating) {
        TranslateDialog(text) { translating = false }
    }
    if (choosingAlarms) {
        AlarmDialog(reminders, text) { choosingAlarms = false }
    }
}

/** Reads "remind me at 6 pm to call mum" and similar, giving the time and what to be reminded of. */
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
    private val reminderStart = Regex("""(?i)\bremind me\b""")
    private val trailingJoin = Regex("""(?i)[\s,]+(?:and|then)$""")

    /** Every reminder in the text, in the order it was said. Each one runs from its own "remind me". */
    fun parseAll(text: String): List<Reminder> {
        val starts = reminderStart.findAll(text).map { it.range.first }.toList()
        val found = mutableListOf<Reminder>()
        for ((i, from) in starts.withIndex()) {
            val to = starts.getOrNull(i + 1) ?: text.length
            val reminder = parseOne(text.substring(from, to)) ?: continue
            if (reminder !in found) found += reminder
        }
        return found
    }

    private fun parseOne(part: String): Reminder? {
        taskFirst.find(part)?.let { m ->
            return build(m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[1])
        }
        timeFirst.find(part)?.let { m ->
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
        val task = taskText.trim().replace(trailingJoin, "").trimEnd('.', ',', '!').ifBlank { "Reminder" }
        return Reminder(hour, minute, task.take(80))
    }

    /**
     * Sends the alarms to the clock app. One alarm opens the clock so the user can confirm it.
     * Several are sent without opening the clock screen for each one.
     */
    fun set(ctx: Context, reminders: List<Reminder>, text: String) {
        val several = reminders.size > 1
        var missing = false
        for (r in reminders) {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, r.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, r.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, r.task.ifBlank { text.take(80) })
                .putExtra(AlarmClock.EXTRA_SKIP_UI, several)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                missing = true
            }
        }
        when {
            missing -> toastMsg(ctx, "No clock app found to set the alarm")
            several -> toastMsg(ctx, "Sent ${reminders.size} alarms to the clock")
        }
    }
}

/** Lets the user tick which reminders to set. Every reminder starts ticked. */
@Composable
private fun AlarmDialog(reminders: List<VoiceAlarm.Reminder>, text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var checked by remember { mutableStateOf(List(reminders.size) { true }) }
    val chosen = reminders.filterIndexed { i, _ -> checked[i] }
    val allOn = checked.all { it }
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val mono = FontFamily.Monospace
    val setLabel = if (chosen.size == 1) "Set alarm" else "Set ${chosen.size} alarms"

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = if (controlRoom) androidx.compose.ui.graphics.RectangleShape else AlertDialogDefaults.shape,
        title = {
            if (controlRoom) Text("> SET ALARMS", fontFamily = mono, color = MaterialTheme.colorScheme.primary)
            else Text("Set alarms")
        },
        text = {
            Column {
                TextButton(onClick = { checked = List(reminders.size) { !allOn } }) {
                    Text(
                        if (controlRoom) (if (allOn) "[ clear all ]" else "[ select all ]")
                        else (if (allOn) "Clear all" else "Select all"),
                        fontFamily = if (controlRoom) mono else null
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(reminders) { i, r ->
                        AlarmRow(alarmLabel(r), checked[i], controlRoom) {
                            checked = checked.toMutableList().also { it[i] = !it[i] }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen.isNotEmpty(),
                onClick = {
                    VoiceAlarm.set(ctx, chosen, text)
                    onDismiss()
                }
            ) {
                Text(
                    if (controlRoom) "[ ${setLabel.lowercase()} ]" else setLabel,
                    fontFamily = if (controlRoom) mono else null
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (controlRoom) "[ cancel ]" else "Cancel", fontFamily = if (controlRoom) mono else null)
            }
        }
    )
}

/** One reminder in the list: a checkbox in Classic, a ticked line in Control Room. */
@Composable
private fun AlarmRow(label: String, checked: Boolean, controlRoom: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (controlRoom) {
            Text(
                (if (checked) "[*] " else "[ ] ") + label,
                fontFamily = FontFamily.Monospace,
                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    }
}

private fun alarmLabel(r: VoiceAlarm.Reminder): String {
    val hour12 = if (r.hour % 12 == 0) 12 else r.hour % 12
    val part = if (r.hour < 12) "am" else "pm"
    return "$hour12:${"%02d".format(r.minute)} $part  ·  ${r.task}"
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
