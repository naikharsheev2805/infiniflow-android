package app.infiniflow.dictation.ui.compose

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.ShareCard
import app.infiniflow.dictation.insights.Stats
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.text.Cleanup
import app.infiniflow.dictation.ui.Ui
import java.io.File

/** Changes whenever the app comes back to the front, so permission rows re-check. */
object Tick {
    val count = mutableIntStateOf(0)
    fun bump() { count.intValue++ }
}

private fun toast(ctx: android.content.Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

private fun plural(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

/** Pages from words, in plain language, rather than a decimal number. */
private fun pagesText(words: Int): String {
    val pages = words / 250.0
    return when {
        words == 0 -> "None yet"
        pages < 0.5 -> "Less than half a page"
        else -> "%.1f pages".format(pages)
    }
}

// ---------- Home ----------

@Composable
fun HomeScreen(onOpenInsights: () -> Unit = {}) {
    val ctx = LocalContext.current
    val s = remember { Stats.summarise(Db.get(ctx).allStats()) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTitle("Home", "Your dictation at a glance")

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Modifier.weight(1f), "%,d".format(s.words), "Words dictated", "${plural(s.dictations, "dictation", "dictations")}")
                StatTile(Modifier.weight(1f), "%.0f".format(s.wpm), "Words per minute", "Your speaking speed")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Modifier.weight(1f), "%.0f min".format(s.minutesSaved), "Time saved", "Against typing at 45 wpm")
                StatTile(Modifier.weight(1f), "%,d".format(s.fixes), "Fixes by cleanup", "Fillers and repeats removed")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Modifier.weight(1f), plural(s.currentStreak, "day", "days"), "Current streak", "Longest: ${plural(s.longestStreak, "day", "days")}")
                StatTile(Modifier.weight(1f), pagesText(s.words), "Written", "About 250 words a page")
            }
        }

        SectionLabel("Insights")
        AppCard {
            SettingRow(
                title = "Usage and breakdowns",
                subtitle = "Counts, engines, writing styles and your 12-week activity",
                onClick = onOpenInsights
            )
        }

        SectionLabel("Share")
        AppCard {
            SettingRow(title = "Share your numbers", subtitle = "Send an image of your stats", onClick = {
                shareCard(ctx, s)
            })
        }
        Footer("Numbers come from your history. Turn history off in the History tab and they stop updating.")
    }
}

@Composable
private fun StatTile(modifier: Modifier, value: String, label: String, sub: String) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 6.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

internal fun shareCard(ctx: android.content.Context, s: Stats.Summary) {
    try {
        val file = ShareCard.save(ShareCard.render(s), File(ctx.cacheDir, "share"))
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share your numbers"))
    } catch (e: Exception) {
        toast(ctx, "Couldn't share the image")
    }
}

// ---------- Words ----------

@Composable
fun WordsScreen() {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    var dictText by remember { mutableStateOf(db.terms().joinToString("\n") { t ->
        if (t.aliases.isEmpty()) t.canonical else "${t.canonical} | ${t.aliases.joinToString(", ")}"
    }) }
    var snipText by remember { mutableStateOf(db.snippets().joinToString("\n") { "${it.trigger} | ${it.text}" }) }
    var learned by remember { mutableStateOf(db.corrections()) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTitle("Words", "Dictionary, snippets and what you taught it")

        SectionLabel("Dictionary")
        AppCard {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = dictText,
                    onValueChange = { dictText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    label = { Text("Canonical | alias one, alias two") }
                )
                Button(
                    onClick = { db.replaceTerms(dictText.lines()); toast(ctx, "Dictionary saved") },
                    modifier = Modifier.padding(top = 12.dp)
                ) { Text("Save dictionary") }
            }
        }
        Footer("One per line. Example: Shruti | shruti, shroodi")

        SectionLabel("Snippets")
        AppCard {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = snipText,
                    onValueChange = { snipText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    label = { Text("Trigger | text it expands to") }
                )
                Button(
                    onClick = { db.replaceSnippets(snipText.lines()); toast(ctx, "Snippets saved") },
                    modifier = Modifier.padding(top = 12.dp)
                ) { Text("Save snippets") }
            }
        }

        SectionLabel("Learned corrections")
        AppCard {
            if (learned.isEmpty()) {
                SettingRow(title = "Nothing learned yet", subtitle = "Correct a dictation in History and it is remembered here.")
            }
            learned.forEachIndexed { i, c ->
                if (i > 0) RowDivider()
                SettingRow(
                    title = "${c.from}  →  ${c.to}",
                    subtitle = "Used ${c.count} time${if (c.count == 1) "" else "s"}. Tap to remove.",
                    onClick = {
                        db.deleteCorrection(c.from, c.to)
                        learned = db.corrections()
                        toast(ctx, "Removed")
                    }
                )
            }
        }
        Footer("Corrections you make in History are learned here. Remove any you don't want.")
    }
}

