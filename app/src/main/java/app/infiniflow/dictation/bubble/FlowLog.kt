package app.infiniflow.dictation.bubble

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A short diary of what FlowDot decides: when a text field is seen, when the window is repaired, when it
 * starts, stops or fails. It is kept on the phone and can be saved from Settings, so a problem can be read
 * after it happened. It holds no text the user typed, only states and class names.
 */
object FlowLog {
    private const val FILE = "flowdot.log"
    private const val MAX_BYTES = 300_000L
    @Volatile private var file: File? = null
    private val stamp = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    }

    fun init(ctx: Context) {
        if (file == null) file = File(ctx.applicationContext.filesDir, FILE)
    }

    @Synchronized
    fun log(message: String) {
        val f = file ?: return
        runCatching {
            f.appendText("${stamp.get()!!.format(Date())}  $message\n")
            if (f.length() > MAX_BYTES) {
                // Keep the newest half, starting at a line break so no line is cut in two.
                val text = f.readText()
                val keep = text.substring(text.length - (MAX_BYTES / 2).toInt())
                f.writeText(keep.substringAfter('\n', keep))
            }
        }
    }

    /** The whole log, for saving. Empty if nothing has been logged yet. */
    @Synchronized
    fun read(): String = runCatching { file?.takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")
}
