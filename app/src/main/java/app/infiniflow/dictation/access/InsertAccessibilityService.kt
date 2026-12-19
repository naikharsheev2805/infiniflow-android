package app.infiniflow.dictation.access

import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.bubble.FlowDotService
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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

    private val main = Handler(Looper.getMainLooper())
    private var watch: Watch? = null
    private val learnLater = Runnable { learnNow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Settings.init(applicationContext)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                // A text field with the cursor (never a password) shows FlowDot. Leaving it starts the hide timer.
                val src = event.source
                val editable = src != null && src.isEditable && !src.isPassword
                if (Settings.autoDot) FlowDotService.fieldFocus(this, editable)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // A window change can arrive after the field's focus event. Check the field that
                // really has focus now, so a field with the cursor keeps FlowDot on screen.
                if (Settings.autoDot) {
                    val focus = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    val editable = focus != null && focus.isEditable && !focus.isPassword
                    FlowDotService.fieldFocus(this, editable)
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> watchEdit(event)
        }
    }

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
        w.latest = text.substring(w.prefix.length)
        main.removeCallbacks(learnLater)
        main.postDelayed(learnLater, QUIET_MS)
    }

    /** Learns the word and punctuation changes the user made to the dictation. Runs once per dictation. */
    private fun learnNow() {
        val w = watch ?: return
        val edited = w.latest?.trim() ?: return
        watch = null
        if (edited.isEmpty() || edited == w.inserted) return
        val pairs = Cleanup.wordSubstitutions(w.inserted, edited)
        if (pairs.isEmpty()) return
        FlowDotService.offerCorrections(pairs)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        main.removeCallbacks(learnLater)
        return super.onUnbind(intent)
    }

    companion object {
        private const val WATCH_MS = 120_000L
        private const val QUIET_MS = 4_000L

        @Volatile private var instance: InsertAccessibilityService? = null

        fun isRunning() = instance != null

        /** Types [text] into the focused input box. Falls back to focus and paste when an app refuses a direct write. */
        fun insert(text: String): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            if (!node.isEditable || node.isPassword) return false
            val existing = node.text?.toString().orEmpty()
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, existing + text)
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                svc.watch = Watch(
                    pkg = node.packageName?.toString().orEmpty(),
                    prefix = existing,
                    inserted = text.trim(),
                    startedAt = System.currentTimeMillis()
                )
                return true
            }
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val cm = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow", text))
            return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }
}