// ---------- History ----------

@Composable
fun HistoryScreen() {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    var keep by remember { mutableStateOf(Settings.keepHistory) }
    var items by remember { mutableStateOf(db.history(30)) }
    var editing by remember { mutableStateOf<app.infiniflow.dictation.data.HistoryItem?>(null) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTitle("History", "Recent dictations")

        AppCard {
            SettingRow(title = "Keep history on this phone", trailing = {
                Switch(
                    checked = keep,
                    onCheckedChange = { keep = it; Settings.keepHistory = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                )
            })
            RowDivider()
            SettingRow(title = "Clear history", danger = true, onClick = {
                db.clearHistory()
                items = db.history(30)
                toast(ctx, "History cleared")
            })
        }
        Footer("History powers the Insights numbers. Tap a dictation to correct it. Changed words are learned.")

        SectionLabel("Recent")
        AppCard {
            if (items.isEmpty()) {
                SettingRow(title = "No dictations yet")
            }
            items.forEachIndexed { i, h ->
                if (i > 0) RowDivider()
                SettingRow(
                    title = h.cleaned.ifBlank { "(empty)" },
                    subtitle = h.raw.take(90),
                    onClick = { editing = h }
                )
            }
        }
    }

    editing?.let { item ->
        CorrectDialog(
            cleaned = item.cleaned,
            onDismiss = { editing = null },
            onSave = { edited ->
                val pairs = Cleanup.wordSubstitutions(item.cleaned, edited)
                pairs.forEach { (from, to) -> db.addCorrection(from, to) }
                toast(ctx, if (pairs.isEmpty()) "No word changes found" else "Learned ${pairs.size} correction(s)")
                editing = null
            }
        )
    }
}

@Composable
private fun CorrectDialog(cleaned: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(cleaned) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correct this") },
        text = {
            Column {
                Text("Fix the words that were wrong. Changed words are learned.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ---------- Settings ----------

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val refresh = Tick.count.intValue  // re-read permissions when the app returns to the front

    var engine by remember { mutableStateOf(Settings.engine) }
    var language by remember { mutableStateOf(Settings.language) }
    var style by remember { mutableStateOf(Settings.style) }
    var filler by remember { mutableStateOf(Settings.fillerLevel) }
    var punctuation by remember { mutableStateOf(Settings.spokenPunctuation) }
    var polish by remember { mutableStateOf(Settings.llmCleanup) }
    var pack by remember { mutableStateOf(Settings.pack) }
    var key by remember { mutableStateOf(Settings.groqKey) }
    var showKey by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (ModelManager.isInstalled(ctx, Settings.pack)) "Installed" else "Not installed") }
    var colourOpen by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Tick.bump() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Tick.bump() }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTitle("Settings", "InfiniFlow ${appVersion(ctx)}")

        SectionLabel("Permissions")
        AppCard {
            val mic = refresh >= 0 && Permissions.microphone(ctx)
            val askMic: () -> Unit = { micLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
            SettingRow(title = "Microphone", subtitle = "Dictation needs it", value = if (mic) "Allowed" else null,
                onClick = if (mic) null else askMic)
            RowDivider()
            val notifOn = Permissions.notifications(ctx)
            val askNotif: () -> Unit = {
                if (android.os.Build.VERSION.SDK_INT >= 33) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            SettingRow(title = "Notifications", subtitle = "Shown while FlowDot runs", value = if (notifOn) "Allowed" else null,
                onClick = if (notifOn) null else askNotif)
            RowDivider()
            val overlay = Permissions.overlay(ctx)
            val openOverlay: () -> Unit = { ctx.startActivity(Permissions.overlayScreen(ctx)) }
            SettingRow(title = "Display over other apps", subtitle = "Needed for FlowDot", value = if (overlay) "Allowed" else null,
                onClick = if (overlay) null else openOverlay)
            RowDivider()
            val access = Permissions.accessibility(ctx)
            val openAccess: () -> Unit = { ctx.startActivity(Permissions.accessibilityScreen()) }
            SettingRow(title = "Accessibility", subtitle = "Types into other apps", value = if (access) "Allowed" else null,
                onClick = if (access) null else openAccess)
        }
        Footer("If Accessibility is greyed out, allow restricted settings for InfiniFlow in the app's info page. Without it, text goes to the clipboard.")

        SectionLabel("FlowDot")
        AppCard {
            SettingRow(title = "Show FlowDot", subtitle = "The floating dot over other apps", onClick = {
                when {
                    !Permissions.overlay(ctx) -> toast(ctx, "Turn on Display over other apps first")
                    !Permissions.microphone(ctx) -> toast(ctx, "Allow the microphone first")
                    else -> { FlowDotService.start(ctx); toast(ctx, "FlowDot is on") }
                }
            })
            RowDivider()
            SettingRow(title = "Hide FlowDot", onClick = { FlowDotService.stop(ctx) })
        }
        Footer("Tap FlowDot to dictate, tap again to stop.")

        SectionLabel("Dictation")
        AppCard {
            SettingRow(title = "Engine", value = if (engine == "offline") "On this phone" else "Groq cloud", onClick = {
                engine = if (engine == "offline") "cloud" else "offline"; Settings.engine = engine
            })
            RowDivider()
            SettingRow(title = "Language", value = when (language) { "en" -> "English"; "hi" -> "Hindi"; else -> "Auto" }, onClick = {
                language = when (language) { "auto" -> "en"; "en" -> "hi"; else -> "auto" }; Settings.language = language
            })
            RowDivider()
            SettingRow(title = "Writing style", value = style.replaceFirstChar { it.uppercase() }, onClick = {
                style = when (style) { "auto" -> "casual"; "casual" -> "formal"; "formal" -> "notes"; "notes" -> "code"; else -> "auto" }
                Settings.style = style
            })
        }
        Footer("Auto picks a style from the app you type in: mail is formal, chat apps casual, terminals code, others notes.")

        SectionLabel("Groq API key")
        AppCard {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Paste your key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions.Default
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        Settings.groqKey = key.trim()
                        toast(ctx, if (GroqClient.validKey(Settings.groqKey)) "Key saved" else "That doesn't look like a Groq key")
                    }) { Text("Save key") }
                    OutlinedButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") }
                }
            }
        }

        SectionLabel("Cleanup")
        AppCard {
            SettingRow(title = "Filler words", value = filler.replaceFirstChar { it.uppercase() }, onClick = {
                filler = when (filler) { "full" -> "light"; "light" -> "off"; else -> "full" }; Settings.fillerLevel = filler
            })
            RowDivider()
            SettingRow(title = "Spoken punctuation", subtitle = "Say \"comma\", \"full stop\", \"new line\"", trailing = {
                Switch(checked = punctuation, onCheckedChange = { punctuation = it; Settings.spokenPunctuation = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
            })
            RowDivider()
            SettingRow(title = "Context-aware polish", subtitle = "A cloud model reads each sentence", trailing = {
                Switch(checked = polish, onCheckedChange = { polish = it; Settings.llmCleanup = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
            })
        }
        Footer("Context-aware polish reads the whole sentence before removing words, so explanations keep the words that carry meaning. It sends the text to Groq. Offline dictation uses the rules only.")

        SectionLabel("Offline model")
        AppCard {
            SettingRow(title = "Pack", value = pack, onClick = {
                val names = ModelManager.packNames(ctx)
                if (names.size > 1) {
                    pack = names[(names.indexOf(pack) + 1) % names.size]
                    Settings.pack = pack
                    status = if (ModelManager.isInstalled(ctx, pack)) "Installed" else "Not installed"
                }
            })
            RowDivider()
            SettingRow(title = "Status", value = status)
            RowDivider()
            SettingRow(title = "Download pack", onClick = {
                status = "Starting download…"
                Thread {
                    try {
                        ModelManager.download(ctx, pack) { msg -> Handler(Looper.getMainLooper()).post { status = msg } }
                    } catch (e: Exception) {
                        Handler(Looper.getMainLooper()).post { status = e.message ?: "Download failed" }
                    }
                }.start()
            })
        }
        Footer("Download links and checksums are in assets/models/manifest.json. A file with no link or checksum is refused.")

        SectionLabel("Accent colour")
        AppCard {
            AccentRow(onCustom = { colourOpen = true }, onPick = {
                Settings.accent = it
                activity?.recreate()
            })
        }
        Footer("Pick a colour from the palette, or choose any colour yourself.")
    }

    if (colourOpen) {
        ColourDialog(
            start = Ui.accentFor(Settings.accent, androidx.compose.foundation.isSystemInDarkTheme()),
            onDismiss = { colourOpen = false },
            onUse = { argb ->
                Settings.accent = Ui.customValue(argb)
                colourOpen = false
                activity?.recreate()
            }
        )
    }
}

private fun appVersion(ctx: android.content.Context): String =
    try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

@Composable
private fun AccentRow(onCustom: () -> Unit, onPick: (String) -> Unit) {
    val selected = Settings.accent
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Ui.presets.forEach { p ->
            Swatch(Color(p.color), chosen = selected == p.id) { onPick(p.id) }
        }
        val isCustom = selected.startsWith("custom:")
        Swatch(
            colour = if (isCustom) Color(Ui.accentFor(selected, dark)) else MaterialTheme.colorScheme.surfaceVariant,
            chosen = isCustom,
            label = "+",
            onClick = onCustom
        )
    }
}

@Composable
private fun Swatch(colour: Color, chosen: Boolean, label: String? = null, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(colour)
            .then(if (chosen) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (label != null) Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ColourDialog(start: Int, onDismiss: () -> Unit, onUse: (Int) -> Unit) {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(start, hsv)
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var bright by remember { mutableFloatStateOf(hsv[2]) }
    val sat = if (hsv[1] < 0.2f) 0.75f else hsv[1]
    val chosenInt = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, bright))
    val derived = String.format("#%06X", 0xFFFFFF and chosenInt)
    var typed by remember(derived) { mutableStateOf(derived) }
    val preview = Ui.parseHex(typed) ?: chosenInt

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(preview)))
                OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Hex") })
                Text("Hue", style = MaterialTheme.typography.bodySmall)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..359f)
                Text("Brightness", style = MaterialTheme.typography.bodySmall)
                Slider(value = bright, onValueChange = { bright = it }, valueRange = 0.2f..1f)
            }
        },
        confirmButton = { TextButton(onClick = { onUse(Ui.parseHex(typed) ?: chosenInt) }) { Text("Use this") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
