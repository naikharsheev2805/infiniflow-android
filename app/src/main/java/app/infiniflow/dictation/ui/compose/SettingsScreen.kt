package app.infiniflow.dictation.ui.compose
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.collectAsState
import android.content.Intent
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import app.infiniflow.dictation.Appearance
import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.unit.sp
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.runtime.mutableFloatStateOf
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.LauncherIcon
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.models.PackRemover
import app.infiniflow.dictation.Languages

/** Changes whenever the app comes back to the front, so permission rows re-check. */
object Tick {
    val count = mutableIntStateOf(0)
    fun bump() {
        count.intValue++
    }
}

/** Settings: permissions, FlowDot, dictation, cleanup, history and the offline model. Opened from the top bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBody(onBack: () -> Unit, onPermissions: () -> Unit) {
    var restartAsk by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    val refresh = Tick.count.intValue // re-read permissions when the app returns to the front

    var engine by remember { mutableStateOf(Settings.engine) }
    var languages by remember { mutableStateOf(Settings.languages) }
    var script by remember { mutableStateOf(Settings.script) }
    var style by remember { mutableStateOf(Settings.style) }
    var filler by remember { mutableStateOf(Settings.fillerLevel) }
    var punctuation by remember { mutableStateOf(Settings.spokenPunctuation) }
    var polish by remember { mutableStateOf(Settings.llmCleanup) }
    var paraphrase by remember { mutableStateOf(Settings.paraphrase) }
    var keepHistory by remember { mutableStateOf(Settings.keepHistory) }
    var pack by remember { mutableStateOf(Settings.pack) }
    var key by remember { mutableStateOf(Settings.groqKey) }
    var showKey by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf(if (ModelManager.isInstalled(ctx, Settings.pack)) "Installed" else "Not installed")
    }

    /** Which choice dialog is open: "engine", "language", "style", "cleanup", "filler" or null. */
    var openChoice by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var gemma by remember { mutableStateOf(app.infiniflow.dictation.ai.LlmCleaner.pack()) }
    var gemmaInstalled by remember(gemma) { mutableStateOf(ModelManager.isInstalled(ctx, gemma)) }
    var gemmaStatus by remember(gemma) { mutableStateOf(if (gemmaInstalled) "Installed" else "Not installed") }
    var gemmaBusy by remember { mutableStateOf(false) }
    var confirmGemmaDelete by remember { mutableStateOf(false) }
    var cleanupEngine by remember { mutableStateOf(Settings.cleanupEngine) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The colour being made or edited in the custom colour dialog. Null when the dialog is closed.
    var customEdit by remember { mutableStateOf<CustomEdit?>(null) }
    // Home can ask for the Tutorial tab. The request is taken here, once.
    val request by SettingsRouter.request
    // "tutorial" opens the Tutorial tab; "tab:N" opens Settings tab N (the tour uses this).
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        when {
            r == "tutorial" -> tab = 4
            r.startsWith("tab:") -> tab = r.removePrefix("tab:").toIntOrNull()?.coerceIn(0, 5) ?: tab
            else -> return@LaunchedEffect // "intro" is for MainActivity to take
        }
        SettingsRouter.request.value = null
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Tick.bump() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Tick.bump() }

    Scaffold(
        topBar = { PageHeading("Settings") }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Box(Modifier.tourTarget("settings_tabs")) {
                FlowTabRow(listOf("Account", "Look", "Dictation", "FlowDot", "Tutorial", "Data & about"), tab) { tab = it }
            }
            if (tab == 0) {
            SettingHeader("Account")
            val account = app.infiniflow.dictation.auth.Auth.account
            if (account != null) {
                SettingRow(
                    title = account.name.ifEmpty { account.email },
                    subtitle = if (account.name.isNotEmpty()) account.email else null
                )
                SettingRow(title = "Sign out", danger = true, onClick = { app.infiniflow.dictation.auth.Auth.signOut() })
            } else {
                SettingRow(
                    title = "Guest",
                    subtitle = "Sign in to link an account",
                    onClick = { app.infiniflow.dictation.auth.Auth.leaveGuest() }
                )
            }

            }
            if (tab == 1) {
            SettingHeader("Style")
            var styleId by remember { mutableStateOf(Settings.uiStyle) }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Style.values().filter { it.available() }.forEach { st ->
                    StyleCard(
                        style = st,
                        selected = styleId == st.id,
                        onClick = {
                            styleId = st.id
                            Settings.uiStyle = st.id
                            app.infiniflow.dictation.ThemeRestart.mark()
                            restartAsk = true
                            app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
                            Looks.changed()
                            FlowDotService.refresh()
                        }
                    )
                }
            }
            SettingHeader("Appearance")
            var appearance by remember { mutableStateOf(Settings.appearance) }
            var accentId by remember { mutableStateOf(Settings.accent) }
            // Bauhaus has fixed colours, so the accent choices are greyed out while it is selected.
            val bauhausNow = Style.from(styleId) == Style.BAUHAUS
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Control Room is always dark, like a terminal, so Light is greyed out while it is selected.
                val controlRoom = Style.from(styleId) == Style.CONTROL_ROOM
                listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (id, label) ->
                    FlowChip(
                        selected = if (controlRoom) id == "dark" else appearance == id,
                        enabled = !(controlRoom && id == "light"),
                        onClick = {
                            appearance = id
                            Settings.appearance = id
                            app.infiniflow.dictation.ThemeRestart.mark()
                            restartAsk = true
                            app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
                            Looks.changed()
                            FlowDotService.refresh()
                        },
                        label = label
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val choices = buildList {
                    Appearance.accents.forEach { add(Triple(it.id, it.label, it.dark)) }
                    if (Build.VERSION.SDK_INT >= 31) add(Triple("wallpaper", "Wallpaper", 0xFF8AB4F8L))
                }
                choices.forEach { (id, label, swatch) ->
                    FlowChip(
                        label = label,
                        selected = accentId == id,
                        swatch = Color(swatch),
                        enabled = !bauhausNow,
                        onClick = {
                            accentId = id
                            Settings.accent = id
                            app.infiniflow.dictation.ThemeRestart.mark()
                            restartAsk = true
                            app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
                            Looks.changed()
                            FlowDotService.refresh()
                        }
                    )
                }
                // Colours the user made, then a way to make another one.
                val presets = Appearance.presets()
                presets.forEach { p ->
                    val id = "custom:${p.id}"
                    FlowChip(
                        label = p.name,
                        selected = accentId == id,
                        swatch = Color(p.argb),
                        enabled = !bauhausNow,
                        onClick = {
                            accentId = id
                            Settings.accent = id
                            app.infiniflow.dictation.ThemeRestart.mark()
                            restartAsk = true
                            app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
                            Looks.changed()
                            FlowDotService.refresh()
                        }
                    )
                }
                FlowChip(
                    label = "+ custom",
                    selected = false,
                    enabled = !bauhausNow,
                    onClick = { customEdit = CustomEdit(null, Appearance.primary(Appearance.isDark(ctx), accentId), "My colour") }
                )
                presets.firstOrNull { "custom:${it.id}" == accentId }?.let { current ->
                    FlowTextButton("edit ${current.name}", onClick = { if (!bauhausNow) customEdit = CustomEdit(current.id, current.argb, current.name) })
                }
            }

            if (bauhausNow) {
                Text(
                    "Bauhaus has its own fixed red, blue and yellow, so the colour choices are greyed out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            PermissionsInfoRow(onClick = onPermissions)
            }
            if (tab == 0) {
            SettingHeader("Permissions")
            val mic = refresh >= 0 && Permissions.microphone(ctx)
            SettingRow(
                title = "Microphone",
                subtitle = "Dictation needs it",
                value = if (mic) "Allowed" else null,
                onClick = if (mic) null else ({ micLauncher.launch(Manifest.permission.RECORD_AUDIO) })
            )
            val notifOn = Permissions.notifications(ctx)
            SettingRow(
                title = "Notifications",
                subtitle = "Shown while FlowDot runs",
                value = if (notifOn) "Allowed" else null,
                onClick = if (notifOn) null else ({
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            )
            val overlay = Permissions.overlay(ctx)
            SettingRow(
                title = "Display over other apps",
                subtitle = "Needed for FlowDot",
                value = if (overlay) "Allowed" else null,
                onClick = if (overlay) null else ({ ctx.startActivity(Permissions.overlayScreen(ctx)) })
            )
            val access = Permissions.accessibility(ctx)
            SettingRow(
                title = "Accessibility",
                subtitle = "Types into other apps",
                value = if (access) "Allowed" else null,
                onClick = if (access) null else ({ ctx.startActivity(Permissions.accessibilityScreen()) })
            )

            }
            if (tab == 3) {
            SettingHeader("FlowDot")
            var dotEnabled by remember { mutableStateOf(Settings.dotEnabled) }
            ListItem(
                headlineContent = { Text("FlowDot") },
                supportingContent = { Text("Use the floating dot in other apps. It appears when you tap a text box.") },
                trailingContent = {
                    FlowSwitch(checked = dotEnabled, onCheckedChange = {
                        dotEnabled = it
                        Settings.dotEnabled = it
                        if (!it) FlowDotService.stop(ctx)
                        else if (!Permissions.overlay(ctx)) toastMsg(ctx, "Turn on Display over other apps first")
                        else if (Settings.dotAlways) FlowDotService.start(ctx)
                    })
                }
            )
            val textDetection = app.infiniflow.dictation.access.InsertAccessibilityService.connected()
            ListItem(
                modifier = Modifier.clickable {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                headlineContent = { Text("Text-field detection: " + if (textDetection) "on" else "off, tap to turn on") },
                supportingContent = { Text("FlowDot finds text fields through the InfiniFlow accessibility service. Turn it on under Downloaded apps or Accessibility, and allow restricted settings if Android asks.") }
            )
            val flowLogSaver = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("text/plain")
            ) { uri ->
                if (uri != null) {
                    runCatching {
                        ctx.contentResolver.openOutputStream(uri)?.use { it.write(app.infiniflow.dictation.bubble.FlowLog.read().toByteArray()) }
                    }.onSuccess { toastMsg(ctx, "FlowDot log saved") }
                        .onFailure { toastMsg(ctx, "Could not save the log: ${it.message}") }
                }
            }
            ListItem(
                modifier = Modifier.clickable { flowLogSaver.launch("flowdot-log.txt") },
                headlineContent = { Text("Save FlowDot log") },
                supportingContent = { Text("A diary of what FlowDot saw and did. Save it and send it over, even if the problem was in another app.") }
            )
            ListItem(
                modifier = Modifier.clickable {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("FlowDot status", Settings.dotStatus))
                    toastMsg(ctx, "FlowDot status copied")
                },
                headlineContent = { Text("FlowDot status (tap to copy)") },
                supportingContent = { Text(Settings.dotStatus + "\n" + Settings.visCheck) }
            )
            var dotAlways by remember { mutableStateOf(Settings.dotAlways) }
            ListItem(
                headlineContent = { Text("Always show FlowDot") },
                supportingContent = { Text("Keeps the dot on screen in every app, whether or not a text box has the cursor") },
                trailingContent = {
                    FlowSwitch(checked = dotAlways, onCheckedChange = {
                        dotAlways = it
                        Settings.dotAlways = it
                        if (it && Permissions.overlay(ctx)) FlowDotService.start(ctx, manual = true)
                        FlowDotService.modeChanged()
                    })
                }
            )
            var autoDot by remember { mutableStateOf(Settings.autoDot) }
            ListItem(
                headlineContent = { Text("Show in text fields") },
                supportingContent = { Text("FlowDot appears when you tap a text box, and hides a few seconds after you leave it") },
                trailingContent = {
                    FlowSwitch(checked = autoDot, onCheckedChange = {
                        autoDot = it
                        Settings.autoDot = it
                        app.infiniflow.dictation.access.InsertAccessibilityService.recheck()
                    })
                }
            )
            SettingRow(
                title = "Keep InfiniFlow running",
                subtitle = "Turn off battery limits for InfiniFlow, so Android does not stop its accessibility service",
                onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            )
            var dotSize by remember { mutableFloatStateOf(Settings.dotSize.toFloat()) }
            var dotOpacity by remember { mutableFloatStateOf(Settings.dotOpacity.toFloat()) }
            var dotAmbient by remember { mutableStateOf(Settings.dotAmbient) }
            var syncFlow by remember { mutableStateOf(Settings.syncFlow) }
            var ringSize by remember { mutableFloatStateOf(Settings.ringSize.toFloat()) }
            // Control Room is sized from FlowHalos, its outermost element. FlowCircle and Sync do not apply there, so those are greyed out while it is selected.
            val controlRoomNow = Style.from(Settings.uiStyle) == Style.CONTROL_ROOM
            ListItem(
                modifier = Modifier.alpha(if (controlRoomNow) 0.5f else 1f),
                headlineContent = { Text("FlowCircle size: ${dotPercent(dotSize)}%") },
                supportingContent = {
                    FlowSlider(
                        value = dotSize,
                        onValueChange = { dotSize = it; Settings.dotSize = it.roundToInt(); FlowDotService.refresh() },
                        enabled = !controlRoomNow,
                        valueRange = 12f..64f
                    )
                }
            )
            if (app.infiniflow.dictation.Features.enabled("saved_audio")) ListItem(
                headlineContent = { Text("Save audio of each dictation") },
                supportingContent = { Text("Saved clips play back from Home. Off: a clip is deleted once it is transcribed.") },
                trailingContent = {
                    var keep by remember { mutableStateOf(Settings.keepAudio) }
                    FlowSwitch(checked = keep, onCheckedChange = {
                        keep = it
                        Settings.keepAudio = it
                    })
                }
            )
            ListItem(
                headlineContent = { Text("Download updates automatically") },
                supportingContent = { Text("Builds download in the background. Installing always waits for you.") },
                trailingContent = {
                    var autoUpdates by remember { mutableStateOf(Settings.autoDownloadUpdates) }
                    FlowSwitch(checked = autoUpdates, onCheckedChange = {
                        autoUpdates = it
                        Settings.autoDownloadUpdates = it
                        if (it) app.infiniflow.dictation.updates.Updates.refresh(force = true)
                    })
                }
            )
            ListItem(
                modifier = Modifier.alpha(if (controlRoomNow) 0.5f else 1f),
                headlineContent = { Text("Sync FlowCircle and FlowHalos size") },
                supportingContent = { Text("On: they change together. Off: set each one yourself.") },
                trailingContent = {
                    FlowSwitch(checked = syncFlow, enabled = !controlRoomNow, onCheckedChange = {
                        syncFlow = it
                        Settings.syncFlow = it
                        FlowDotService.refresh()
                    })
                }
            )
            if (!syncFlow || controlRoomNow) {
                ListItem(
                    headlineContent = { Text("FlowHalos size: ${ringSize.roundToInt()} dp") },
                    supportingContent = {
                        FlowSlider(
                            value = ringSize,
                            onValueChange = { ringSize = it; Settings.ringSize = it.roundToInt(); FlowDotService.refresh() },
                            valueRange = 16f..120f
                        )
                    }
                )
            }
            ListItem(
                headlineContent = { Text("Opacity: ${dotOpacity.roundToInt()}%") },
                supportingContent = {
                    FlowSlider(
                        value = dotOpacity,
                        onValueChange = { dotOpacity = it; Settings.dotOpacity = it.roundToInt(); FlowDotService.refresh() },
                        valueRange = 20f..100f
                    )
                }
            )
            val bauhausDot = Style.from(Settings.uiStyle) == Style.BAUHAUS
            ListItem(
                modifier = Modifier.alpha(if (bauhausDot) 0.5f else 1f),
                headlineContent = { Text("Match app theme") },
                supportingContent = { Text("Takes the system accent, light or dark, like the app") },
                trailingContent = {
                    FlowSwitch(checked = dotAmbient, enabled = !bauhausDot, onCheckedChange = {
                        dotAmbient = it
                        Settings.dotAmbient = it
                        FlowDotService.refresh()
                    })
                }
            )

            }
            if (tab == 2) {
            SettingHeader("Dictation")
            SettingRow(
                title = "Engine",
                value = if (engine == "offline") "On this phone" else "Groq cloud",
                onClick = { openChoice = "engine" }
            )
            SettingRow(
                title = "Languages",
                subtitle = "Pick one or more. Hinglish: Hindi and English. Gujarati speakers: Gujarati, Hindi and English.",
                value = Languages.summary(languages),
                onClick = { openChoice = "language" }
            )
            SettingRow(
                title = "Script",
                subtitle = "How Hindi, Marathi and Gujarati words are written",
                value = if (script == "roman") "English letters" else "Own script",
                onClick = { openChoice = "script" }
            )
            SettingRow(
                title = "Writing style",
                value = style.replaceFirstChar { it.uppercase() },
                subtitle = "Auto picks from the app you type in",
                onClick = { openChoice = "style" }
            )

            SettingHeader("Groq API key")
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Paste your key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation()
                )
                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = {
                        Settings.groqKey = key.trim()
                        toastMsg(ctx, if (GroqClient.validKey(Settings.groqKey)) "Key saved" else "That doesn't look like a Groq key")
                    }) { Text("Save key") }
                    OutlinedButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") }
                }
            }

            SettingHeader("Extras")
            var readBackOn by remember { mutableStateOf(Settings.readBack) }
            SettingRow(
                title = "Read results aloud",
                subtitle = "After a dictation is inserted, the phone reads it back so you can check it by ear",
                trailing = { FlowSwitch(checked = readBackOn, onCheckedChange = { readBackOn = it; Settings.readBack = it }) }
            )
            var devModeOn by remember { mutableStateOf(Settings.devMode) }
            SettingRow(
                title = "Developer mode",
                subtitle = "Say camel case user id for userId, or open paren for (. Skips the model cleanup",
                trailing = { FlowSwitch(checked = devModeOn, onCheckedChange = { devModeOn = it; Settings.devMode = it }) }
            )
            var voiceAlarmsOn by remember { mutableStateOf(Settings.voiceAlarms) }
            SettingRow(
                title = "Voice alarms",
                subtitle = "Say remind me to call Mum at 6 pm and a Set alarm button on Home fills in the alarm",
                trailing = { FlowSwitch(checked = voiceAlarmsOn, onCheckedChange = { voiceAlarmsOn = it; Settings.voiceAlarms = it }) }
            )

            SettingHeader("Cleanup")
            SettingRow(
                title = "Cleanup engine",
                subtitle = when (cleanupEngine) {
                    "rules" -> "Built-in rules: offline, instant, nothing leaves the phone."
                    "device" -> "Built-in rules, then the on-device AI model tidies the result. Offline. Needs the Gemma pack."
                    else -> "Built-in rules, then a cloud model tidies the result. Needs internet and a Groq key."
                },
                value = when (cleanupEngine) { "rules" -> "Rules"; "device" -> "On device"; else -> "Cloud" },
                onClick = { openChoice = "cleanup" }
            )
            SettingRow(
                title = "Filler words",
                value = filler.replaceFirstChar { it.uppercase() },
                onClick = { openChoice = "filler" }
            )
            SettingRow(
                title = "Spoken punctuation",
                subtitle = "Say \"comma\", \"full stop\", \"new line\"",
                trailing = {
                    FlowSwitch(checked = punctuation, onCheckedChange = {
                        punctuation = it
                        Settings.spokenPunctuation = it
                    })
                }
            )
            SettingRow(
                title = "Context-aware polish",
                subtitle = "A cloud model reads each sentence. It sends the text to Groq.",
                trailing = {
                    FlowSwitch(checked = polish, onCheckedChange = {
                        polish = it
                        Settings.llmCleanup = it
                    })
                }
            )
            var keepSlang by remember { mutableStateOf(Settings.keepSlang) }
            SettingRow(
                title = "Keep slang and swear words",
                subtitle = "Off: the cloud cleanup may drop them. On: they are kept exactly as you say them.",
                trailing = {
                    FlowSwitch(checked = keepSlang, onCheckedChange = {
                        keepSlang = it
                        Settings.keepSlang = it
                    })
                }
            )
            SettingRow(
                title = "Paraphrase with AI",
                subtitle = "Rewrites your dictation in clear written language, keeping every fact. Sends the text to Groq.",
                trailing = {
                    FlowSwitch(checked = paraphrase, onCheckedChange = {
                        paraphrase = it
                        Settings.paraphrase = it
                    })
                }
            )

            SettingRow(
                title = "Last on-device cleanup",
                subtitle = (Settings.cleanupStatus.ifBlank { "Nothing yet. Dictate with On device cleanup to see what happened." }) + "\nTap to copy",
                onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("On-device cleanup status", Settings.cleanupStatus))
                    toastMsg(ctx, "Copied")
                }
            )

            }
            if (tab == 4) {
            SettingHeader("Tutorial")
            TutorialPanel()
            }
            if (tab == 5) {
            SettingHeader("History")
            SettingRow(
                title = "Keep history on this phone",
                subtitle = "Powers Home and Insights",
                trailing = {
                    FlowSwitch(checked = keepHistory, onCheckedChange = {
                        keepHistory = it
                        Settings.keepHistory = it
                    })
                }
            )
            SettingRow(title = "Clear history", danger = true, onClick = {
                db.clearHistory()
                toastMsg(ctx, "History cleared")
            })

            // Offline dictation setup: admin-only until it is approved.
            if (app.infiniflow.dictation.Features.enabled("offline_setup")) {
            }
            }
            if (tab == 2) {
            SettingHeader("Offline model")
            var downloading by remember { mutableStateOf(false) }
            // The on-device AI pack is cleanup, not speech, so it is not listed here.
            ModelManager.packNames(ctx).filter { !app.infiniflow.dictation.ai.LlmCleaner.isCleanupPack(it) }.forEach { name ->
                SettingRow(
                    title = ModelManager.label(ctx, name),
                    subtitle = ModelManager.description(ctx, name),
                    leading = {
                        RadioButton(selected = name == pack, onClick = null)
                    },
                    value = if (ModelManager.isInstalled(ctx, name)) "Installed" else "Not installed",
                    onClick = {
                        if (!downloading) {
                            pack = name
                            Settings.pack = name
                            status = if (ModelManager.isInstalled(ctx, name)) "Installed" else "Not installed"
                        }
                    }
                )
            }
            SettingRow(title = "Status", value = status)
            if (!downloading && ModelManager.isInstalled(ctx, pack)) {
                SettingRow(
                    title = "Delete this model",
                    subtitle = "Removes its files from this phone. You can download it again any time.",
                    danger = true,
                    onClick = { confirmDelete = true }
                )
            }
            SettingRow(
                title = if (downloading) "Cancel download" else "Download selected pack",
                danger = downloading,
                onClick = {
                    if (downloading) {
                        ModelManager.cancelDownload()
                    } else if (!gemmaBusy) {
                        downloading = true
                        status = "Starting download…"
                        val chosen = pack
                        Thread {
                            try {
                                ModelManager.download(ctx, chosen) { msg -> Handler(Looper.getMainLooper()).post { status = msg } }
                            } catch (e: Exception) {
                                Handler(Looper.getMainLooper()).post { status = e.message ?: "Download failed" }
                            } finally {
                                Handler(Looper.getMainLooper()).post { downloading = false }
                            }
                        }.start()
                    }
                }
            )

            SettingHeader("On-device AI cleanup")
            // Each cleanup model, bigger ones need more RAM. The one picked here is the one that is used.
            ModelManager.packNames(ctx).filter { app.infiniflow.dictation.ai.LlmCleaner.isCleanupPack(it) }.forEach { name ->
                SettingRow(
                    title = ModelManager.label(ctx, name),
                    subtitle = ModelManager.description(ctx, name),
                    leading = { RadioButton(selected = name == gemma, onClick = null) },
                    value = if (ModelManager.isInstalled(ctx, name)) "Installed" else "Not installed",
                    onClick = {
                        if (!gemmaBusy) {
                            gemma = name
                            Settings.cleanupModel = name
                            app.infiniflow.dictation.ai.LlmCleaner.unload()
                        }
                    }
                )
            }
            SettingRow(
                title = ModelManager.label(ctx, gemma),
                subtitle = ModelManager.description(ctx, gemma),
                value = gemmaStatus
            )
            SettingRow(
                title = when {
                    gemmaBusy -> "Cancel download"
                    gemmaInstalled -> "Delete this model"
                    else -> "Download"
                },
                danger = gemmaBusy || gemmaInstalled,
                onClick = {
                    when {
                        gemmaBusy -> ModelManager.cancelDownload()
                        gemmaInstalled -> confirmGemmaDelete = true
                        else -> {
                            gemmaBusy = true
                            gemmaStatus = "Starting download…"
                            Thread {
                                try {
                                    ModelManager.download(ctx, gemma) { msg ->
                                        Handler(Looper.getMainLooper()).post { gemmaStatus = msg }
                                    }
                                } catch (e: Exception) {
                                    Handler(Looper.getMainLooper()).post { gemmaStatus = e.message ?: "Download failed" }
                                } finally {
                                    Handler(Looper.getMainLooper()).post {
                                        gemmaBusy = false
                                        gemmaInstalled = ModelManager.isInstalled(ctx, gemma)
                                        if (gemmaInstalled) gemmaStatus = "Installed"
                                    }
                                }
                            }.start()
                        }
                    }
                }
            )
            if (confirmGemmaDelete) {
                ConfirmDialog(
                    title = "Delete ${ModelManager.label(ctx, gemma)}?",
                    message = "Its file is removed from this phone. The \"On device\" cleanup option stops working until you download it again. Rules and Cloud cleanup are not affected.",
                    confirmLabel = "Delete",
                    destructive = true,
                    onConfirm = {
                        confirmGemmaDelete = false
                        Thread {
                            val result = runCatching { PackRemover.remove(ctx, gemma) }
                            Handler(Looper.getMainLooper()).post {
                                result.onSuccess {
                                    gemmaInstalled = false
                                    gemmaStatus = "Not installed"
                                    toastMsg(ctx, "Model deleted")
                                }.onFailure { e ->
                                    gemmaStatus = e.message ?: "Could not delete the model"
                                }
                            }
                        }.start()
                    },
                    onDismiss = { confirmGemmaDelete = false }
                )
            }

            }
            if (tab == 5) {
            SettingHeader("About")
            ListItem(
                headlineContent = { Text("Check for updates") },
                supportingContent = {
                    val avail = app.infiniflow.dictation.updates.Updates.available
                    Column {
                        Text(
                            if (avail != null) "Version ${avail.version} is ready. Open Updates to install."
                            else "You are on the latest version (${app.infiniflow.dictation.updates.Updates.installedVersion})."
                        )
                        UpdateCheckStatus()
                    }
                },
                trailingContent = {
                    val busy = app.infiniflow.dictation.updates.Updates.checking
                    OutlinedButton(
                        onClick = { app.infiniflow.dictation.updates.Updates.refresh(force = true, shown = true) },
                        enabled = !busy
                    ) { Text(if (busy) "Checking" else "Check") }
                }
            )
            SettingRow(title = "Version", value = appVersion(ctx))
            }
            if (restartAsk) {
                AlertDialog(
                    onDismissRequest = { restartAsk = false },
                    title = { Text("Restart to update the app icon?") },
                    text = { Text("The app icon and the FlowDot update when InfiniFlow restarts. Restart now, or when you close the app.") },
                    confirmButton = {
                        FlowTextButton("Restart now", onClick = {
                            restartAsk = false
                            app.infiniflow.dictation.ThemeRestart.restartNow(ctx)
                        })
                    },
                    dismissButton = { FlowTextButton("When I close the app", onClick = { restartAsk = false }) }
                )
            }
            customEdit?.let { edit ->
        CustomColourDialog(edit) { chosen ->
            customEdit = null
            if (chosen != null) {
                Settings.accent = chosen
                app.infiniflow.dictation.ThemeRestart.mark()
                restartAsk = true
                app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
                Looks.changed()
                FlowDotService.refresh()
            }
            // Deleting the colour in use, or saving one, changes what the Look tab shows.
            Looks.changed()
        }
    }
    openChoice?.let { which ->
                when (which) {
                    "engine" -> ChoiceDialog(
                        title = "Speech engine",
                        choices = listOfNotNull(
                            Choice("cloud", "Groq cloud", "Uses Groq Whisper. Needs internet and a Groq key."),
                            if (app.infiniflow.dictation.Features.enabled("offline_setup")) {
                                Choice("offline", "On this phone", "Runs a downloaded speech model. Works without internet.")
                            } else null
                        ),
                        selected = engine,
                        onSelect = { engine = it; Settings.engine = it; openChoice = null },
                        onDismiss = { openChoice = null }
                    )
                    "language" -> MultiChoiceDialog(
                        title = "Languages",
                        choices = Languages.all.map { Choice(it.code, it.name) },
                        selected = languages,
                        onToggle = { code ->
                            languages = Languages.toggle(languages, code)
                            Settings.languages = languages
                        },
                        onDone = { openChoice = null }
                    )
                    "script" -> ChoiceDialog(
                        title = "Script",
                        choices = listOf(
                            Choice("native", "Own script", "Writes Hindi as हिंदी and Gujarati as ગુજરાતી"),
                            Choice("roman", "English letters", "Writes words the way people type them, for example ghar, hai, kya")
                        ),
                        selected = script,
                        onSelect = { script = it; Settings.script = it; openChoice = null },
                        onDismiss = { openChoice = null }
                    )
                    "style" -> ChoiceDialog(
                        title = "Writing style",
                        choices = listOf(
                            Choice("auto", "Auto", "Picks a style from the app you type in"),
                            Choice("casual", "Casual"),
                            Choice("formal", "Formal"),
                            Choice("notes", "Notes"),
                            Choice("code", "Code")
                        ),
                        selected = style,
                        onSelect = { style = it; Settings.style = it; openChoice = null },
                        onDismiss = { openChoice = null }
                    )
                    "cleanup" -> ChoiceDialog(
                        title = "Cleanup engine",
                        choices = listOf(
                            Choice("rules", "Rules", "Built-in rules: offline, instant, nothing leaves the phone."),
                            Choice("device", "On device", "Built-in rules, then the on-device AI model tidies the result. Offline. Needs the Gemma pack."),
                            Choice("cloud", "Cloud", "Built-in rules, then a cloud model tidies the result. Needs internet and a Groq key.")
                        ),
                        selected = cleanupEngine,
                        onSelect = { cleanupEngine = it; Settings.cleanupEngine = it; openChoice = null },
                        onDismiss = { openChoice = null }
                    )
                    "filler" -> ChoiceDialog(
                        title = "Filler words",
                        choices = listOf(
                            Choice("full", "Full", "Removes the most filler words"),
                            Choice("light", "Light", "Removes only the most obvious filler"),
                            Choice("off", "Off", "Keeps every word as spoken")
                        ),
                        selected = filler,
                        onSelect = { filler = it; Settings.fillerLevel = it; openChoice = null },
                        onDismiss = { openChoice = null }
                    )
                }
            }

            if (confirmDelete) {
                val name = ModelManager.label(ctx, pack)
                ConfirmDialog(
                    title = "Delete $name?",
                    message = "Its files are removed from this phone. Offline dictation with it stops until you download it again.",
                    confirmLabel = "Delete",
                    destructive = true,
                    onConfirm = {
                        confirmDelete = false
                        val target = pack
                        Thread {
                            val result = runCatching { PackRemover.remove(ctx, target) }
                            Handler(Looper.getMainLooper()).post {
                                result.onSuccess {
                                    // If the deleted pack was selected, select another installed speech pack, if one exists.
                                    if (pack == target) {
                                        val fallback = ModelManager.packNames(ctx).firstOrNull {
                                            it != target && !app.infiniflow.dictation.ai.LlmCleaner.isCleanupPack(it) && ModelManager.isInstalled(ctx, it)
                                        }
                                        if (fallback != null) {
                                            pack = fallback
                                            Settings.pack = fallback
                                        }
                                    }
                                    status = if (ModelManager.isInstalled(ctx, pack)) "Installed" else "Not installed"
                                    FlowDotService.refresh()
                                    toastMsg(ctx, "Model deleted")
                                }.onFailure { e ->
                                    status = e.message ?: "Could not delete the model"
                                }
                            }
                        }.start()
                    },
                    onDismiss = { confirmDelete = false }
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingHeader(text: String) {
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: capitals, with a small red square before them.
        Row(
            Modifier.padding(start = 16.dp, top = 24.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(8.dp))
            Text(
                text.uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)
    )
}

/** One setting: a title, an optional subtitle, and either a value, a switch or nothing. Taps run [onClick]. */
@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val sub: (@Composable () -> Unit)? = if (subtitle != null) ({ Text(subtitle) }) else null
    val end: (@Composable () -> Unit)? = when {
        trailing != null -> trailing
        value != null -> ({ Text(value, style = MaterialTheme.typography.bodyMedium) })
        else -> null
    }
    ListItem(
        headlineContent = {
            Text(
                title,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = sub,
        leadingContent = leading,
        trailingContent = end,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    )
}

private fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
} catch (e: Exception) {
    "?"
}

/** Opens the detailed permissions page from Settings. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val featuresVersion by app.infiniflow.dictation.Features.changed.collectAsState()
    @Suppress("UNUSED_VARIABLE") val redrawOnFeatureChange = featuresVersion

    var page by remember { mutableStateOf("settings") }
    // Control Room settings: smaller type, tight letter spacing, and more room between items than between wrapped lines.
    val typo = if (LocalStyle.current == Style.CONTROL_ROOM) controlRoomSettingsType(MaterialTheme.typography) else MaterialTheme.typography
    MaterialTheme(colorScheme = MaterialTheme.colorScheme, shapes = MaterialTheme.shapes, typography = typo) {
        if (page == "permissions") {
            PermissionsScreen(onBack = { page = "settings" })
        } else {
            SettingsBody(onBack = onBack, onPermissions = { page = "permissions" })
        }
    }
}

@Composable
private fun PermissionsInfoRow(onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("I need these enabled", style = MaterialTheme.typography.titleMedium)
                Text(
                    "What each permission does, and what you lose without it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The dot size as a share of its range: the smallest setting is 20%, the largest is 100%. Never 0%. */
private fun dotPercent(v: Float): Int =
    (20f + (v - 12f) / (64f - 12f) * 80f).coerceIn(20f, 100f).roundToInt()

/** Control Room settings type: smaller, tighter letters, and a line height that keeps wrapped lines close. */
private fun controlRoomSettingsType(base: androidx.compose.material3.Typography) = base.copy(
    bodyLarge = base.bodyLarge.copy(fontSize = 13.sp, letterSpacing = (-0.3).sp, lineHeight = 17.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 11.sp, letterSpacing = (-0.2).sp, lineHeight = 14.sp),
    bodySmall = base.bodySmall.copy(fontSize = 10.sp, letterSpacing = (-0.2).sp, lineHeight = 13.sp),
    titleMedium = base.titleMedium.copy(fontSize = 12.sp, letterSpacing = (-0.3).sp, lineHeight = 16.sp),
)
