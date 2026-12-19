package app.infiniflow.dictation

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * The full InfiniFlow editor: Home (stats, usage, recent), Style, Dictionary, Snippets, Settings.
 * The island only does quick actions; everything editable lives here.
 */
class MainActivity : Activity() {

    private val tabs = listOf("Home", "Style", "Dictionary", "Snippets", "Settings")
    private val tabIcons = listOf(R.drawable.ic_home, R.drawable.ic_style, R.drawable.ic_dictionary, R.drawable.ic_snippet, R.drawable.ic_settings)
    private val pages = arrayOfNulls<View>(5)
    private var current = 0
    private var ready = false

    // Account sign-in state while the form is open.
    private var accountIsPhone = false
    private var accountContact = ""
    private var accountCode = ""
    private var accountSentType: String? = null

    private lateinit var pal: Palette
    private lateinit var ui: Ui
    private lateinit var content: FrameLayout
    private lateinit var tabBar: LinearLayout

    private val matchParent = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrapContent = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        pal = Themes.resolve(Prefs.theme, this)
        ui = Ui(this, pal)
        window.statusBarColor = pal.bg
        window.navigationBarColor = pal.card

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bg)
            fitsSystemWindows = true
        }
        content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(matchParent, 0, 1f)
        }
        tabBar = buildTabBar()
        root.addView(content)
        root.addView(tabBar)
        setContentView(root)

        ready = true
        show(0)
    }

    override fun onPause() {
        super.onPause()
        // Save settings and lists online whenever the app goes to the background.
        Cloud.pushSettings()
        Cloud.pushLists()
    }

    override fun onResume() {
        super.onResume()
        if (ready) show(current)  // refresh Home stats and permission state after returning from Settings
    }

    private fun buildTabBar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(pal.card)
        setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(12))
        tabs.forEachIndexed { i, name ->
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, wrapContent, 1f)
                isClickable = true
                setOnClickListener { if (current != i) show(i) }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(tabIcons[i])
                    layoutParams = LinearLayout.LayoutParams(ui.dp(22), ui.dp(22))
                })
                addView(TextView(this@MainActivity).apply {
                    text = name
                    gravity = Gravity.CENTER_HORIZONTAL
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent)
                    textSize = 11f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(0, ui.dp(4), 0, 0)
                })
            })
        }
    }

    private fun paintTabs() {
        for (i in 0 until tabBar.childCount) {
            val tab = tabBar.getChildAt(i) as LinearLayout
            val color = if (i == current) pal.accent else pal.mute
            (tab.getChildAt(0) as ImageView).setColorFilter(color)
            (tab.getChildAt(1) as TextView).setTextColor(color)
        }
    }

    private fun show(i: Int) {
        current = i
        paintTabs()
        // Home and Settings always rebuild so they show fresh numbers and permission state.
        if (pages[i] == null || i == 0 || i == 4) {
            pages[i] = try { build(i) } catch (e: Throwable) { errorPage(e) }
        }
        content.removeAllViews()
        content.addView(pages[i])
        ui.reveal(pages[i]!!)
    }

    /** Shows the real error on screen instead of closing the app, so it can be reported and fixed. */
    private fun errorPage(e: Throwable): View {
        val col = ui.column()
        col.addView(ui.title("This page failed to load"))
        col.addView(ui.caption("Send this text to the developer:"))
        val c = ui.card()
        c.addView(ui.text(e.toString(), 14f, pal.ink, true))
        e.stackTrace.take(8).forEach { c.addView(ui.caption(it.toString())) }
        col.addView(c)
        return scroll(col)
    }

    private fun build(i: Int): View = when (i) {
        0 -> homePage()
        1 -> stylePage()
        2 -> rulesPage(isDict = true)
        3 -> rulesPage(isDict = false)
        else -> settingsPage()
    }

    private fun scroll(col: LinearLayout): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        col.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(28))
        addView(col)
    }

    private fun copyText(s: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("infiniflow", s))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    // ---------- Home ----------

    private fun homePage(): View {
        val col = ui.column()
        val hist = Prefs.history
        val s = Stats.summary(hist)
        col.addView(ui.title("Home"))
        col.addView(ui.caption("Your dictation at a glance."))

        col.addView(ui.section("Today"))
        val tiles = listOf(
            Triple("Dictations today", s.dictationsToday.toDouble()) { v: Double -> Math.round(v).toString() },
            Triple("Words today", s.wordsToday.toDouble()) { v: Double -> Math.round(v).toString() },
            Triple("Minutes spoken today", s.minutesToday) { v: Double -> String.format("%.1f", v) },
            Triple("Words this week", s.wordsWeek.toDouble()) { v: Double -> Math.round(v).toString() },
            Triple("Average words per minute", s.avgWpm.toDouble()) { v: Double -> Math.round(v).toString() },
            Triple("Typing time saved", s.savedMinutes) { v: Double ->
                if (v >= 60) String.format("%.1fh", v / 60) else "${Math.round(v)}m"
            }
        )
        tiles.chunked(2).forEachIndexed { rowIdx, pair ->
            val r = ui.row()
            pair.forEachIndexed { colIdx, t ->
                val card = statCard(t.first, t.second, t.third)
                r.addView(card)
                ui.reveal(card, (rowIdx * 2 + colIdx) * 50L)
            }
            col.addView(r)
        }

        col.addView(ui.section("Groq free audio"))
        val u = Stats.usage(hist)
        val uc = ui.card()
        uc.addView(ui.text("Last hour", 14f, pal.ink, true))
        uc.addView(ui.progressBar(u.hourFrac))
        uc.addView(ui.caption("${Math.round(u.hourFrac * 100)}% used · resets in ${u.hourResetMin} min"))
        uc.addView(ui.text("Last 24 hours", 14f, pal.ink, true).apply { setPadding(0, ui.dp(10), 0, 0) })
        uc.addView(ui.progressBar(u.dayFrac))
        uc.addView(ui.caption("${Math.round(u.dayFrac * 100)}% used · resets in ${u.dayResetMin} min"))
        col.addView(uc)

        col.addView(ui.section("Recent"))
        val recent = hist.take(5)
        if (recent.isEmpty()) {
            col.addView(ui.card().apply {
                addView(ui.text("Nothing yet. Your first dictation shows up here.", 14f, pal.mute))
            })
        } else {
            recent.forEachIndexed { i, h ->
                val c = entryCard(h)
                col.addView(c)
                ui.reveal(c, 60L * i)
            }
        }
        return scroll(col)
    }

    private fun statCard(label: String, target: Double, format: (Double) -> String): LinearLayout {
        val c = ui.card().apply {
            layoutParams = LinearLayout.LayoutParams(0, wrapContent, 1f).apply { setMargins(ui.dp(4), 0, ui.dp(4), ui.dp(8)) }
        }
        val num = ui.text("0", 24f, pal.ink, true)
        c.addView(num)
        c.addView(ui.text(label, 12f, pal.mute).apply { setPadding(0, ui.dp(2), 0, 0) })
        ui.countUp(num, target, format)
        return c
    }

    private fun entryCard(h: Hist): LinearLayout {
        val c = ui.card()
        c.addView(ui.text(h.out, 15f, pal.ink))
        c.addView(ui.caption("${h.words} words · ${String.format("%.1f", h.secs)} s · ${h.mode}"))
        val actions = ui.row()
        actions.addView(ui.button("Copy") { copyText(h.out) })
        actions.addView(ui.button("Edit") { showEdit(h) })
        actions.addView(ui.button("Delete") {
            Prefs.history = Prefs.history.filter { it.t != h.t }
            show(0)
        })
        c.addView(actions)
        return c
    }

    // ---------- Style ----------

    private fun stylePage(): View {
        val col = ui.column()
        col.addView(ui.title("Style"))
        col.addView(ui.caption("How InfiniFlow rewrites what you say."))

        val styles = listOf(
            Triple("clean", "Clean", "Removes ums and repeats, fixes punctuation. Keeps your words."),
            Triple("email", "Email", "A polished, friendly email body. Nothing is invented."),
            Triple("chat", "Chat", "A short, casual message for Slack or texts."),
            Triple("prompt", "Prompt", "A clear request for an AI coding assistant."),
            Triple("notes", "Notes", "Concise bullet-point notes."),
            Triple("custom", "Custom", "Follows the instruction you write below."),
            Triple("raw", "Raw", "Your words exactly as spoken.")
        )
        val customBox = ui.input("Describe how to write…", Prefs.custom, multi = true) { Prefs.custom = it }
        customBox.visibility = if (Prefs.mode == "custom") View.VISIBLE else View.GONE

        styles.forEachIndexed { idx, style ->
            val (id, name, desc) = style
            val on = Prefs.mode == id
            val c = ui.card()
            c.isClickable = true
            c.addView(ui.text(name, 16f, if (on) pal.accent else pal.ink, true))
            c.addView(ui.caption(desc))
            c.setOnClickListener {
                Prefs.mode = id
                pages[1] = null
                show(1)
            }
            col.addView(c)
            ui.reveal(c, 25L * idx)
        }
        col.addView(customBox)

        col.addView(ui.section("Tone"))
        val toneCard = ui.card()
        toneCard.addView(ui.caption("For Hindi and Gujarati, respectful uses आप and તમે, casual uses तुम and તું. You can also say \"change the tone to respectful\"."))
        toneCard.addView(ui.chipRow(listOf("respectful", "neutral", "casual").map { t ->
            ui.chip(t.replaceFirstChar { it.uppercase() }, Prefs.tone == t) { Prefs.tone = t; pages[1] = null; show(1) }
        }))
        col.addView(toneCard)

        col.addView(ui.section("Voice"))
        val vc = ui.card()
        vc.addView(ui.text("AI clean-up", 15f, pal.ink, true))
        vc.addView(ui.caption("Uses Groq to polish text. Off keeps only the rule-based cleanup."))
        vc.addView(ui.chipRow(listOf(
            ui.chip("On", Prefs.aiClean) { Prefs.aiClean = true; pages[1] = null; show(1) },
            ui.chip("Off", !Prefs.aiClean) { Prefs.aiClean = false; pages[1] = null; show(1) }
        )))
        vc.addView(ui.caption("Wake word: say \"Hey <name>\" to give a command, such as \"make this formal\"."))
        vc.addView(ui.input("InfiniFlow", Prefs.wake) { Prefs.wake = it })
        col.addView(vc)

        return scroll(col)
    }

    // ---------- Dictionary and Snippets ----------

    private fun rulesPage(isDict: Boolean): View {
        val col = ui.column()
        col.addView(ui.title(if (isDict) "Dictionary" else "Snippets"))
        col.addView(ui.caption(
            if (isDict) "Fix words InfiniFlow keeps getting wrong. For example, \"cooper netties\" becomes \"Kubernetes\"."
            else "Say a short phrase and InfiniFlow expands it. For example, \"my address\" becomes your full address."
        ))

        val rules = (if (isDict) Prefs.dict else Prefs.snips).toMutableList()
        fun save() {
            if (isDict) Prefs.dict = rules.toList() else Prefs.snips = rules.toList()
        }
        val list = ui.column()
        lateinit var redraw: () -> Unit

        fun rowFor(i: Int, r: Rule): View {
            val c = ui.card()
            c.addView(ui.input(if (isDict) "Heard as" else "Say", r.from) {
                rules[i] = rules[i].copy(from = it)
                save()
            })
            c.addView(ui.input(if (isDict) "Write as" else "Expands to", r.to, multi = !isDict) {
                rules[i] = rules[i].copy(to = it)
                save()
            })
            c.addView(ui.button("Remove") {
                rules.removeAt(i)
                save()
                redraw()
            })
            return c
        }

        redraw = {
            list.removeAllViews()
            rules.forEachIndexed { i, r ->
                val card = rowFor(i, r)
                list.addView(card)
                ui.reveal(card, 30L * i)
            }
        }
        redraw()
        col.addView(list)

        col.addView(ui.button("Add entry", primary = true) {
            rules.add(Rule("", ""))
            save()
            redraw()
        })
        return scroll(col)
    }

    // ---------- Settings ----------

    /** Edit a past dictation. Your changes become suggestions for approval, not automatic rules. */
    private fun showEdit(h: Hist) {
        val field = EditText(this).apply {
            setText(h.out)
            setSelection(h.out.length)
            setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Edit dictation")
            .setMessage("Your changes are suggested for approval under Settings. Nothing changes until you approve it.")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                val edited = field.text.toString()
                if (edited.isNotBlank() && edited != h.out) {
                    Learning.learnFrom(h.out, edited)
                    Prefs.history = Prefs.history.map { if (it.t == h.t) it.copy(out = edited) else it }
                    Toast.makeText(this, "Saved. Check Settings for suggested fixes.", Toast.LENGTH_LONG).show()
                    show(0)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(m: String) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    }

    /** Email or phone sign-in, so the data survives a reinstall. */
    private fun accountCard(): LinearLayout {
        val c = ui.card()
        if (Prefs.cloudLinked) {
            c.addView(ui.text("Signed in", 15f, pal.ink, true))
            c.addView(ui.caption("As ${Prefs.cloudContact}. Your dictations, dictionary, snippets and settings are saved to this account and come back on any phone you sign in on."))
            c.addView(ui.button("Sign out") {
                Cloud.signOut()
                show(4)
            })
            return c
        }
        c.addView(ui.text("Keep your data", 15f, pal.ink, true))
        c.addView(ui.caption("Right now your data belongs to this phone. Uninstalling the app would delete it. Sign in to keep it and get it back after a reinstall."))
        c.addView(ui.chipRow(listOf(
            ui.chip("Email", !accountIsPhone) { accountIsPhone = false; accountSentType = null; show(4) },
            ui.chip("Phone", accountIsPhone) { accountIsPhone = true; accountSentType = null; show(4) }
        )))
        c.addView(ui.input(if (accountIsPhone) "+91 98765 43210" else "you@example.com", accountContact) {
            accountContact = it.trim()
        })
        if (accountSentType == null) {
            c.addView(ui.button("Send code", true) { sendCode() })
        } else {
            c.addView(ui.caption("Enter the 6-digit code we sent."))
            c.addView(ui.input("6-digit code", "") { accountCode = it.trim() })
            c.addView(ui.button("Verify", true) { verifyCode() })
            c.addView(ui.button("Send a new code") { accountSentType = null; show(4) })
        }
        return c
    }

    private fun sendCode() {
        val contact = accountContact
        if (contact.isBlank()) {
            toast("Enter your email or phone number first")
            return
        }
        val isPhone = accountIsPhone
        Thread {
            try {
                val type = if (isPhone) Cloud.sendPhoneCode(contact) else Cloud.sendEmailCode(contact)
                runOnUiThread {
                    accountSentType = type
                    show(4)
                    toast("Code sent")
                }
            } catch (e: Throwable) {
                runOnUiThread { toast("Couldn't send the code: ${e.message?.take(120)}") }
            }
        }.start()
    }

    private fun verifyCode() {
        val contact = accountContact
        val isPhone = accountIsPhone
        val type = accountSentType ?: return
        val code = accountCode
        Thread {
            try {
                Cloud.verifyCode(contact, isPhone, code, type)
                Cloud.restoreAsync { err ->
                    runOnUiThread {
                        accountSentType = null
                        show(4)
                        toast(if (err == null) "Signed in. Your data is back." else "Signed in, but restoring failed: ${err.take(100)}")
                    }
                }
            } catch (e: Throwable) {
                runOnUiThread { toast("Sign-in failed: ${e.message?.take(120)}") }
            }
        }.start()
    }

    private fun settingsPage(): View {
        val col = ui.column()
        col.addView(ui.title("Settings"))
        col.addView(ui.caption("Everything is saved as you change it."))

        col.addView(ui.section("Permissions"))
        val pc = ui.card()
        pc.addView(permRow(R.drawable.ic_mic, "Microphone", Perms.mic(this)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        })
        pc.addView(permRow(R.drawable.ic_overlay, "Display over other apps", Perms.overlay(this)) {
            startActivity(Perms.overlayIntent(this))
        })
        pc.addView(permRow(R.drawable.ic_access, "Accessibility", Perms.accessibility(this)) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(pc)

        col.addView(ui.section("Account"))
        col.addView(accountCard())

        col.addView(ui.section("Groq API key"))
        val kc = ui.card()
        kc.addView(ui.caption("Free at console.groq.com/keys. Stored only on this device."))
        kc.addView(ui.input("gsk_…", Prefs.groqKey, password = true) { Prefs.groqKey = it })
        col.addView(kc)

        col.addView(ui.section("Language"))
        val langs = listOf(
            "en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch",
            "pt" to "Português", "ko" to "한국어", "ja" to "日本語", "zh" to "中文",
            "hi" to "हिन्दी", "gu" to "ગુજરાતી", "mr" to "मराठी", "bn" to "বাংলা", "pa" to "ਪੰਜਾਬੀ",
            "ta" to "தமிழ்", "te" to "తెలుగు", "kn" to "ಕನ್ನಡ", "ml" to "മലയാളം", "ur" to "اردو",
            "ar" to "العربية", "auto" to "Auto"
        )
        val lc = ui.card()
        lc.addView(ui.chipRow(langs.map { (code, label) ->
            ui.chip(label, Prefs.lang == code) { Prefs.lang = code; pages[4] = null; show(4) }
        }))
        col.addView(lc)

        col.addView(ui.section("Theme"))
        val tc = ui.card()
        tc.addView(ui.text("Ambient", 15f, pal.ink, true))
        tc.addView(ui.caption(
            if (Prefs.ambient) "On. The colors follow the app you're typing in, so a single theme can't be picked."
            else "Off. Pick one palette below for the island and keyboard. Ambient needs Accessibility and Android 11 or newer."
        ))
        tc.addView(ui.chipRow(listOf(
            ui.chip(if (Prefs.ambient) "Ambient: on" else "Ambient: off", Prefs.ambient) {
                Prefs.ambient = !Prefs.ambient
                recreate()
            }
        )))
        if (!Prefs.ambient) {
            val themeChips = mutableListOf(
                ui.chip("Auto", Prefs.theme == Themes.AUTO) { Prefs.theme = Themes.AUTO; recreate() }
            )
            Themes.ALL.forEach { t ->
                themeChips.add(ui.chip(t.name, Prefs.theme == t.id) { Prefs.theme = t.id; recreate() })
            }
            tc.addView(ui.chipRow(themeChips))
        }
        col.addView(tc)

        col.addView(ui.section("Island"))
        val ic = ui.card()
        val islandOn = InfiniFlowOverlayService.running
        ic.addView(ui.text("FlowDot", 15f, pal.ink, true))
        ic.addView(ui.caption("A small dot over other apps. Tap it to dictate anywhere, and drag it where your thumb is."))
        ic.addView(ui.chipRow(listOf(
            ui.chip(if (islandOn) "Turn off" else "Turn on", islandOn) {
                if (islandOn) {
                    InfiniFlowOverlayService.stop(this)
                } else if (Perms.overlay(this) && Perms.mic(this)) {
                    try {
                        InfiniFlowOverlayService.start(this)
                        window.decorView.postDelayed({
                            if (!InfiniFlowOverlayService.running) {
                                val why = InfiniFlowOverlayService.lastError ?: "the service did not start"
                                Toast.makeText(this, "FlowDot did not start: $why", Toast.LENGTH_LONG).show()
                            }
                        }, 1500)
                    } catch (e: Throwable) {
                        Toast.makeText(this, "FlowDot failed to launch: $e", Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(this, "Allow display over other apps and the microphone first.", Toast.LENGTH_LONG).show()
                }
                window.decorView.postDelayed({ pages[4] = null; show(4) }, 400)
            },
            ui.chip("Reset position", false) {
                Prefs.islandX = -1
                Prefs.islandY = -1
                Toast.makeText(this, "The island returns to its automatic spot.", Toast.LENGTH_SHORT).show()
            }
        )))
        col.addView(ic)

        col.addView(ui.section("Suggested fixes"))
        val suggestions = Learning.pending()
        val sc = ui.card()
        if (suggestions.isEmpty()) {
            sc.addView(ui.caption("When you edit a past dictation, the changes you make show up here for approval."))
        } else {
            suggestions.forEach { s ->
                val row = ui.column()
                row.addView(ui.text("\"${s.from}\"  →  \"${s.to}\"", 15f, pal.ink, true))
                val btns = ui.row()
                btns.addView(ui.button("Approve", true) { Learning.approve(s); show(4) })
                btns.addView(ui.button("Reject") { Learning.reject(s); show(4) })
                row.addView(btns)
                sc.addView(row)
            }
        }
        col.addView(sc)

        col.addView(ui.section("Privacy"))
        col.addView(ui.card().apply {
            addView(ui.caption("Your dictations, dictionary, snippets and style settings are saved online, and they are tied to this phone until you sign in above. Your Groq key stays on this phone, and audio goes only to Groq for transcription."))
        })

        return scroll(col)
    }

    private fun permRow(icon: Int, label: String, ok: Boolean, action: () -> Unit): View = ui.row().apply {
        setPadding(0, ui.dp(8), 0, ui.dp(8))
        addView(ui.icon(icon, if (ok) pal.accent else pal.mute, 20))
        addView(ui.text(label, 15f, pal.ink).apply {
            layoutParams = LinearLayout.LayoutParams(0, wrapContent, 1f)
        })
        addView(ui.text(if (ok) "On" else "Off", 13f, if (ok) pal.accent else pal.mute, true))
        if (!ok) addView(ui.button("Open") { action() })
    }
}
