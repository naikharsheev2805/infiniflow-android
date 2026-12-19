package app.infiniflow.dictation.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.text.Cleanup
import java.util.concurrent.Executors

/** Settings, dictionary, snippets, offline model and history. One scrollable screen, built in code. */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private var modelStatus: TextView? = null
    private val bg = Executors.newSingleThreadExecutor()

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { addView(root) })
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

    private fun render() {
        root.removeAllViews()
        val db = Db.get(this)

        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        heading("InfiniFlow $version")
        para("Hold the blue button in the keyboard to dictate. Everything else is set here.")

        heading("1. Permissions")
        para("Two are pop-up dialogs. Two are switches you turn on in Android's settings screens.")
        permRow("Microphone (dialog)", Permissions.microphone(this)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        permRow("Notifications (dialog, Android 13+)", Permissions.notifications(this)) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        permRow("Display over other apps (switch, needed for the bubble)", Permissions.overlay(this)) {
            startActivity(Permissions.overlayScreen(this))
        }
        permRow("Accessibility (switch, optional: types straight into apps)", Permissions.accessibility(this)) {
            startActivity(Permissions.accessibilityScreen())
        }
        para("If Accessibility is greyed out, Android is blocking sideloaded apps. Open Android Settings > Apps > InfiniFlow, tap the three dots at the top right, choose 'Allow restricted settings', then come back here and turn Accessibility on. Without it, dictated text is copied to the clipboard instead.")

        heading("2. FlowDot (floating dot)")
        para("FlowDot is the floating dot that works over other apps. Tap it to dictate, tap again to stop.")
        button("Show FlowDot") {
            when {
                !Permissions.overlay(this) -> toast("Turn on 'Display over other apps' first")
                !Permissions.microphone(this) -> toast("Allow the microphone first")
                else -> { FlowDotService.start(this); toast("FlowDot is on") }
            }
        }
        button("Hide FlowDot") { FlowDotService.stop(this) }

        heading("3. Keyboard (alternative)")
        para("The keyboard is the other way to dictate: hold its blue button inside any text box.")
        button("Enable the InfiniFlow keyboard") {
            startActivity(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        button("Choose the InfiniFlow keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }

        heading("4. Engine")
        button(if (Settings.engine == "offline") "Engine: offline (on this phone)" else "Engine: cloud (Groq Whisper)") {
            Settings.engine = if (Settings.engine == "offline") "cloud" else "offline"
            render()
        }
        val keyField = EditText(this).apply {
            hint = "Groq API key (only needed for cloud)"
            setText(Settings.groqKey)
            setSingleLine(true)
        }
        root.addView(keyField)
        button("Save key") {
            Settings.groqKey = keyField.text.toString()
            toast(if (GroqClient.validKey(Settings.groqKey)) "Key saved" else "That doesn't look like a Groq key")
        }
        button("Language: ${Settings.language}") {
            Settings.language = when (Settings.language) { "auto" -> "en"; "en" -> "hi"; else -> "auto" }
            render()
        }
        button("Style: ${Settings.style}") {
            Settings.style = when (Settings.style) {
                "auto" -> "casual"; "casual" -> "formal"; "formal" -> "notes"; "notes" -> "code"; else -> "auto"
            }
            render()
        }

        heading("5. Cleanup")
        button("Filler words: ${Settings.fillerLevel}  (tap to change)") {
            Settings.fillerLevel = when (Settings.fillerLevel) { "full" -> "light"; "light" -> "off"; else -> "full" }
            render()
        }
        toggle("Spoken punctuation (comma, full stop, new line)", Settings.spokenPunctuation) { Settings.spokenPunctuation = it }
        toggle("Cloud polish after cleanup (sends text to Groq)", Settings.llmCleanup) { Settings.llmCleanup = it }
        para("Style 'auto' picks a style from the app you type in: mail = formal, chat apps = casual, terminals/editors = code, others = notes.")

        heading("6. Offline model")
        val names = ModelManager.packNames(this)
        val pack = Settings.pack
        val installed = ModelManager.isInstalled(this, pack)
        para("Pack: $pack. ${if (installed) "Installed." else "Not installed."}")
        button("Download pack '$pack'") {
            val s = modelStatus
            bg.execute {
                try {
                    ModelManager.download(this, pack) { msg -> runOnUiThread { s?.text = msg } }
                } catch (e: Exception) {
                    runOnUiThread { s?.text = e.message ?: "Download failed" }
                }
            }
        }
        modelStatus = TextView(this).apply { setTextColor(Color.DKGRAY); setPadding(0, dp(4), 0, dp(8)) }
        root.addView(modelStatus)
        if (names.size > 1) {
            button("Next pack (${names.joinToString()})") {
                Settings.pack = names[(names.indexOf(pack) + 1) % names.size]
                render()
            }
        }
        para("Packs and their checksums are in assets/models/manifest.json. A download with no link or checksum is refused.")

        heading("7. Dictionary")
        para("One per line: Canonical | alias one, alias two. Example: Shruti | shruti, shroodi")
        val dictField = multiline(db.terms().joinToString("\n") { t ->
            if (t.aliases.isEmpty()) t.canonical else "${t.canonical} | ${t.aliases.joinToString(", ")}"
        })
        root.addView(dictField)
        button("Save dictionary") {
            db.replaceTerms(dictField.text.toString().lines())
            toast("Dictionary saved")
        }

        heading("8. Snippets")
        para("One per line: trigger phrase | text it expands to.")
        val snipField = multiline(db.snippets().joinToString("\n") { "${it.trigger} | ${it.text}" })
        root.addView(snipField)
        button("Save snippets") {
            db.replaceSnippets(snipField.text.toString().lines())
            toast("Snippets saved")
        }

        heading("9. History")
        toggle("Keep history on this phone", Settings.keepHistory) { Settings.keepHistory = it }
        button("Clear history") {
            db.clearHistory()
            toast("History cleared")
            render()
        }
        db.history(15).forEach { h ->
            para(h.cleaned.ifBlank { "(empty)" })
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            val edit = multiline(h.cleaned)
            box.addView(edit)
            box.addView(Button(this).apply {
                text = "Save corrections"
                setOnClickListener {
                    val pairs = Cleanup.wordSubstitutions(h.cleaned, edit.text.toString())
                    pairs.forEach { (from, to) -> db.addCorrection(from, to) }
                    toast(if (pairs.isEmpty()) "No word swaps found" else "Learned ${pairs.size} correction(s)")
                }
            })
            root.addView(box)
            root.addView(Button(this).apply {
                text = "Correct this"
                setOnClickListener { box.visibility = if (box.visibility == View.GONE) View.VISIBLE else View.GONE }
            })
        }
    }

    private fun permRow(label: String, granted: Boolean, grant: () -> Unit) =
        button("${if (granted) "Done" else "Grant"}: $label") { if (!granted) grant() }

    override fun onResume() {
        super.onResume()
        if (::root.isInitialized) render()
    }

    private fun heading(t: String) = root.addView(TextView(this).apply {
        text = t
        textSize = 18f
        setTextColor(Color.BLACK)
        setPadding(0, dp(18), 0, dp(4))
        gravity = Gravity.START
    })

    private fun para(t: String) = root.addView(TextView(this).apply {
        text = t
        textSize = 14f
        setTextColor(Color.DKGRAY)
        setPadding(0, dp(2), 0, dp(6))
    })

    private fun button(label: String, onClick: () -> Unit) = root.addView(Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    })

    private fun toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = button("${if (on) "[on]" else "[off]"}  $label") {
        onChange(!on)
        render()
    }

    /** A text box for editing lists. The caller decides where it is placed on screen. */
    private fun multiline(initial: String): EditText = EditText(this).apply {
        setText(initial)
        minLines = 3
        gravity = Gravity.TOP
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
