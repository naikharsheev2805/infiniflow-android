package app.infiniflow.dictation.bubble

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * The accessibility service runs in the same process as FlowDot. An exception that escapes a callback here kills
 * the process, and Android then reports the accessibility service as malfunctioning. So every callback that
 * FlowDot and the accessibility service post is wrapped: a failure is logged with its stack and goes no further.
 */
internal fun reportFailure(where: String, e: Throwable) {
    Log.e("FlowDot", "$where failed", e)
    runCatching { FlowLog.log("$where failed: ${e.javaClass.simpleName}: ${e.message} at ${e.stackTrace.firstOrNull()}") }
}

/** A main-thread handler whose posted callbacks cannot throw out of the message loop. */
internal class SafeHandler(looper: Looper) : Handler(looper) {
    override fun dispatchMessage(msg: Message) {
        try {
            super.dispatchMessage(msg)
        } catch (e: Throwable) {
            reportFailure("main-thread callback", e)
        }
    }
}

/** A single background thread whose tasks cannot throw out of the thread. */
internal fun safeExecutor(): ThreadPoolExecutor =
    object : ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue()) {
        override fun execute(command: Runnable) {
            super.execute(Runnable {
                try {
                    command.run()
                } catch (e: Throwable) {
                    reportFailure("background task", e)
                }
            })
        }
    }
