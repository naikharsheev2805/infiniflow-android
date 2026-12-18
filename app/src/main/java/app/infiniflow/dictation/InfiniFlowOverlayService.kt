package app.infiniflow.dictation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/**
 * The floating island, drawn over other apps.
 *
 * States: DOT (idle) -> ICON (a text field was focused, for 4 s) -> LISTEN (expanded, live text)
 * -> POLISH (fillers struck through, then cleaned) -> RESULT (text inserted, Copy available).
 * One tap starts or stops. Drag to move it. It sits above the keyboard, or above the focused field.
 */
class InfiniFlowOverlayService : Service() {

    companion object {
        private const val NOTE_ID = 1001
        private const val CHANNEL = "infiniflow_island"
        private const val CHUNK_MS = 3000L
        private const val ICON_MS = 4000L
        private const val RESULT_MS = 5000L
        private val FILLER = Regex("""\b(um+|uh+|erm|uhm)\b""", RegexOption.IGNORE_CASE)

        @Volatile var running = false

        /** Why the island last failed to start, shown in Settings so the problem can be reported. */
        @Volatile var lastError: String? = null

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, InfiniFlowOverlayService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, InfiniFlowOverlayService::class.java))
        }
    }

    private enum class St { DOT, ICON, LISTEN, POLISH, RESULT }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private var state = St.DOT
    private var pal: Palette = Themes.ALL[0]
    private lateinit var ui: Ui
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var panel: FrameLayout
    private lateinit var bubble: LinearLayout
    private lateinit var iconWrap: FrameLayout
    private lateinit var iconImg: ImageView
    private lateinit var iconLetter: TextView
    private lateinit var pillRow: LinearLayout
    private lateinit var labelTv: TextView
    private lateinit var timerTv: TextView
    private lateinit var barsRow: LinearLayout
    private lateinit var stopBtn: ImageView
    private lateinit var liveTv: TextView
    private lateinit var resultRow: LinearLayout
    private val bars = mutableListOf<View>()

    private var recorder: Recorder? = null
    private var pending: Job? = null
    private val rawParts = mutableListOf<String>()
    private var startedAt = 0L
    private var lastOutput = ""

    private var downRawX = 0f
    private var downRawY = 0f
    private var downX = 0
    private var downY = 0
    private var moved = false

    private val hideIcon = Runnable { if (state == St.ICON) applyState(St.DOT) }
    private val hideResult = Runnable { if (state == St.RESULT) applyState(St.DOT) }

    private val chunkTick = object : Runnable {
        override fun run() {
            if (state != St.LISTEN) return
            flushChunk()
            main.postDelayed(this, CHUNK_MS)
        }
    }

    private val levelTick = object : Runnable {
        override fun run() {
            if (state != St.LISTEN) return
            val lvl = recorder?.level ?: 0f
            val phase = (System.currentTimeMillis() / 90).toInt()
            bars.forEachIndexed { i, b ->
                // Each bar gets its own wobble so the wave looks alive, scaled by real loudness.
                val wobble = 0.35f + 0.65f * (((i * 37 + phase) % 10) / 9f)
                val target = (0.18f + lvl * wobble * 1.2f).coerceIn(0.18f, 1f)
                b.animate().scaleY(target).setDuration(90).start()
            }
            timerTv.text = formatTime(System.currentTimeMillis() - startedAt)
            main.postDelayed(this, 90)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must call startForeground promptly, even when the service is already running.
        try {
            startAsForeground()
        } catch (e: Throwable) {
            lastError = "foreground: $e"
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_STICKY
        if (!Perms.overlay(this)) {
            lastError = "display over other apps is not allowed"
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Perms.mic(this)) {
            lastError = "microphone is not allowed"
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            Prefs.init(this)
            pal = Themes.resolve(Prefs.theme, this)
            ui = Ui(this, pal)
            buildViews()
            wm.addView(panel, params)
            running = true
            lastError = null
            InfiniFlowAccessibilityService.onFieldFocused = { pkg, editable ->
                try {
                    onFieldFocus(pkg, editable)
                } catch (e: Throwable) {
                    lastError = e.toString()
                }
            }
            applyState(St.DOT)
            setShown(false)
        } catch (e: Throwable) {
            lastError = e.toString()
            running = false
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        InfiniFlowAccessibilityService.onFieldFocused = null
        recorder?.stop()
        recorder = null
        if (running) runCatching { wm.removeView(panel) }
        running = false
        scope.cancel()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "InfiniFlow island", NotificationManager.IMPORTANCE_LOW)
        )
        val note: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("InfiniFlow is ready")
            .setContentText("Tap the dot to dictate in any app")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTE_ID, note)
        }
    }

    // ---------- Views ----------

    private fun buildViews() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        iconImg = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        iconLetter = TextView(this).apply { visibility = View.GONE }
        iconWrap = FrameLayout(this).apply {
            background = ui.rounded(0xFF171517.toInt(), 14)
            setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3))
            layoutParams = LinearLayout.LayoutParams(ui.dp(50), ui.dp(50))
            addView(iconImg)
        }

        labelTv = ui.text("Listening", 13f, pal.ink, true)
        timerTv = ui.text("0:00", 12f, pal.mute)
        barsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(ui.dp(10), 0, ui.dp(10), 0)
            }
            for (i in 0 until 9) {
                val b = View(this@InfiniFlowOverlayService).apply { background = ui.rounded(pal.accent, 2) }
                addView(b, LinearLayout.LayoutParams(ui.dp(3), ui.dp(16)).apply {
                    setMargins(ui.dp(1), 0, ui.dp(1), 0)
                })
                bars.add(b)
            }
        }
        stopBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_stop_circle)
            setColorFilter(pal.accent)
            layoutParams = LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { setMargins(ui.dp(8), 0, 0, 0) }
            isClickable = true
            visibility = View.GONE
            setOnClickListener { if (state == St.LISTEN) stopAndPolish() }
        }
        pillRow = ui.row().apply {
            addView(labelTv)
            addView(barsRow)
            addView(timerTv)
            addView(stopBtn)
        }

        liveTv = ui.text("", 14f, pal.ink).apply {
            setPadding(0, ui.dp(8), 0, 0)
        }

        resultRow = ui.row().apply {
            addView(ui.chip("Copy", false) {
                copyToClipboard(lastOutput)
                labelTv.text = "Copied"
            })
            addView(ui.chip("Done", true) { applyState(St.DOT) })
        }

        bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(iconWrap)
            addView(pillRow)
            addView(liveTv)
            addView(resultRow)
        }

        panel = FrameLayout(this).apply {
            addView(bubble, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnTouchListener { _, e -> onTouch(e) }
        }

        params = WindowManager.LayoutParams(
            ui.dp(44), ui.dp(44),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            // x and y are insets from the bottom-right corner. -1 means "place automatically".
            x = if (Prefs.islandX >= 0) Prefs.islandX else ui.dp(12)
            y = if (Prefs.islandY >= 0) Prefs.islandY else ui.dp(120)
        }
    }

    private fun islandColor(): Int = blend(pal.bg, pal.accent, 0.10f)

    private fun applyState(s: St) {
        state = s
        setVisible(stopBtn, s == St.LISTEN)
        when (s) {
            St.DOT -> {
                setVisible(iconWrap, false); setVisible(pillRow, false)
                setVisible(liveTv, false); setVisible(resultRow, false)
                bubble.setPadding(0, 0, 0, 0)
                bubble.background = ui.rounded(pal.accent, 6)
                bubble.layoutParams = FrameLayout.LayoutParams(ui.dp(12), ui.dp(12), Gravity.CENTER)
                resize(ui.dp(44), ui.dp(44))
            }
            St.ICON -> {
                setVisible(iconWrap, true); setVisible(pillRow, false)
                setVisible(liveTv, false); setVisible(resultRow, false)
                bubble.setPadding(0, 0, 0, 0)
                bubble.background = null
                bubble.layoutParams = FrameLayout.LayoutParams(ui.dp(50), ui.dp(50), Gravity.CENTER)
                resize(ui.dp(50), ui.dp(50))
            }
            St.LISTEN, St.POLISH, St.RESULT -> {
                setVisible(iconWrap, false); setVisible(pillRow, true)
                setVisible(liveTv, true)
                setVisible(resultRow, s == St.RESULT && lastOutput.isNotEmpty())
                bubble.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12))
                bubble.background = ui.rounded(islandColor(), 22)
                bubble.layoutParams = FrameLayout.LayoutParams(ui.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                resize(ui.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
    }

    /** Applies [params] to the window. Guarded, because a late callback can arrive after the island is removed. */
    private fun pushLayout() {
        if (!running) return
        runCatching { wm.updateViewLayout(panel, params) }
    }

    private fun setVisible(v: View, on: Boolean) {
        v.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun resize(w: Int, h: Int) {
        params.width = w
        params.height = h
        pushLayout()
        bubble.post { reposition() }
    }

    /** Places the island above the keyboard, or above the focused field if they would overlap. */
    private fun reposition() {
        if (!running) return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val w = bubble.width
        val h = bubble.height
        if (w == 0 || h == 0) return

        if (Prefs.islandX >= 0 && Prefs.islandY >= 0) {
            // The user dragged it somewhere, so keep it there, but never off the screen.
            params.x = params.x.coerceIn(0, (screenW - w).coerceAtLeast(0))
            params.y = params.y.coerceIn(0, (screenH - h - ui.dp(40)).coerceAtLeast(0))
            pushLayout()
            return
        }

        val gap = ui.dp(10)
        val inset = ui.dp(12)
        val access = InfiniFlowAccessibilityService.instance
        var bottom = screenH - ui.dp(120)          // no keyboard and no field: above the nav bar
        access?.imeBounds()?.let { bottom = it.top - gap }

        val left = screenW - inset - w
        val right = screenW - inset
        val top = bottom - h
        access?.focusedInputBounds()?.let { field ->
            val overlaps = bottom > field.top && top < field.bottom && right > field.left && left < field.right
            if (overlaps) bottom = field.top - gap
        }

        params.x = inset
        params.y = (screenH - bottom).coerceIn(ui.dp(40), (screenH - h - ui.dp(40)).coerceAtLeast(ui.dp(40)))
        pushLayout()
    }

    // ---------- Touch: tap to talk, drag to move ----------

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX
                downRawY = e.rawY
                downX = params.x
                downY = params.y
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!moved && hypot(dx.toDouble(), dy.toDouble()) > ui.dp(8)) moved = true
                if (moved) {
                    val screenW = resources.displayMetrics.widthPixels
                    val screenH = resources.displayMetrics.heightPixels
                    // Insets grow when the finger moves left or up.
                    params.x = (downX - dx.toInt()).coerceIn(0, (screenW - panel.width).coerceAtLeast(0))
                    params.y = (downY - dy.toInt()).coerceIn(0, (screenH - panel.height - ui.dp(40)).coerceAtLeast(0))
                    pushLayout()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (moved) {
                    Prefs.islandX = params.x
                    Prefs.islandY = params.y
                } else {
                    onTap()
                }
            }
            MotionEvent.ACTION_CANCEL -> moved = false
        }
        return true
    }

    private fun onTap() {
        when (state) {
            St.DOT, St.ICON, St.RESULT -> startListening()
            St.LISTEN -> stopAndPolish()
            St.POLISH -> { }
        }
    }

    // ---------- Focus: show the app's icon ----------

    private fun onFieldFocus(pkg: String?, editable: Boolean) {
        if (!running) return
        if (state != St.DOT && state != St.ICON) return   // never hide or interrupt a dictation
        if (!editable) {
            main.removeCallbacks(hideIcon)
            setShown(false)
            return
        }
        setShown(true)
        if (Prefs.ambient) {
            Ambient.refresh(this) { p ->
                if (running) {
                    pal = p
                    paint()
                }
            }
        }
        main.removeCallbacks(hideIcon)
        applyState(St.ICON)
        main.postDelayed(hideIcon, ICON_MS)
    }

    /** The island stays hidden until a text field is focused. */
    private fun setShown(on: Boolean) {
        if (::panel.isInitialized) panel.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun showIconFor(pkg: String?) {
        // The island always shows the InfiniFlow mark, not the focused app's icon.
    }

    private fun letterFor(pkg: String?): String =
        pkg?.split('.')?.lastOrNull { it.isNotBlank() }?.firstOrNull()?.uppercaseChar()?.toString() ?: "V"

    // ---------- Dictation ----------

    private fun startListening() {
        main.removeCallbacks(hideIcon)
        main.removeCallbacks(hideResult)
        if (!Groq.validKey(Prefs.groqKey)) {
            toast("Add your Groq key in InfiniFlow settings first")
            return
        }
        val r = Recorder()
        if (!r.start()) {
            toast("The microphone is unavailable right now")
            return
        }
        recorder = r
        rawParts.clear()
        pending = null
        lastOutput = ""
        startedAt = System.currentTimeMillis()
        labelTv.text = "Listening"
        liveTv.text = ""
        timerTv.text = "0:00"
        applyState(St.LISTEN)
        main.postDelayed(chunkTick, CHUNK_MS)
        main.post(levelTick)
    }

    /** Sends the audio recorded since the last chunk to Groq, in order, without gaps. */
    private fun flushChunk() {
        val r = recorder ?: return
        val wav = r.drainWav()
        if (wav.size > 44 + 16_000) queue(wav)   // skip anything under half a second
    }

    private fun queue(wav: ByteArray) {
        val prev = pending
        pending = scope.launch {
            prev?.join()
            val text = withContext(Dispatchers.IO) {
                runCatching { Groq.transcribe(wav, Prefs.groqKey, Prefs.lang, Pipeline.hint()) }.getOrDefault("")
            }
            if (text.isNotBlank()) {
                rawParts.add(text.trim())
                if (state == St.LISTEN) showLive(rawParts.joinToString(" "))
            }
        }
    }

    /** Live words are faded until they are final, as in the design preview. */
    private fun showLive(s: String) {
        liveTv.text = if (s.length > 180) "…" + s.takeLast(180) else s
        liveTv.alpha = 0.5f
    }

    private fun stopAndPolish() {
        main.removeCallbacks(chunkTick)
        main.removeCallbacks(levelTick)
        val r = recorder ?: return
        recorder = null
        r.stop()
        if (!r.heardSomething()) {
            finishWith("Nothing heard")
            return
        }
        val full = r.fullWav()
        val secs = (System.currentTimeMillis() - startedAt) / 1000.0
        labelTv.text = "Transcribing…"
        applyState(St.POLISH)

        val prev = pending
        scope.launch {
            prev?.join()
            // One transcription of the whole recording gives the final text, so nothing is cut off.
            var failure: String? = null
            val fullText = if (full.size > 44 + 16_000) {
                withContext(Dispatchers.IO) {
                    runCatching { Groq.transcribe(full, Prefs.groqKey, Prefs.lang, Pipeline.hint()) }
                        .onFailure { failure = it.message }
                        .getOrNull()
                }
            } else null
            val raw = (fullText?.takeIf { it.isNotBlank() } ?: rawParts.joinToString(" ")).trim()
            if (raw.isBlank()) {
                finishWith(failure?.let { "Transcription failed: ${it.take(60)}" } ?: "Heard nothing")
                return@launch
            }
            labelTv.text = "Polishing…"
            showStrike(raw)
            delay(700)
            val out = withContext(Dispatchers.IO) {
                runCatching { Pipeline.run(raw, "") }.getOrNull()?.text ?: Pipeline.basic(raw)
            }
            if (out.isBlank()) finishWith(Pipeline.lastNote ?: "Done") else deliver(raw, out, secs)
        }
    }

    private fun showStrike(raw: String) {
        val ss = SpannableString(raw)
        FILLER.findAll(raw).forEach {
            val start = it.range.first
            val end = it.range.last + 1
            ss.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ss.setSpan(ForegroundColorSpan(pal.mute), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        liveTv.text = ss
    }

    private fun deliver(raw: String, out: String, secs: Double) {
        lastOutput = out
        liveTv.text = out
        liveTv.animate().alpha(1f).setDuration(250).start()
        val inserted = InfiniFlowAccessibilityService.instance?.insertText(out) ?: false
        if (!inserted) copyToClipboard(out)
        labelTv.text = when {
            !inserted -> "Copied. Paste it in the field."
            Pipeline.lastError != null -> "Pasted without cleanup: ${Pipeline.lastError?.take(60)}"
            else -> "Pasted"
        }
        Prefs.addHistory(Hist(System.currentTimeMillis(), raw, out, Pipeline.words(out), secs, Prefs.mode))
        applyState(St.RESULT)
        main.removeCallbacks(hideResult)
        main.postDelayed(hideResult, RESULT_MS)
    }

    private fun finishWith(msg: String) {
        lastOutput = ""
        labelTv.text = msg
        liveTv.text = ""
        applyState(St.RESULT)
        main.removeCallbacks(hideResult)
        main.postDelayed(hideResult, 2000)
    }

    // ---------- Helpers ----------

    /** Recolours everything, e.g. after an Ambient palette update. */
    private fun paint() {
        if (!running) return
        ui = Ui(this, pal)
        labelTv.setTextColor(pal.ink)
        timerTv.setTextColor(pal.mute)
        liveTv.setTextColor(pal.ink)
        bars.forEach { it.background = ui.rounded(pal.accent, 2) }
        applyState(state)
    }

    private fun copyToClipboard(s: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("infiniflow", s))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    /** Linear blend of two colours, t = 0 keeps [a] and t = 1 gives [b]. */
    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
        (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
        (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
    )
}
