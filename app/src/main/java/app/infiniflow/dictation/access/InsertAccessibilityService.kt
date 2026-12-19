package app.infiniflow.dictation.access

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Lets the bubble write into the field that has focus in another app.
 * It reads only the focused input box, and only writes when the user has dictated.
 * It does not record keystrokes or read other content.
 */
class InsertAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Only focus changes matter: they tell FlowDot whether a text field has the cursor.
        if (event?.eventType != AccessibilityEvent.TYPE_VIEW_FOCUSED) return
        val editable = event.source?.isEditable == true
        app.infiniflow.dictation.bubble.FlowDotService.focusChanged(editable)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    companion object {
        @Volatile private var instance: InsertAccessibilityService? = null

        fun isRunning() = instance != null

        /** Appends [text] to the focused input box. Returns false if no suitable box is focused. */
        fun insert(text: String): Boolean {
            val svc = instance ?: return false
            val root = svc.rootInActiveWindow ?: return false
            val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            if (!node.isEditable) return false
            val existing = node.text?.toString().orEmpty()
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, existing + text)
            }
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    }
}
