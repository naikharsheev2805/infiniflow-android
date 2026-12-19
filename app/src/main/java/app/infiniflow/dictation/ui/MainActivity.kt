package app.infiniflow.dictation.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.text.Cleanup
import java.util.concurrent.Executors

/**
 * The app screen. A large title, glass cards over a soft colour backdrop, and selectable colour themes.
 * Glass blur is a real blur on Android 12 and newer. Older Android shows the same glass without the blur.
 */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var backdrop: FrameLayout
    private var modelStatus: TextView? = null
    private val bg = Executors.newSingleThreadExecutor()

    private val pal: Pal get() = Theme.byId(Settings.theme)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)

        backdrop = FrameLayout(this)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(56), 0, dp(40))
        }
        scroll.addView(root)
        val frame = FrameLayout(this)
        frame.addView(backdrop, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        bg.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    // ---------- Screen ----------

    private fun render() {
        val p = pal
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        root.removeAllViews()
        drawBackdrop(p)
        val db = Db.get(this)
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }

        // Large title, like iOS
        root.addView(TextView(this).apply {
            text = "InfiniFlow"
            textSize = 34f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(p.ink)
            setPadding(dp(20), 0, dp(20), 0)
        })
        root.addView(TextView(this).apply {
            text = "Version $version"
            textSize = 14f
            setTextColor(p.mute)
            setPadding(dp(20), dp(2), dp(20), dp(8))
        })

        // Insights entry point
        card {
            linkRow("Insights", "Words, speed, time saved, streaks and your share card") {
                startActivity(Intent(this@MainActivity, app.infiniflow.dictation.insights.InsightsActivity::class.java))
            }
        }

        // Permissions
        section("Permissions")
        card {
            permRow("Microphone", "Pop-up dialog", Permissions.microphone(this@MainActivity)) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            }
            permRow("Notifications", "Pop-up dialog, Android 13+", Permissions.notifications(this@MainActivity)) {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            }
            permRow("Display over other apps", "Switch in system settings", Permissions.overlay(this@MainActivity)) {
                startActivity(Permissions.overlayScreen(this@MainActivity))
            }
            permRow("Accessibility", "Types straight into other apps", Permissions.accessibility(this@MainActivity)) {
                startActivity(Permissions.accessibilityScreen())
            }
        }
        footer("If Accessibility is greyed out, open Android Settings, go to Apps, InfiniFlow, tap the three dots, and allow restricted settings. Without Accessibility, text goes to the clipboard.")

        // FlowDot
        section("FlowDot")
        card {
            linkRow("Show FlowDot") {
                when {
                    !Permissions.overlay(this@MainActivity) -> toast("Turn on Display over other apps first")
                    !Permissions.microphone(this@MainActivity) -> toast("Allow the microphone first")
                    else -> { FlowDotService.start(this@MainActivity); toast("FlowDot is on") }
                }
            }
            divider()
            linkRow("Hide FlowDot") { FlowDotService.stop(this@MainActivity) }
        }
        footer("FlowDot floats over other apps. Tap it to dictate, tap again to stop.")

        // Dictation
        section("Dictation")
        card {
            valueRow("Engine", if (Settings.engine == "offline") "On this phone" else "Groq cloud") {
                Settings.engine = if (Settings.engine == "offline") "cloud" else "offline"
                render()
            }
            divider()
            valueRow("Language", when (Settings.language) { "en" -> "English"; "hi" -> "Hindi"; else -> "Auto" }) {
                Settings.language = when (Settings.language) { "auto" -> "en"; "en" -> "hi"; else -> "auto" }
                render()
            }
            divider()
            valueRow("Writing style", Settings.style.replaceFirstChar { it.uppercase() }) {
                Settings.style = when (Settings.style) {
                    "auto" -> "casual"; "casual" -> "formal"; "formal" -> "notes"; "notes" -> "code"; else -> "auto"
                }
                render()
            }
        }
        footer("Auto picks a style from the app you type in: mail is formal, chat apps casual, terminals code, others notes.")

        section("Groq key")
        card {
            val key = field("Paste your Groq API key", Settings.groqKey, singleLine = true)
            divider()
            buttonRow("Save key") {
                Settings.groqKey = key.text.toString()
                toast(if (GroqClient.validKey(Settings.groqKey)) "Key saved" else "That doesn't look like a Groq key")
            }
        }

        // Cleanup
        section("Cleanup")
        card {
            valueRow("Filler words", Settings.fillerLevel.replaceFirstChar { it.uppercase() }) {
                Settings.fillerLevel = when (Settings.fillerLevel) { "full" -> "light"; "light" -> "off"; else -> "full" }
                render()
            }
            divider()
            switchRow("Spoken punctuation", "Say \"comma\", \"full stop\", \"new line\"", Settings.spokenPunctuation) {
                Settings.spokenPunctuation = it
            }
            divider()
            switchRow("Context-aware polish", "Cloud model reads each sentence", Settings.llmCleanup) {
                Settings.llmCleanup = it
            }
        }
        footer("Context-aware polish reads the whole sentence before removing words, so explanations keep the words that carry meaning. It sends the text to Groq. Offline dictation uses the rules only.")

        // Offline model
        section("Offline model")
        card {
            val names = ModelManager.packNames(this@MainActivity)
            val pack = Settings.pack
            val installed = ModelManager.isInstalled(this@MainActivity, pack)
            valueRow("Pack", pack) {
                if (names.size > 1) {
                    Settings.pack = names[(names.indexOf(pack) + 1) % names.size]
                    render()
                }
            }
            divider()
            val status = TextView(this@MainActivity).apply {
                text = if (installed) "Installed" else "Not installed"
                textSize = 14f
                setTextColor(p.mute)
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            modelStatus = status
            addView(status)
            divider()
            linkRow("Download pack") {
                bg.execute {
                    try {
                        ModelManager.download(this@MainActivity, pack) { msg -> runOnUiThread { modelStatus?.text = msg } }
                    } catch (e: Exception) {
                        runOnUiThread { modelStatus?.text = e.message ?: "Download failed" }
                    }
                }
            }
        }
        footer("Download links and checksums are set in assets/models/manifest.json. A file with no link or checksum is refused.")

        // Dictionary
        section("Dictionary")
        card {
            val dict = field("Canonical | alias one, alias two", db.terms().joinToString("\n") { t ->
                if (t.aliases.isEmpty()) t.canonical else "${t.canonical} | ${t.aliases.joinToString(", ")}"
            }, singleLine = false)
            divider()
            buttonRow("Save dictionary") {
                db.replaceTerms(dict.text.toString().lines())
                toast("Dictionary saved")
            }
        }

        // Snippets
        section("Snippets")
        card {
            val snips = field("Trigger | text it expands to", db.snippets().joinToString("\n") { "${it.trigger} | ${it.text}" }, singleLine = false)
            divider()
            buttonRow("Save snippets") {
                db.replaceSnippets(snips.text.toString().lines())
                toast("Snippets saved")
            }
        }

        // Learned corrections
        section("Learned corrections")
        card {
            val learned = db.corrections()
            if (learned.isEmpty()) {
                infoText("Nothing learned yet. Correct a dictation in History and it will be remembered here.")
            }
            learned.forEachIndexed { i, c ->
                if (i > 0) divider()
                linkRow("${c.from}  \u2192  ${c.to}", "Used ${c.count} time${if (c.count == 1) "" else "s"}. Tap to remove.") {
                    db.deleteCorrection(c.from, c.to)
                    toast("Removed")
                    render()
                }
            }
        }

        // History
        section("History")
        card {
            switchRow("Keep history on this phone", null, Settings.keepHistory) { Settings.keepHistory = it }
            divider()
            linkRow("Clear history", danger = true) {
                db.clearHistory()
                toast("History cleared")
                render()
            }
            db.history(15).forEach { h ->
                divider()
                linkRow(h.cleaned.ifBlank { "(empty)" }, h.raw.take(90)) {
                    showCorrectionDialog(h.cleaned)
                }
            }
        }
        footer("Tap a history item to correct it. Changed words are learned, so the same mistake is fixed next time.")

        // Appearance
        section("Appearance")
        card {
            themePicker()
        }
        footer("Colour theme for this screen. Choose the look you like.")
    }

    // ---------- Backdrop: soft colour glows behind the glass ----------

    private fun drawBackdrop(p: Pal) {
        backdrop.removeAllViews()
        backdrop.setBackgroundColor(p.bg)
        val a = glow(p.accent, 0.55f, 340)
        a.layoutParams = FrameLayout.LayoutParams(dp(340), dp(340), Gravity.TOP or Gravity.START).apply {
            setMargins(dp(-90), dp(-40), 0, 0)
        }
        val b = glow(p.glow, 0.7f, 300)
        b.layoutParams = FrameLayout.LayoutParams(dp(300), dp(300), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(-80), dp(120))
        }
        backdrop.addView(a)
        backdrop.addView(b)
        if (Build.VERSION.SDK_INT >= 31) {
            backdrop.setRenderEffect(RenderEffect.createBlurEffect(120f, 120f, Shader.TileMode.CLAMP))
        }
    }

    private fun glow(color: Int, strength: Float, sizeDp: Int): View = View(this).apply {
        background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(sizeDp) / 2f
            colors = intArrayOf(Theme.alpha(color, strength), Theme.alpha(color, 0f))
            setGradientCenter(0.5f, 0.5f)
        }
    }

    // ---------- Building blocks ----------

    private fun section(title: String) = root.addView(TextView(this).apply {
        text = title.uppercase()
        textSize = 13f
        setTextColor(pal.mute)
        setPadding(dp(20), dp(26), dp(20), dp(8))
    })

    private fun footer(text: String) = root.addView(TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(pal.mute)
        setPadding(dp(20), dp(8), dp(20), 0)
    })

    private fun infoText(text: String) = currentCard().addView(TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(pal.mute)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    })

    /** A glass card. Rows are added to it through the block. */
    private fun card(block: LinearLayout.() -> Unit) {
        val p = pal
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Theme.alpha(p.card, if (p.dark) 0.55f else 0.72f))
                setStroke(dp(1), Theme.alpha(p.ink, 0.10f))
            }
            clipToOutline = true
        }
        root.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), 0, dp(16), 0)
        })
        c.block()
    }

    private fun LinearLayout.addView(v: View) = addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    private fun LinearLayout.divider() {
        addView(View(context).apply { setBackgroundColor(Theme.alpha(pal.ink, 0.12f)) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(dp(16), 0, 0, 0) })
    }

    private fun ripple(v: View) {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        v.setBackgroundResource(tv.resourceId)
    }

    /** Title on the left, optional subtitle under it, and something on the right. */
    private fun rowLayout(title: String, subtitle: String?, danger: Boolean = false, onTap: (() -> Unit)?, right: View?): LinearLayout {
        val p = pal
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minimumHeight = dp(48)
            val text = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    this.text = title
                    textSize = 17f
                    setTextColor(if (danger) 0xFFFF453A.toInt() else p.ink)
                })
                if (subtitle != null) addView(TextView(context).apply {
                    this.text = subtitle
                    textSize = 13f
                    setTextColor(p.mute)
                    setPadding(0, dp(2), 0, 0)
                })
            }
            addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (right != null) addView(right)
            if (onTap != null) {
                isClickable = true
                ripple(this)
                setOnClickListener { onTap() }
            }
        }
    }

    private fun valueRow(title: String, value: String, onTap: () -> Unit) {
        val p = pal
        val right = TextView(this).apply {
            text = "$value  \u203A"
            textSize = 17f
            setTextColor(p.mute)
        }
        (root.getChildAt(root.childCount - 1) as LinearLayout).addView(rowLayout(title, null, false, onTap, right))
    }

    private fun linkRow(title: String, subtitle: String? = null, danger: Boolean = false, onTap: () -> Unit) {
        val right = TextView(this).apply {
            text = "\u203A"
            textSize = 22f
            setTextColor(pal.mute)
        }
        currentCard().addView(rowLayout(title, subtitle, danger, onTap, right))
    }

    private fun permRow(title: String, subtitle: String, granted: Boolean, grant: () -> Unit) {
        val p = pal
        val right = TextView(this).apply {
            text = if (granted) "Allowed" else "Set up  \u203A"
            textSize = 15f
            setTextColor(if (granted) p.mute else p.accent)
        }
        currentCard().addView(rowLayout(title, subtitle, false, if (granted) null else grant, right))
    }

    private fun switchRow(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
        val p = pal
        val sw = Switch(this).apply {
            isChecked = on
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.WHITE, Color.WHITE))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(p.accent, Theme.alpha(p.ink, 0.25f)))
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        currentCard().addView(rowLayout(title, subtitle, false, null, sw))
    }

    private fun buttonRow(label: String, onTap: () -> Unit) {
        val p = pal
        val tv = TextView(this).apply {
            text = label
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(p.accent)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            ripple(this)
            setOnClickListener { onTap() }
        }
        currentCard().addView(tv)
    }

    private fun field(hint: String, initial: String, singleLine: Boolean): EditText {
        val p = pal
        val e = EditText(this).apply {
            this.hint = hint
            setText(initial)
            setHintTextColor(p.mute)
            setTextColor(p.ink)
            textSize = 16f
            background = null
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isSingleLine = singleLine
            if (!singleLine) minLines = 4
            gravity = Gravity.TOP
        }
        currentCard().addView(e)
        return e
    }

    private fun themePicker() {
        val p = pal
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        Theme.all.forEach { t ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(t.bg)
                    setStroke(dp(if (t.id == p.id) 3 else 1), if (t.id == p.id) t.accent else Theme.alpha(p.ink, 0.25f))
                }
                contentDescription = t.name
                setOnClickListener {
                    Settings.theme = t.id
                    render()
                }
            }
            val dot = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.accent) }
            }
            val cell = FrameLayout(this)
            cell.addView(swatch, FrameLayout.LayoutParams(dp(40), dp(40)))
            cell.addView(dot, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
            row.addView(cell, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        currentCard().addView(row)
        currentCard().addView(TextView(this).apply {
            text = p.name
            textSize = 14f
            setTextColor(p.mute)
            setPadding(dp(16), 0, dp(16), dp(12))
        })
    }

    /** The card most recently added to the screen, where rows go. */
    private fun currentCard(): LinearLayout = root.getChildAt(root.childCount - 1) as LinearLayout

    private fun showCorrectionDialog(cleaned: String) {
        val edit = EditText(this).apply {
            setText(cleaned)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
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
