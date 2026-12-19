package app.infiniflow.dictation.bubble

import app.infiniflow.dictation.Appearance
import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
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
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.R
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.access.InsertAccessibilityService
import app.infiniflow.dictation.audio.Recorder
import java.util.concurrent.Executors
import kotlin.math.hypot

/**
 * FlowDot: the floating control that works over any app.
 *
 * States, as in the original InfiniFlow overlay:
 *  DOT     a solid dot with a pulsing halo, always present while a text field may be used
 *  ICON    a dark tile with the InfiniFlow mark, shown for 4 s when a text field gets focus
 *  LISTEN  a pill with a pulsing live dot, nine level-driven bars, a timer and a stop button
 *  RESULT  the dictated text with Copy and Done, shown for 5 s
 *
 * Tap to start, tap again to stop. Drag to move. The window is hidden outside text fields only when
 * the accessibility service is on, because that is what reports focus. Otherwise it stays visible.
 */
class FlowDotService : Service() {

    private enum class St { DOT, ICON, LISTEN, RESULT }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val recorder = Recorder()

    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: FrameLayout
    private lateinit var dot: View
    private lateinit var iconTile: FrameLayout
    private lateinit var pill: LinearLayout
    private lateinit var label: TextView
    private lateinit var timer: TextView
    private lateinit var stop: ImageView
    private lateinit var resultBox: LinearLayout
    private lateinit var resultText: TextView
    private val cleanup by lazy { CleanupAnimator(resultText) }
    private val bars = mutableListOf<View>()
    private lateinit var liveDot: View
    private lateinit var halo: View
    private var pulse: ObjectAnimator? = null
    private var livePulse: ObjectAnimator? = null

    private var state = St.DOT
    private var startedAt = 0L

    private var downRawX = 0f
    private var downRawY = 0f
    private var downX = 0
    private var downY = 0
    private var moved = false

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private val hideIcon = Runnable { if (state == St.ICON) applyState(St.DOT) }
    private val hideResult = Runnable { if (state == St.RESULT) applyState(St.DOT) }

    private val levelTick = object : Runnable {
        override fun run() {
            if (state != St.LISTEN) return
            val lvl = recorder.level
            val phase = (System.currentTimeMillis() / 90).toInt()
            bars.forEachIndexed { i, b ->
                // Each bar wobbles on its own so the wave looks alive, scaled by real loudness.
                val wobble = 0.35f + 0.65f * (((i * 37 + phase) % 10) / 9f)
                val target = (0.18f + lvl * wobble * 1.2f).coerceIn(0.18f, 1f)
                b.animate().scaleY(target).setDuration(90).start()
            }
            timer.text = formatTime(System.currentTimeMillis() - startedAt)
            main.postDelayed(this, 90)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        instance = this
        createChannel()
        startForegroundWith("Tap the dot to dictate in any app")
        buildViews()
        applyLook()
        wm.addView(root, params)
        // The dot gives off a soft halo that swells and fades while idle.
        pulse = ObjectAnimator.ofPropertyValuesHolder(
            halo,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.7f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.7f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.6f, 0f)
        ).apply {
            duration = 1400
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.RESTART
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        applyState(St.DOT)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::dot.isInitialized) applyLook()
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        pulse?.cancel()
        livePulse?.cancel()
        if (state == St.LISTEN) recorder.stop()
        runCatching { wm.removeView(root) }
        worker.shutdown()
        super.onDestroy()
    }

    // ---------- Views ----------

