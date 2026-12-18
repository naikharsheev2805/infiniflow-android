package app.infiniflow.dictation

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Lets InfiniFlow paste dictated text into the focused field of any app, tells the island which app
 * has a field focused, and reports where the keyboard and the field are on screen.
 * It never reads or stores what is on screen.
 */
class InfiniFlowAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: InfiniFlowAccessibilityService? = null

        /** Called with the package name of the app whose text field just gained focus. */
        @Volatile var onFieldFocused: ((String?, Boolean) -> Unit)? = null

        /** Last error from the accessibility service, kept so it can be reported instead of crashing. */
        @Volatile var lastError: String? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            if (event == null || event.eventType != AccessibilityEvent.TYPE_VIEW_FOCUSED) return
            val src = event.source ?: return
            val editable = src.isEditable
            src.recycle()
            onFieldFocused?.invoke(event.packageName?.toString(), editable)
        } catch (e: Throwable) {
            // A crash here makes Android mark the service as malfunctioning, so record it instead.
            lastError = e.toString()
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    /** Pastes [text] at the cursor of the focused editable field. Returns false if nothing accepted it. */
    fun insertText(text: String): Boolean {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!node.isEditable) return false
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("infiniflow", text))
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    /** Screen bounds of the focused text field, or null if none. */
    fun focusedInputBounds(): Rect? {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        val r = Rect()
        node.getBoundsInScreen(r)
        node.recycle()
        return r
    }

    /** Screen bounds of the on-screen keyboard, or null if it's hidden. */
    fun imeBounds(): Rect? {
        for (w in windows) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                val r = Rect()
                w.getBoundsInScreen(r)
                return r
            }
        }
        return null
    }

    /**
     * Captures the screen for Ambient theming (Android 11+). Calls back on the main thread.
     * The bitmap is used in memory only and is never saved.
     */
    @android.annotation.TargetApi(android.os.Build.VERSION_CODES.R)
    fun captureScreen(onBitmap: (android.graphics.Bitmap?) -> Unit) {
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hb = result.hardwareBuffer
                val bmp = android.graphics.Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                    ?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                hb.close()
                onBitmap(bmp)
            }
            override fun onFailure(errorCode: Int) = onBitmap(null)
        })
    }
}
