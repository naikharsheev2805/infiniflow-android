package app.infiniflow.dictation.access

import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.bubble.FlowLog
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.util.Log
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.text.Cleanup

/**
 * Lets the bubble write into the field that has focus in another app, and learns from edits to
 * what it wrote. It reads the focused input box only. After a dictation it watches that same field
 * for two minutes, and learns the word changes once the edits pause. It never reads password fields,
 * and it does not record keystrokes or read other content.
 */
class InsertAccessibilityService : AccessibilityService() {

    /** The last dictation written into a field, waiting for edits. */
    private class Watch(val pkg: String, val prefix: String, val inserted: String, val startedAt: Long) {
        @Volatile var latest: String? = null
    }

    internal val main = app.infiniflow.dictation.bubble.SafeHandler(Looper.getMainLooper())
    private var watch: Watch? = null
    private val learnLater = Runnable { guard("learn") { learnNow() } }

    /**
     * Runs one piece of this service's work. An exception is logged with its stack, and never escapes:
     * an exception that escapes an accessibility callback makes Android report the service as malfunctioning.
     */
    private inline fun guard(where: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Log.e(TAG, "$where failed", e)
            runCatching { FlowLog.log("$where failed: ${e.javaClass.simpleName}: ${e.message} at ${e.stackTrace.firstOrNull()}") }
        }
    }

    override fun onServiceConnected() {
        guard("connect") {
            super.onServiceConnected()
            Settings.init(applicationContext)
            instance = this
            FlowLog.log("accessibility connected")
            // A field may already have focus when the service connects, and no event comes for it, so check now.
            scheduleVisibility()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        guard("event") { handleEvent(event) }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        // The app that has focus decides the writing style for a dictation made from the dot.
        event?.packageName?.toString()?.let { if (it.isNotEmpty() && it != packageName) focusedPackage = it }
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                // The node that just took focus is read at once. The window tree is read later, and can be stale.
                event.source?.let { src ->
                    lastFocusEditable = !src.isPassword && looksEditable(src)
                    lastFocusPassword = src.isPassword
                    lastFocusAt = System.currentTimeMillis()
                    // Kept for the dictation: tapping FlowDot can take input focus off the field.
                    lastEditNode = if (lastFocusEditable) src else null
                    FlowLog.log("focus editable=$lastFocusEditable password=${src.isPassword} class=${src.className}")
                }
                scheduleVisibility()
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // A new window means the old focus no longer applies, until its own focus event arrives.
                lastFocusEditable = false
                lastFocusPassword = false
                lastEditNode = null
                scheduleVisibility()
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            // Apps that do not announce a focus change still change their content, which triggers a check.
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> scheduleVisibility()
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                watchEdit(event)
            }
        }
    }

    /**
     * FlowDot shows when a text field has the cursor and the keyboard is open. Focus, window and keyboard
     * events arrive in any order, so each one only schedules a check. The check runs once, on the latest state.
     */
    private fun scheduleVisibility() {
        if (!Settings.autoDot) return
        main.removeCallbacks(visibilityCheck)
        main.postDelayed(visibilityCheck, SETTLE_MS)
    }

    private val visibilityCheck = Runnable { guard("visibility check") { checkVisibility() } }

    /** Whether the latest focus event was for an editable field. Used when the window tree has no focus. */
    @Volatile private var lastFocusEditable = false
    /** Whether the latest focus event was a password field. Used when the window tree has no focus to read. */
    @Volatile private var lastFocusPassword = false
    @Volatile private var lastFocusAt = 0L
    /** The field that last took focus, while it is still an editable field. Used when the window tree has no focus. */
    @Volatile private var lastEditNode: AccessibilityNodeInfo? = null
    private val FOCUS_MEMORY_MS = 15_000L

    private fun checkVisibility() {
        val root = rootInActiveWindow
        // Input focus only. Accessibility focus is what a screen reader is reading, which may not be a text field.
        val focus = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        // A password field never shows FlowDot. Only the field's kind is read, never its text. When the tree gives
        // no focused node, the last focus event decides, so an unreadable password field stays hidden.
        val password = if (focus != null) focus.isPassword else lastFocusPassword
        // The window tree can be stale, so a recent focus event for a text field also counts.
        val treeEditable = focus != null && !password && looksEditable(focus)
        val eventEditable = lastFocusEditable && System.currentTimeMillis() - lastFocusAt < FOCUS_MEMORY_MS
        val editable = !password && (treeEditable || eventEditable)
        val keyboardOpen = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        // A focused text field shows FlowDot. An open keyboard also shows it, even where an app does not
        // report its field as editable (web views, custom inputs). Nothing is latched, so the result
        // depends only on the state at this moment.
        val show = !password && (editable || keyboardOpen)
        val source = if (treeEditable) "tree" else if (eventEditable) "event" else "none"
        val note = "field=${if (editable) "text" else if (password) "password" else "none"} (from $source), keyboard=${if (keyboardOpen) "open" else "closed"}, dot=${if (show) "show" else "hide"}"
        Settings.visCheck = note
        FlowLog.log("check $note")
        if (show != lastShown) {
            Log.d(TAG, note)
            lastShown = show
        }
        FlowDotService.fieldFocus(this, show)
    }

    /** A field counts as a text box if it says so, looks like one by its class, or accepts text being set. */
    internal fun looksEditable(node: AccessibilityNodeInfo): Boolean {
        if (node.isEditable) return true
        val cls = node.className?.toString().orEmpty()
        if (TEXT_CLASSES.any { cls.contains(it, ignoreCase = true) }) return true
        return node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
    }

    @Volatile private var lastShown = false

    /** Notes the field's text after an edit, and waits for the edits to pause before learning. */
    private fun watchEdit(event: AccessibilityEvent) {
        val w = watch ?: return
        if (System.currentTimeMillis() - w.startedAt > WATCH_MS) {
            watch = null
            return
        }
        if (event.packageName?.toString() != w.pkg) return
        val node = event.source ?: return
        if (node.isPassword) return
        val text = node.text?.toString() ?: return
        if (!text.startsWith(w.prefix)) return
        // A cleared field shows its placeholder ("Message", "Ask Claude") as text. That is not an edit, so learn nothing.
        val hint = node.hintText?.toString()
        val showingHint = node.isShowingHintText || (hint != null && text == hint) || isPlaceholder(text)
        w.latest = if (showingHint) "" else text.substring(w.prefix.length)
        main.removeCallbacks(learnLater)
        main.postDelayed(learnLater, QUIET_MS)
    }

    /** Learns the word and punctuation changes the user made to the dictation. Runs once per dictation. */
    private fun learnNow() {
        val w = watch ?: return
        val edited = w.latest?.trim() ?: return
        watch = null
        if (edited.isEmpty() || edited == w.inserted || isPlaceholder(edited)) return
        val pairs = Cleanup.wordSubstitutions(w.inserted, edited)
        if (pairs.isEmpty()) return
        FlowDotService.offerCorrections(pairs)
    }

    override fun onInterrupt() {
        guard("interrupt") { FlowLog.log("accessibility interrupted") }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        guard("unbind") {
            FlowLog.log("accessibility unbound")
            instance = null
            main.removeCallbacks(learnLater)
            main.removeCallbacks(visibilityCheck)
        }
        return super.onUnbind(intent)
    }

    companion object {
        /** The last app, other than InfiniFlow, that had a window in focus. */
        @Volatile var focusedPackage: String = ""
        private const val WATCH_MS = 120_000L
        private const val QUIET_MS = 4_000L
        private const val SETTLE_MS = 250L
        private const val TAG = "InfiniFlowVis"
        private val TEXT_CLASSES = listOf("EditText", "TextField", "TextInput", "SearchView", "AutoComplete")

        @Volatile private var instance: InsertAccessibilityService? = null

        fun isRunning() = instance != null

        /** Re-runs the visibility check, for example when the user turns "Show in text fields" on. */
        fun recheck() {
            instance?.let { svc -> svc.main.post { svc.scheduleVisibility() } }
        }

        /** True while Android has connected this service, which is what lets FlowDot see text fields. */
        fun connected() = instance != null

        /** Placeholders that apps draw as ordinary text. Compared without case or trailing dots. */
        private val PLACEHOLDERS = setOf(
            "message", "type a message", "write a message", "send a message", "add a comment", "search",
            "search or type url", "search or type web address", "enter name or url", "reply to claude",
            "how can i help you today", "ask anything", "ask gemini", "ask claude", "ask chatgpt", "ask me anything",
            "type here", "enter a message", "write something", "start typing", "compose a message", "say something",
            "write a reply", "write a comment", "leave a comment", "what's on your mind", "what is on your mind"
        )

        /** True when [t] is a placeholder an app shows in an empty field, not text the user wrote. */
        fun isPlaceholder(t: String): Boolean = PLACEHOLDERS.contains(t.trim().trimEnd('.', '…').lowercase())

        /** The text the user really typed in [node]: empty when the field only shows its placeholder. */
        private fun typedText(node: AccessibilityNodeInfo): String {
            val t = node.text?.toString().orEmpty()
            if (t.isEmpty() || node.isShowingHintText) return ""
            if (t == node.hintText?.toString()) return ""
            if (t.trim().trimEnd('.', '\u2026').lowercase() in PLACEHOLDERS) return ""
            return t
        }

        /** Types [text] into the focused input box. Falls back to focus and paste when an app refuses a direct write. */
        fun insert(text: String): Boolean {
            val svc = instance
            if (svc == null) {
                FlowLog.log("insert: accessibility service not connected")
                return false
            }
            val root = svc.rootInActiveWindow
            if (root == null) {
                FlowLog.log("insert: no active window")
                return false
            }
            val node = findFocusedField(root)
                ?: svc.lastEditNode?.also { FlowLog.log("insert: using the field that had focus") }
            if (node == null) {
                FlowLog.log("insert: no focused field in the active window")
                return false
            }
            // Same test as the dot uses to decide a field is editable, so a field that shows the dot can take the text.
            if (node.isPassword || !svc.looksEditable(node)) {
                FlowLog.log("insert: focused node is not an editable field (class=${node.className})")
                return false
            }
            // Apps show placeholder text such as "Enter name or URL" in an empty field. That is not written text,
            // so it must not be kept or typed again in front of the dictation.
            val full = typedText(node)
            // The dictation goes where the cursor is, or replaces the selected text. Text after the cursor is kept.
            val selStart = node.textSelectionStart
            val selEnd = node.textSelectionEnd
            val start = if (selStart in 0..full.length) selStart else full.length
            val end = if (selEnd in start..full.length) selEnd else start
            val before = full.substring(0, start)
            val after = full.substring(end)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, before + text + after)
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                FlowLog.log("insert: set text ok at $start")
                // Put the cursor after what was just written, so the next dictation continues from there.
                val cursor = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, before.length + text.length)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, before.length + text.length)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, cursor)
                // Learning only makes sense when nothing else was after the cursor.
                if (after.isEmpty()) {
                    svc.watch = Watch(
                        pkg = node.packageName?.toString().orEmpty(),
                        prefix = before,
                        inserted = text.trim(),
                        startedAt = System.currentTimeMillis()
                    )
                }
                return true
            }
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            // Paste through the clipboard, then put back what the user had copied, so the dictation does not stay there.
            val cm = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val previous = runCatching { cm.primaryClip }.getOrNull()
            cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow", text))
            val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            FlowLog.log("insert: paste ${if (pasted) "ok" else "refused"}")
            if (pasted && previous != null) {
                svc.main.postDelayed({ runCatching { cm.setPrimaryClip(previous) } }, 1500L)
            }
            return pasted
        }

        /**
         * The field that has input focus. Usually the window reports it directly. When it does not, the window is
         * searched for a focused editable node, so a field that is focused but not reported is still found.
         */
        private fun findFocusedField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var seen = 0
            while (queue.isNotEmpty() && seen < 800) {
                val n = queue.removeFirst()
                seen++
                if (n.isFocused && (n.isEditable || n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT })) return n
                for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
            }
            return null
        }
    }
}
