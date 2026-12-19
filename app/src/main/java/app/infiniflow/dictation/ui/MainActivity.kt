package app.infiniflow.dictation.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.R
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.InsightsPage
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.text.Cleanup
import java.util.concurrent.Executors

/**
 * The app. Four tabs, a large title on each page, inset-grouped lists, and a translucent tab bar.
 * Settings: permissions, FlowDot, dictation, cleanup, offline model, accent.
 * Insights: numbers and the share card.
 * Words: dictionary, snippets and learned corrections.
 * History: recent dictations, with correction.
 */
class MainActivity : Activity() {

    private lateinit var ui: Ui
    private lateinit var page: LinearLayout
    private lateinit var frame: FrameLayout
    private lateinit var modelStatus: TextView
    private var tab = 0   // 0 Home (default), 1 Words, 2 History, 3 Settings (far right)
    private var insightsTab = 0
    private val bg = Executors.newSingleThreadExecutor()

    private val tabNames = listOf("Home", "Words", "History", "Settings")
    private val tabIcons = listOf(R.drawable.ic_tab_home, R.drawable.ic_tab_words, R.drawable.ic_tab_history, R.drawable.ic_tab_settings)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        ui = Ui(this)
        window.statusBarColor = ui.bgGrouped
        window.navigationBarColor = ui.glass
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, ui.dp(12), 0, ui.dp(24))
        }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        scroll.addView(page)

        frame = FrameLayout(this).apply { setBackgroundColor(ui.bgGrouped) }
        frame.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            setMargins(0, 0, 0, ui.dp(72))
        })
        frame.addView(ui.tabBar(tabNames, tabIcons, tab) { switchTab(it) }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        setContentView(frame)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::ui.isInitialized) render()
    }

    override fun onDestroy() {
        bg.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun switchTab(i: Int) {
        // The page slides in from the side you moved towards, and fades in.
        val direction = if (i > tab) 1 else -1
        tab = i
        render()
        page.alpha = 0f
        page.translationX = direction * ui.dp(24).toFloat()
        page.animate().alpha(1f).translationX(0f).setDuration(260).start()
    }

    private fun render() {
        page.removeAllViews()
        when (tab) {
            0 -> InsightsPage(this, ui).build(page, insightsTab) { insightsTab = it; render() }
            1 -> words()
            2 -> history()
            else -> settings()
        }
        // Rebuild the tab bar so the selected tab updates.
        if (::frame.isInitialized) {
            frame.removeViewAt(frame.childCount - 1)
            frame.addView(ui.tabBar(tabNames, tabIcons, tab) { switchTab(it) }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        }
    }

    // ---------- Settings ----------

    private fun settings() {
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        page.addView(ui.largeTitle("Settings").apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) })
        page.addView(ui.text("InfiniFlow $version", 13f, ui.labelSecondary).apply { setPadding(ui.dp(20), ui.dp(2), ui.dp(20), 0) })

        page.addView(ui.header("Permissions"))
        val perm = ui.group()
        permission(perm, "Microphone", "Dictation needs it", Permissions.microphone(this)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        permission(perm, "Notifications", "Shown while FlowDot runs", Permissions.notifications(this)) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        permission(perm, "Display over other apps", "Needed for FlowDot", Permissions.overlay(this)) {
            startActivity(Permissions.overlayScreen(this))
        }
        permission(perm, "Accessibility", "Types into other apps", Permissions.accessibility(this)) {
            startActivity(Permissions.accessibilityScreen())
        }
        ui.addGroup(page, perm)
        page.addView(ui.footer("If Accessibility is greyed out, allow restricted settings for InfiniFlow in the app's info page. Without it, text goes to the clipboard."))

        page.addView(ui.header("FlowDot"))
        val dot = ui.group()
        ui.actionRow(dot, "Show FlowDot") {
            when {
                !Permissions.overlay(this) -> toast("Turn on Display over other apps first")
                !Permissions.microphone(this) -> toast("Allow the microphone first")
                else -> { FlowDotService.start(this); toast("FlowDot is on") }
            }
        }
        ui.actionRow(dot, "Hide FlowDot") { FlowDotService.stop(this) }
        ui.addGroup(page, dot)
        page.addView(ui.footer("The floating dot works over other apps. Tap it to dictate, tap again to stop."))

        page.addView(ui.header("Dictation"))
        val dict = ui.group()
        ui.row(dict, "Engine", right = ui.valueRight(if (Settings.engine == "offline") "On this phone" else "Groq cloud"), onTap = {
            Settings.engine = if (Settings.engine == "offline") "cloud" else "offline"
            render()
        })
        ui.row(dict, "Language", right = ui.valueRight(when (Settings.language) { "en" -> "English"; "hi" -> "Hindi"; else -> "Auto" }), onTap = {
            Settings.language = when (Settings.language) { "auto" -> "en"; "en" -> "hi"; else -> "auto" }
            render()
        })
        ui.row(dict, "Writing style", right = ui.valueRight(Settings.style.replaceFirstChar { it.uppercase() }), onTap = {
            Settings.style = when (Settings.style) {
                "auto" -> "casual"; "casual" -> "formal"; "formal" -> "notes"; "notes" -> "code"; else -> "auto"
            }
            render()
        })
        ui.addGroup(page, dict)
        page.addView(ui.footer("Auto picks a style from the app you type in: mail is formal, chat apps casual, terminals code, others notes."))

        page.addView(ui.header("Groq API key"))
        val key = ui.group()
        val keyField = ui.field("Paste your key", Settings.groqKey, multiline = false)
        key.addView(keyField)
        if (key.childCount > 0) key.addView(ui.separatorView())
        ui.actionRow(key, "Save key") {
            Settings.groqKey = keyField.text.toString()
            toast(if (GroqClient.validKey(Settings.groqKey)) "Key saved" else "That doesn't look like a Groq key")
        }
        ui.addGroup(page, key)

        page.addView(ui.header("Cleanup"))
        val clean = ui.group()
        ui.row(clean, "Filler words", right = ui.valueRight(Settings.fillerLevel.replaceFirstChar { it.uppercase() }), onTap = {
            Settings.fillerLevel = when (Settings.fillerLevel) { "full" -> "light"; "light" -> "off"; else -> "full" }
            render()
        })
        ui.row(clean, "Spoken punctuation", "Say \"comma\", \"full stop\", \"new line\"", right = ui.switchView(Settings.spokenPunctuation) {
            Settings.spokenPunctuation = it
        })
        ui.row(clean, "Context-aware polish", "A cloud model reads each sentence", right = ui.switchView(Settings.llmCleanup) {
            Settings.llmCleanup = it
        })
        ui.addGroup(page, clean)
        page.addView(ui.footer("Context-aware polish reads the whole sentence before removing words, so explanations keep the words that carry meaning. It sends the text to Groq. Offline dictation uses the rules only."))

        page.addView(ui.header("Offline model"))
        val model = ui.group()
        val pack = Settings.pack
        val installed = ModelManager.isInstalled(this, pack)
        ui.row(model, "Pack", right = ui.valueRight(pack), onTap = {
            val names = ModelManager.packNames(this)
            if (names.size > 1) {
                Settings.pack = names[(names.indexOf(pack) + 1) % names.size]
                render()
            }
        })
        modelStatus = ui.text(if (installed) "Installed" else "Not installed", 13f, ui.labelSecondary)
        if (model.childCount > 0) model.addView(ui.separatorView())
        model.addView(modelStatus.apply { setPadding(ui.dp(16), ui.dp(11), ui.dp(16), ui.dp(11)) })
        ui.actionRow(model, "Download pack") {
            bg.execute {
                try {
                    ModelManager.download(this, pack) { msg -> runOnUiThread { modelStatus.text = msg } }
                } catch (e: Exception) {
                    runOnUiThread { modelStatus.text = e.message ?: "Download failed" }
                }
            }
        }
        ui.addGroup(page, model)
        page.addView(ui.footer("Download links and checksums are in assets/models/manifest.json. A file with no link or checksum is refused."))

        page.addView(ui.header("Accent colour"))
        val acc = ui.group()
        val swatches = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
        }
        fun dot(color: Int, chosen: Boolean, onTap: () -> Unit): View = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                if (chosen) setStroke(ui.dp(3), ui.label)
            }
            setOnClickListener { onTap() }
            layoutParams = LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { setMargins(ui.dp(5), 0, ui.dp(5), 0) }
        }
        Ui.accents.forEach { name ->
            swatches.addView(dot(Ui.accentFor(name, ui.dark), Settings.accent == name) { Settings.accent = name; render() })
        }
        Ui.presets.forEach { p ->
            swatches.addView(dot(p.color, Settings.accent == p.id) { Settings.accent = p.id; render() })
        }
        val custom = Settings.accent.startsWith("custom:")
        swatches.addView(dot(if (custom) Ui.accentFor(Settings.accent, ui.dark) else ui.fill, custom) { openColourPicker() })
        val scroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(swatches)
        }
        acc.addView(scroll)
        ui.addGroup(page, acc)
    }

    /** Pick any colour with a hue and brightness slider, or type a hex code. */
    private fun openColourPicker() {
        val start = Ui.accentFor(Settings.accent, ui.dark)
        val hsv = FloatArray(3)
        Color.colorToHSV(start, hsv)
        var chosen = start

        val preview = View(this).apply {
            background = GradientDrawable().apply { cornerRadius = ui.dp(14).toFloat(); setColor(chosen) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(72))
        }
        val hex = android.widget.EditText(this).apply {
            setText(String.format("#%06X", 0xFFFFFF and chosen))
            setSingleLine(true)
            textSize = 16f
        }
        fun show(c: Int) {
            chosen = c
            (preview.background as GradientDrawable).setColor(c)
            hex.setText(String.format("#%06X", 0xFFFFFF and c))
        }
        val hue = android.widget.SeekBar(this).apply { max = 359; progress = hsv[0].toInt().coerceIn(0, 359) }
        val bright = android.widget.SeekBar(this).apply { max = 100; progress = (hsv[2] * 100).toInt() }
        val sat = if (hsv[1] < 0.2f) 0.75f else hsv[1]
        val listener = object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) show(Color.HSVToColor(floatArrayOf(hue.progress.toFloat(), sat, bright.progress / 100f)))
            }
            override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
        }
        hue.setOnSeekBarChangeListener(listener)
        bright.setOnSeekBarChangeListener(listener)
        hex.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                Ui.parseHex(s?.toString() ?: "")?.let { parsed ->
                    chosen = parsed
                    (preview.background as GradientDrawable).setColor(parsed)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(12), ui.dp(20), 0)
            addView(preview)
            addView(hex, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(TextView(this@MainActivity).apply { text = "Hue"; textSize = 13f })
            addView(hue)
            addView(TextView(this@MainActivity).apply { text = "Brightness"; textSize = 13f })
            addView(bright)
        }
        AlertDialog.Builder(this)
            .setTitle("Custom colour")
            .setView(body)
            .setPositiveButton("Use this") { _, _ ->
                val typed = Ui.parseHex(hex.text.toString())
                Settings.accent = Ui.customValue(typed ?: chosen)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun permission(g: LinearLayout, title: String, subtitle: String, granted: Boolean, grant: () -> Unit) {
        val status = ui.text(if (granted) "Allowed" else "Set up", 17f, if (granted) ui.labelSecondary else ui.accent)
        val right = ui.valueRight(if (granted) "Allowed" else "Set up", chevron = !granted)
        ui.row(g, title, subtitle, right = right, onTap = if (granted) null else grant)
    }

    // ---------- Words ----------

    private fun words() {
        val db = Db.get(this)
        page.addView(ui.largeTitle("Words").apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) })

        page.addView(ui.header("Dictionary"))
        val dict = ui.group()
        val field = ui.field("Canonical | alias one, alias two", db.terms().joinToString("\n") { t ->
            if (t.aliases.isEmpty()) t.canonical else "${t.canonical} | ${t.aliases.joinToString(", ")}"
        }, multiline = true)
        dict.addView(field)
        if (dict.childCount > 0) dict.addView(ui.separatorView())
        ui.actionRow(dict, "Save dictionary") {
            db.replaceTerms(field.text.toString().lines())
            toast("Dictionary saved")
        }
        ui.addGroup(page, dict)
        page.addView(ui.footer("One per line: Canonical | alias one, alias two. Example: Shruti | shruti, shroodi"))

        page.addView(ui.header("Snippets"))
        val snip = ui.group()
        val snipField = ui.field("Trigger | text it expands to", db.snippets().joinToString("\n") { "${it.trigger} | ${it.text}" }, multiline = true)
        snip.addView(snipField)
        if (snip.childCount > 0) snip.addView(ui.separatorView())
        ui.actionRow(snip, "Save snippets") {
            db.replaceSnippets(snipField.text.toString().lines())
            toast("Snippets saved")
        }
        ui.addGroup(page, snip)

        page.addView(ui.header("Learned corrections"))
        val learned = ui.group()
        val rows = db.corrections()
        if (rows.isEmpty()) ui.row(learned, "Nothing learned yet", "Correct a dictation in History and it is remembered here.")
        rows.forEach { c ->
            ui.row(learned, "${c.from}  \u2192  ${c.to}", "Used ${c.count} time${if (c.count == 1) "" else "s"}. Tap to remove.", onTap = {
                db.deleteCorrection(c.from, c.to)
                toast("Removed")
                render()
            })
        }
        ui.addGroup(page, learned)
    }

    // ---------- History ----------

    private fun history() {
        val db = Db.get(this)
        page.addView(ui.largeTitle("History").apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) })

        val keep = ui.group()
        ui.row(keep, "Keep history on this phone", right = ui.switchView(Settings.keepHistory) { Settings.keepHistory = it })
        ui.row(keep, "Clear history", danger = true, onTap = {
            db.clearHistory()
            toast("History cleared")
            render()
        })
        ui.addGroup(page, keep)
        page.addView(ui.footer("History powers the Insights numbers. Tap a dictation to correct it. Changed words are learned."))

        page.addView(ui.header("Recent"))
        val list = ui.group()
        val items = db.history(30)
        if (items.isEmpty()) ui.row(list, "No dictations yet")
        items.forEach { h ->
            ui.row(list, h.cleaned.ifBlank { "(empty)" }, h.raw.take(90), onTap = { correct(h.cleaned) })
        }
        ui.addGroup(page, list)
    }

    private fun correct(cleaned: String) {
        val edit = ui.field("", cleaned, multiline = true).apply { setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8)) }
        AlertDialog.Builder(this)
            .setTitle("Correct this")
            .setMessage("Fix the words that were wrong. Changed words are learned.")
            .setView(edit)
            .setPositiveButton("Save") { _, _ ->
                val db = Db.get(this)
                val pairs = Cleanup.wordSubstitutions(cleaned, edit.text.toString())
                pairs.forEach { (from, to) -> db.addCorrection(from, to) }
                toast(if (pairs.isEmpty()) "No word changes found" else "Learned ${pairs.size} correction(s)")
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