    private fun buildViews() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        halo = View(this)
        dot = View(this)
        val mark = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconTile = FrameLayout(this).apply {
            background = rounded(TILE, 14)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            addView(mark, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        label = TextView(this).apply {
            text = "Listening"
            textSize = 13f
            setTextColor(INK)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        timer = TextView(this).apply {
            text = "0:00"
            textSize = 12f
            setTextColor(MUTE)
        }
        val barsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            for (i in 0 until 9) {
                val b = View(this@FlowDotService).apply { background = rounded(BAR, 2) }
                addView(b, LinearLayout.LayoutParams(dp(3), dp(16)).apply { setMargins(dp(1), 0, dp(1), 0) })
                bars.add(b)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(10), 0, dp(10), 0)
            }
        }
        stop = ImageView(this).apply {
            setImageResource(R.drawable.ic_stop_circle)
            setColorFilter(ACCENT)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(8), 0, 0, 0) }
            setOnClickListener { if (state == St.LISTEN) stopAndDeliver() }
        }
        liveDot = View(this).apply { background = rounded(BAR, 4) }
        livePulse = ObjectAnimator.ofFloat(liveDot, View.ALPHA, 1f, 0.2f).apply {
            duration = 700
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
        }
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glass(24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(liveDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { setMargins(0, 0, dp(8), 0) })
            addView(label)
            addView(barsRow)
            addView(timer)
            addView(stop)
        }

        resultText = TextView(this).apply {
            textSize = 14f
            setTextColor(INK)
        }
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            addView(chip("Copy") { copyToClipboard(resultText.text.toString()) })
            addView(chip("Done") { applyState(St.DOT) })
        }
        resultBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(20)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(resultText)
            addView(chips)
        }

        root = FrameLayout(this).apply {
            addView(halo, FrameLayout.LayoutParams(dotPx(), dotPx(), Gravity.CENTER))
            addView(dot, FrameLayout.LayoutParams(dotPx(), dotPx(), Gravity.CENTER))
            addView(iconTile, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER))
            addView(pill, FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(resultBox, FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnTouchListener { _, e -> onTouch(e) }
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

    private fun chip(text: String, onTap: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.WHITE)
        background = rounded(ACCENT, 999)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, 0, dp(8), 0)
        }
        setOnClickListener { onTap() }
    }

    private fun applyState(s: St) {
        state = s
        dot.visibility = if (s == St.DOT) View.VISIBLE else View.GONE
        halo.visibility = if (s == St.DOT) View.VISIBLE else View.GONE
        iconTile.visibility = if (s == St.ICON) View.VISIBLE else View.GONE
        pill.visibility = if (s == St.LISTEN) View.VISIBLE else View.GONE
        if (s == St.LISTEN) {
            livePulse?.start()
        } else {
            livePulse?.cancel()
            liveDot.alpha = 1f
        }
        resultBox.visibility = if (s == St.RESULT) View.VISIBLE else View.GONE
        when (s) {
            St.DOT -> setSize(44, 44)
            St.ICON -> setSize(50, 50)
            St.LISTEN, St.RESULT -> setSize(300, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun setSize(wDp: Int, hDp: Int) {
        params.width = dp(wDp)
        params.height = if (hDp == ViewGroup.LayoutParams.WRAP_CONTENT) hDp else dp(hDp)
        runCatching { wm.updateViewLayout(root, params) }
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun islandColor(): Int = blend(BG, ACCENT, 0.10f)

    /** Applies the dot's size, opacity and colour from Settings and the current theme. */
    private fun applyLook() {
        val colour = dotColour()
        val alpha = 255 * Settings.dotOpacity.coerceIn(20, 100) / 100
        dot.background = oval(colour, alpha)
        halo.background = oval(colour, alpha / 2)
        dot.layoutParams = FrameLayout.LayoutParams(dotPx(), dotPx(), Gravity.CENTER)
        halo.layoutParams = FrameLayout.LayoutParams(dotPx(), dotPx(), Gravity.CENTER)
    }

    private fun dotPx(): Int = dp(Settings.dotSize.coerceIn(10, 44))

    /** The system accent (light or dark variant) when Match app theme is on, else the fixed purple. */
    private fun dotColour(): Int {
        if (!Settings.dotAmbient) return ACCENT
        if (Settings.accent == "wallpaper" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val res = if (Appearance.isDark(this)) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
            return ContextCompat.getColor(this, res)
        }
        return Appearance.primary(Appearance.isDark(this), Settings.accent)
    }

    private fun isDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** A plain filled circle. */
    private fun oval(colour: Int, alpha: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor((alpha shl 24) or (colour and 0x00FFFFFF))
    }

    /** A plain filled panel with rounded corners. No gradient, no border. */
    private fun glass(radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(PILL)
        setStroke(dp(1), (0x59 shl 24) or (ACCENT and 0x00FFFFFF))
    }

    // ---------- Touch: tap to dictate, drag to move ----------

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX; downRawY = e.rawY
                downX = params.x; downY = params.y
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!moved && hypot(dx.toDouble(), dy.toDouble()) > dp(8)) moved = true
                if (moved) {
                    val m = resources.displayMetrics
                    // Anchored to the right edge: moving left increases the right inset.
                    params.x = (downX - dx.toInt()).coerceIn(0, (m.widthPixels - params.width).coerceAtLeast(0))
                    params.y = (downY + dy.toInt()).coerceIn(0, (m.heightPixels - params.height - dp(40)).coerceAtLeast(0))
                    runCatching { wm.updateViewLayout(root, params) }
                }
            }
            MotionEvent.ACTION_UP -> if (!moved) onTap()
            MotionEvent.ACTION_CANCEL -> moved = false
        }
        return true
    }

    private fun onTap() {
        when (state) {
            St.DOT, St.ICON, St.RESULT -> startListening()
            St.LISTEN -> stopAndDeliver()
        }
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
        label.text = "Listening"
        timer.text = "0:00"
        applyState(St.LISTEN)
        main.post(levelTick)
    }

    private fun stopAndDeliver() {
        main.removeCallbacks(levelTick)
        val samples = recorder.stop()
        if (!Recorder.heardSomething(samples)) {
            finishWith("Heard nothing")
            return
        }
        label.text = "Working"
        val app = applicationContext
        worker.execute {
            try {
                val result = Dictation.process(app, samples, Dictation.styleFor(null))
                main.post { deliver(result.raw, result.cleaned) }
            } catch (e: Exception) {
                main.post { finishWith(e.message ?: "Something went wrong") }
            }
        }
    }

    private fun deliver(raw: String, cleaned: String) {
        if (cleaned.isBlank()) {
            finishWith("Nothing to insert")
            return
        }
        if (InsertAccessibilityService.insert(cleaned + " ")) {
            showResult(raw, cleaned)
        } else {
            copyToClipboard(cleaned)
            showResult(raw, cleaned)
            toast("Copied. Paste it into the box.")
        }
    }

    /** Shows the raw words, then morphs them into the cleaned text. The dot stays open until that has finished. */
    private fun showResult(raw: String, cleaned: String) {
        applyState(St.RESULT)
        val took = cleanup.play(raw, cleaned, dotColour(), INK, MUTE)
        main.removeCallbacks(hideResult)
        main.postDelayed(hideResult, 4000L + took)
    }

    private fun finishWith(msg: String) {
        cleanup.cancel()
        resultText.text = msg
        applyState(St.RESULT)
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

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
        (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
        (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
    )

    private fun onFieldFocus(editable: Boolean) {
        if (state == St.LISTEN) return // never hide or interrupt a dictation
        if (!editable) {
            main.removeCallbacks(hideIcon)
            root.visibility = View.GONE
            return
        }
        root.visibility = View.VISIBLE
        if (state == St.DOT || state == St.ICON) {
            applyState(St.ICON)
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

        // The Solar palette from the original InfiniFlow overlay.
        private const val BG = 0xFF1C1B1F.toInt()
        private const val PILL = 0xFF2B2930.toInt()
        private const val INK = 0xFFE6E1E5.toInt()
        private const val MUTE = 0xFFCAC4D0.toInt()
        private const val ACCENT = 0xFF6750A4.toInt()
        private const val BAR = 0xFFD0BCFF.toInt()
        private const val TILE = 0xFF171517.toInt()

        @Volatile private var instance: FlowDotService? = null

        /** Called by the accessibility service when focus moves into or out of a text field. */
        fun focusChanged(editable: Boolean) {
            val svc = instance ?: return
            svc.main.post { svc.onFieldFocus(editable) }
        }

        /** Re-reads size, opacity and colour after a settings change. Does nothing if the dot is off. */
        fun refresh() {
            val svc = instance ?: return
            svc.main.post { svc.applyLook() }
        }

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, FlowDotService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, FlowDotService::class.java))
        }
    }
}
