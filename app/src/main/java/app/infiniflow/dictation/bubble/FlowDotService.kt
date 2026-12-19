package app.infiniflow.dictation.bubble

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.access.InsertAccessibilityService
import app.infiniflow.dictation.audio.Recorder
import app.infiniflow.dictation.ui.compose.ComposeHost
import app.infiniflow.dictation.ui.compose.FlowDotContent
import app.infiniflow.dictation.ui.compose.FlowState
import java.util.concurrent.Executors

/**
 * FlowDot: the floating control that works over any app. Its look is Jetpack Compose, hosted in an overlay window.
 *
 * States:
 *  DOT     a glowing orb that breathes, always present while a text field may be used
 *  ICON    the InfiniFlow mark, shown for 4 s when a text field gets focus
 *  LISTEN  a frosted pill with a live dot, level bars, a timer; tap anywhere to stop
 *  RESULT  the dictated text with Copy and Done, shown for 5 s
 *
 * Tap to start, tap again to stop. Drag to move. The window is hidden outside text fields only when
 * the accessibility service is on, because that is what reports focus. Otherwise it stays visible.
 */
class FlowDotService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val recorder = Recorder()
    private val host = ComposeHost()

    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: ComposeView

    // Compose reads these; changing them redraws the overlay.
    private var uiState by mutableStateOf(FlowState.DOT)
    private var labelText by mutableStateOf("Listening")
    private var timerText by mutableStateOf("0:00")
    private var level by mutableStateOf(0f)
    private var frame by mutableIntStateOf(0)
    private var resultText by mutableStateOf("")

    private var startedAt = 0L
    private var busy = false
    private var dragRemainderX = 0f
    private var dragRemainderY = 0f

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private val hideIcon = Runnable { if (uiState == FlowState.ICON) applyState(FlowState.DOT) }
    private val hideResult = Runnable { if (uiState == FlowState.RESULT) applyState(FlowState.DOT) }

    private val levelTick = object : Runnable {
        override fun run() {
            if (uiState != FlowState.LISTEN) return
            level = recorder.level
            frame++
            timerText = formatTime(System.currentTimeMillis() - startedAt)
            main.postDelayed(this, 90)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        instance = this
        createChannel()
        startForegroundWith("Tap the orb to dictate in any app")
        buildViews()
        wm.addView(root, params)
        applyState(FlowState.DOT)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        if (uiState == FlowState.LISTEN) recorder.stop()
        runCatching { wm.removeView(root) }
        host.destroy()
        worker.shutdown()
        super.onDestroy()
    }

    // ---------- Window and Compose ----------

    private fun buildViews() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        host.create()
        root = ComposeView(this).apply {
            host.attach(this)
            setContent {
                FlowDotContent(
                    state = uiState,
                    label = labelText,
                    timer = timerText,
                    level = level,
                    frame = frame,
                    result = resultText,
                    onTap = ::onTapped,
                    onDrag = ::onDragBy,
                    onDragEnd = ::onDragEnded,
                    onCopy = { copyToClipboard(resultText) },
                    onDone = { applyState(FlowState.DOT) }
                )
            }
        }
        params = WindowManager.LayoutParams(
            dp(44), dp(44),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(240)
        }
    }

    private fun applyState(s: FlowState) {
        uiState = s
        when (s) {
            FlowState.DOT -> setSize(44, 44)
            FlowState.ICON -> setSize(50, 50)
            FlowState.LISTEN, FlowState.RESULT -> setSize(300, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun setSize(wDp: Int, hDp: Int) {
        params.width = dp(wDp)
        params.height = if (hDp == ViewGroup.LayoutParams.WRAP_CONTENT) hDp else dp(hDp)
        runCatching { wm.updateViewLayout(root, params) }
    }

    // ---------- Touch: tap to dictate, drag to move ----------

    private fun onTapped() {
        when (uiState) {
            FlowState.DOT, FlowState.ICON, FlowState.RESULT -> startListening()
            FlowState.LISTEN -> stopAndDeliver()
        }
    }

    private fun onDragBy(dx: Float, dy: Float) {
        dragRemainderX += dx
        dragRemainderY += dy
        val ix = dragRemainderX.toInt()
        val iy = dragRemainderY.toInt()
        dragRemainderX -= ix
        dragRemainderY -= iy
        if (ix == 0 && iy == 0) return
        val m = resources.displayMetrics
        // Anchored to the right edge: moving left increases the right inset.
        params.x = (params.x - ix).coerceIn(0, (m.widthPixels - params.width).coerceAtLeast(0))
        params.y = (params.y + iy).coerceIn(0, (m.heightPixels - params.height - dp(40)).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(root, params) }
    }

    private fun onDragEnded() {
        dragRemainderX = 0f
        dragRemainderY = 0f
    }

    // ---------- Dictation ----------

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Allow the microphone in InfiniFlow first")
            return
        }
        main.removeCallbacks(hideIcon)
        main.removeCallbacks(hideResult)
        if (!recorder.start()) {
            toast("The microphone is unavailable right now")
            return
        }
        startedAt = System.currentTimeMillis()
        busy = false
        labelText = "Listening"
        timerText = "0:00"
        applyState(FlowState.LISTEN)
        main.post(levelTick)
    }

    private fun stopAndDeliver() {
        if (busy) return // a second tap while processing must not stop the recorder twice
        busy = true
        main.removeCallbacks(levelTick)
        val samples = recorder.stop()
        if (!Recorder.heardSomething(samples)) {
            finishWith("Heard nothing")
            return
        }
        labelText = "Working"
        val app = applicationContext
        worker.execute {
            try {
                val result = Dictation.process(app, samples, Dictation.styleFor(null))
                main.post { deliver(result.cleaned) }
            } catch (e: Exception) {
                main.post { finishWith(e.message ?: "Something went wrong") }
            }
        }
    }

    private fun deliver(text: String) {
        if (text.isBlank()) {
            finishWith("Nothing to insert")
            return
        }
        if (InsertAccessibilityService.insert(text + " ")) {
            showResult(text)
        } else {
            copyToClipboard(text)
            showResult(text)
            toast("Copied. Paste it into the box.")
        }
    }

    private fun showResult(text: String) {
        busy = false
        resultText = text
        applyState(FlowState.RESULT)
        main.removeCallbacks(hideResult)
        main.postDelayed(hideResult, 5000L)
    }

    private fun finishWith(msg: String) {
        busy = false
        resultText = msg
        applyState(FlowState.RESULT)
        main.removeCallbacks(hideResult)
        main.postDelayed(hideResult, 2000L)
    }

    private fun copyToClipboard(s: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow", s))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun onFieldFocus(editable: Boolean) {
        if (uiState == FlowState.LISTEN) return // never hide or interrupt a dictation
        if (!editable) {
            main.removeCallbacks(hideIcon)
            root.visibility = View.GONE
            return
        }
        root.visibility = View.VISIBLE
        if (uiState == FlowState.DOT || uiState == FlowState.ICON) {
            applyState(FlowState.ICON)
            main.removeCallbacks(hideIcon)
            main.postDelayed(hideIcon, ICON_MS)
        }
    }

    // ---------- Foreground notification ----------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL_ID, "FlowDot", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val closeIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FlowDotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("FlowDot is ready")
            .setContentText(text)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Close FlowDot", closeIntent
                ).build()
            )
            .build()
    }

    private fun startForegroundWith(text: String) {
        val n = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    companion object {
        const val ACTION_STOP = "app.infiniflow.dictation.STOP_FLOWDOT"
        private const val CHANNEL_ID = "infiniflow_flowdot"
        private const val NOTIFICATION_ID = 7
        private const val ICON_MS = 4000L

        @Volatile private var instance: FlowDotService? = null

        /** Called by the accessibility service when focus moves into or out of a text field. */
        fun focusChanged(editable: Boolean) {
            val svc = instance ?: return
            svc.main.post { svc.onFieldFocus(editable) }
        }

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, FlowDotService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FlowDotService::class.java))
        }
    }
}
