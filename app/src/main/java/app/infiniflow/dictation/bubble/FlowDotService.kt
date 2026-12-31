package app.infiniflow.dictation.bubble

import app.infiniflow.dictation.audio.AudioStore
import app.infiniflow.dictation.Features
import app.infiniflow.dictation.ui.compose.tonal
import androidx.compose.ui.graphics.toArgb
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.Appearance
import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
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
import androidx.compose.foundation.layout.fillMaxSize
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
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
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.audio.Recorder
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.sin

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

    private enum class St { DOT, ICON, LISTEN, RESULT, LEARN }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val recorder = Recorder()

    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    /** Where the user dragged the panel, from its default place next to the dot. */
    private var panelDx = 0f
    private var panelDy = 0f
    private lateinit var root: FrameLayout
    private var composeOwner: OverlayComposeOwner? = null
    private lateinit var panelView: View
    /** The glide to the nearest edge, if one is running. */
    /** True while the dot is hidden, waiting for a text field. The service keeps running. */
    private var dotHidden = false

    /** True once FlowDot is being switched off: the dot shrinks away, then the service stops. */
    private var dismissing = false

    /** True once the dot has sprung in, so it springs in only once per run. */
    private var dotShown = false

    /** The frame callback that drives the release physics, if it is running. */
    private var flowFrame: android.view.Choreographer.FrameCallback? = null
    /** The dot as a ball on the surface of a liquid. */
    private val flowBall = FlowDotPhysics()
    /** Tracks the finger during a drag, so a throw keeps its speed. */
    private var tracker: android.view.VelocityTracker? = null

    /** Stops the release physics, if it is running. */
    private fun stopSnap() {
        // If a glide is still running, the stored centre follows the ball, so any re-placement keeps it in place.
        if (flowFrame != null) {
            centreX = flowBall.x
            centreY = flowBall.y
        }
        flowFrame?.let { android.view.Choreographer.getInstance().removeFrameCallback(it) }
        flowFrame = null
    }
    /** Bumped on every state change, so a deferred clamp from an earlier state cannot move the window later. */
    private var panelLayoutVersion = 0

    /** Height of the root the last time it was laid out, so the layout listener acts only on real changes. */
    private var lastRootHeight = -1

    /** Last position written to the window, for the jump diagnostic. */
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private lateinit var dot: View
    private lateinit var orb: SphereView
    private lateinit var iconTile: FrameLayout
    private lateinit var pill: LinearLayout
    private lateinit var barsView: BarsView
    private lateinit var label: TextView
    private lateinit var timer: TextView
    private lateinit var stop: ImageView
    private lateinit var row: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var cancelBtn: TextView
    private lateinit var learnPanel: LinearLayout
    private lateinit var learnText: TextView
    private lateinit var learnChips: LinearLayout
    // Corrections waiting for a yes or no. Each entry is the replacement and the misheard forms that map to it.
    private val learnQueue = ArrayDeque<Pair<String, MutableList<String>>>()
    private val learnNext = Runnable { advanceLearn() }
    private val phraseWorker = Executors.newSingleThreadExecutor()
    private val phrases = mutableListOf<String>()
    private lateinit var resultText: TextView
    private val cleanup by lazy { CleanupAnimator(resultText) }
    private lateinit var liveDot: View
    private lateinit var halo: View
    private var pulse: ObjectAnimator? = null
    private var livePulse: ObjectAnimator? = null

    private var state = St.DOT
    /** The FlowDot has folded into a FlowPill after sitting unused in a text field. Tapping the FlowPill opens the FlowDot. */
    private var pillMode = false
    private var lastUsed = 0L
    private var lastTyped = 0L
    private val idleTick = Runnable { checkIdle() }
    private val PILL_DP = 16f
    /** Unused this long while the user is typing: the FlowDot folds into a FlowPill. */
    private val IDLE_WHILE_TYPING_MS = 7000L
    /** Unused this long while the user is not typing: the FlowDot folds into a FlowPill. */
    private val IDLE_RESTING_MS = 10000L
    /** A keystroke within this time counts as typing. */
    private val TYPING_GAP_MS = 2000L
    /** True while the service is a foreground service. That happens only while dictating. */
    private var isForeground = false
    private var startedAt = 0L

    private var downRawX = 0f
    private var downRawY = 0f
    private var downX = 0
    private var downY = 0
    private var moved = false
    // True while the cancel fade runs, so a tap cannot start or stop a dictation in that moment.
    private var cancelling = false
    // True from the moment a dictation is stopped until the next one starts, so a late preview cannot animate over the result.
    private var stopping = false
    /** True once a delivery has been queued for this session, so a repeated tick does nothing. */
    private var delivering = false
    /** Bumped on start and on cancel. A delivery from an older session is discarded. */
    private var session = 0

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private val hideIcon = Runnable { if (state == St.ICON) applyState(St.DOT) }
    private val hideResult = Runnable { if (state == St.RESULT) applyState(St.DOT) }

    /** Feeds the live level to the bars. The bars draw themselves, so nothing resizes. */
    private fun updateBars(raw: Float) {
        val lvl = AdaptiveLevel.next(raw)
        barsView.setLevel(lvl)
        PanelState.level = lvl
    }

    private val levelTick = object : Runnable {
        override fun run() {
            if (state != St.LISTEN) return
            val lvl = recorder.level
            updateBars(lvl)
            timer.text = formatTime(System.currentTimeMillis() - startedAt)
            PanelState.timer = formatTime(System.currentTimeMillis() - startedAt)
            main.postDelayed(this, 90)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        try {
            startUp()
            Settings.dotStatus = "Running"
            FlowLog.log("started")
            main.post(heartbeat)
        } catch (e: Throwable) {
            // Stop quietly instead of letting the app crash, and keep the reason where the user can read it.
            android.util.Log.e("FlowDot", "FlowDot could not start", e)
            Settings.dotStatus = "Failed: " + e.stackTraceToString().take(1500)
            FlowLog.log("start failed: ${e.javaClass.simpleName}: ${e.message}")
            instance = null
            runCatching { stopSelf() }
        }
    }

    /** Once a minute, writes what the dot's inputs look like: text-field detection, the dot's state and the permissions. */
    private val heartbeat: Runnable = object : Runnable {
        override fun run() {
            FlowLog.log("heartbeat textDetection=${app.infiniflow.dictation.access.InsertAccessibilityService.connected()} " +
                "dot=$state attached=${::root.isInitialized && root.isAttachedToWindow} hidden=$dotHidden " +
                "enabled=${Settings.dotEnabled} always=${Settings.dotAlways} overlay=${Permissions.overlay(this@FlowDotService)}")
            main.postDelayed(this, 60_000L)
        }
    }

    private fun startUp() {
        Settings.init(this)
        if (!Permissions.overlay(this)) throw IllegalStateException("Display over other apps is not allowed")
        instance = this
        createChannel()
        // No foreground notification while the dot rests. It becomes a foreground service only while dictating.
        buildViews()
        applyLook()
        // Step 1 of the Compose move: give the window a Compose host. It draws nothing yet, so nothing changes on screen.
        root.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val key = (bottom - top) * 100000 + (right - left)
            if (key != lastRootHeight) {
                lastRootHeight = key
                if (state == St.LISTEN || state == St.RESULT || state == St.LEARN) placeFromCentre()
            }
        }
        composeOwner = OverlayComposeOwner().also { owner ->
            owner.attachTo(root)
            panelView = androidx.compose.ui.platform.ComposeView(this).apply {
                setContent { FlowPanelCompose() }
            }
            owner.resume()
        }
        wirePanelActions()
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
        // A start made with startForegroundService must reach startForeground within five seconds, or Android stops
        // the app. So the service becomes foreground for an instant, and its notification is removed at once.
        if (!isForeground) {
            runCatching { foreground(buildNotification("FlowDot"), micOn = false) }
            dropForeground()
        }
        if (!::root.isInitialized) {
            // Setup failed in onCreate, so there is nothing to run.
            return START_NOT_STICKY
        }
        FlowLog.log("onStartCommand action=${intent?.action} dotEnabled=${Settings.dotEnabled} dotAlways=${Settings.dotAlways}")
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent == null) {
            // Android restarted the service after stopping the app. Only keep it if the user wants it on.
            if (!Settings.dotAlways) { stopSelf(); return START_NOT_STICKY }
        }
        if (!Settings.dotEnabled) { stopSelf(); return START_NOT_STICKY }
        // A new start reaches the running service: wake it, so a stuck state cannot survive a toggle.
        wake()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::dot.isInitialized) applyLook()
    }

    override fun onDestroy() {
        main.removeCallbacks(idleTick)
        FlowLog.log("service destroyed")
        main.removeCallbacks(heartbeat)
        composeOwner?.destroy()
        composeOwner = null
        // Only clear the shared handle if it still points at this service. A newer service may already own it.
        if (instance === this) {
            instance = null
            Settings.dotStatus = "Stopped"
        }
        main.removeCallbacksAndMessages(null)
        pulse?.cancel()
        livePulse?.cancel()
        recorder.stop()
        runCatching { wm.removeView(root) }
        worker.shutdown()
        phraseWorker.shutdownNow()
        super.onDestroy()
    }

    // ---------- Views ----------

    private fun buildViews() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        halo = View(this)
        dot = SphereView(this)
        val mark = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconTile = FrameLayout(this).apply {
            background = rounded(scheme().surfaceContainer.toArgb(), 14)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            addView(mark, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        label = TextView(this).apply {
            text = "Listening"
            textSize = 13f
            setTextColor(ink())
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        timer = TextView(this).apply {
            text = "0:00"
            textSize = 12f
            setTextColor(muted())
        }
        orb = SphereView(this).apply {
            setStyle(accent(), 255)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { setMargins(dp(10), 0, dp(10), 0) }
        }
        cancelBtn = TextView(this).apply {
            text = "\u00D7"
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(ink())
            background = rounded((0x2E shl 24) or (ink() and 0x00FFFFFF), 999)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { setMargins(dp(8), 0, 0, 0) }
            contentDescription = "Cancel dictation"
            setOnClickListener { cancelDictation() }
        }
        stop = ImageView(this).apply {
            setImageResource(R.drawable.ic_stop_circle)
            setColorFilter(accent())
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(8), 0, 0, 0) }
            setOnClickListener { if (state == St.LISTEN) stopAndDeliver() }
        }
        liveDot = View(this).apply { background = rounded(bar(), 4) }
        livePulse = ObjectAnimator.ofFloat(liveDot, View.ALPHA, 1f, 0.2f).apply {
            duration = 700
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
        }
        // The live sound bars: created before the row that holds them.
        barsView = BarsView(this).apply {
            visibility = View.GONE
            colour = accent()
        }
        row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(liveDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { setMargins(0, 0, dp(8), 0) })
            addView(label)
            addView(timer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(12), 0, dp(8), 0) })
            addView(cancelBtn)
            addView(barsView, LinearLayout.LayoutParams(dp(64), dp(28)).apply { setMargins(dp(4), 0, dp(4), 0) })
            addView(stop)
        }
        resultText = TextView(this).apply {
            textSize = 14f
            setTextColor(ink())
            setPadding(0, dp(6), 0, 0)
        }
        chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            addView(chip("Copy") { copyToClipboard(resultText.text.toString()) })
            addView(chip("Done") { applyState(St.DOT) })
        }
        learnText = TextView(this).apply {
            textSize = 15f
            setTextColor(ink())
        }
        learnChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
            addView(chip("Yes, always") { acceptLearn() })
            addView(chip("Not now") { dismissLearn() })
        }
        learnPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(learnText)
            addView(learnChips)
        }
        // One panel: the live words while you speak, then the final text with Copy and Done.
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(row)
            addView(resultText)
            addView(chips)
            addView(learnPanel)
        }

        root = FrameLayout(this).apply {
            addView(dot, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(iconTile, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER))
            addView(pill, FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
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
        background = rounded(accent(), 999)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, 0, dp(8), 0)
        }
        setOnClickListener { onTap() }
    }

    private fun applyState(s: St) {
        // Any state change makes earlier deferred clamps stale, so they will not run.
        panelLayoutVersion++
        val prev = state
        if (prev == St.LISTEN && s != St.LISTEN && !stopping) stopCapture()
        PanelState.status = if (s == St.LISTEN) "listening" else ""
        state = s
        // Back at rest: no dictation is running, so the notification goes.
        if (s == St.DOT) dropForeground()
        // The first time the dot shows, it springs in. This runs after the state is set, so the window knows it is the dot.
        if (s == St.DOT && !dotShown && ::dot.isInitialized) {
            dotShown = true
            applySize()
            (dot as SphereView).playAppear()
        }
        // Only a real change of state stops a glide. A repeated DOT (for example from a focus event) must not
        // cut a throw short.
        if (prev != s) stopSnap()
        // Leaving the panel discards the text and stops any word animation still running.
        if (s == St.DOT || s == St.ICON) {
            cleanup.cancel()
            resultText.text = ""
            PanelState.result = ""
        }
        // A new listen starts empty, so no text from the last one can come back.
        if (s == St.LISTEN) {
            cleanup.showInstant("", accent(), ink(), muted())
            resultText.text = ""
            PanelState.result = ""
        }
        // Folding: any state other than the rest state shows the FlowDot. The rest state starts its idle timer.
        if (s != St.DOT) pillMode = false
        if (s == St.DOT) {
            markUsed()
            scheduleIdleCheck()
        }
        dot.visibility = if (s == St.DOT) View.VISIBLE else View.GONE
        halo.visibility = if (s == St.DOT) View.VISIBLE else View.GONE
        if (s != St.ICON) iconTile.clearAnimation()
        iconTile.visibility = if (s == St.ICON) View.VISIBLE else View.GONE
        val panel = s == St.LISTEN || s == St.RESULT || s == St.LEARN
        // The Compose panel replaces the old panel view. The old view keeps updating, but stays hidden.
        pill.visibility = View.GONE
        PanelState.mode = if (panel) s.name else ""
        if (panel) attachPanel() else detachPanel()
        row.visibility = if (s == St.LISTEN) View.VISIBLE else View.GONE
        barsView.visibility = if (s == St.LISTEN) View.VISIBLE else View.GONE
        chips.visibility = if (s == St.RESULT) View.VISIBLE else View.GONE
        resultText.visibility = if (s == St.LEARN) View.GONE else View.VISIBLE
        learnPanel.visibility = if (s == St.LEARN) View.VISIBLE else View.GONE
        if (s == St.LISTEN) {
            livePulse?.start()
        } else {
            livePulse?.cancel()
            liveDot.alpha = 1f
        }
        when (s) {
            St.DOT -> {
                applySize()
                if (learnQueue.isNotEmpty()) main.postDelayed({ if (state == St.DOT) showLearn() }, 900L)
            }
            St.ICON -> setSize(50, 50)
            St.LISTEN, St.RESULT, St.LEARN -> {
                setSize(330, ViewGroup.LayoutParams.WRAP_CONTENT)
                // Measure and place the panel straight away, so it never shows clipped.
                placePanelNow()
            }
        }
    }

    /** The panel opens like a sheet unfurling from the dot: it grows down from its top edge, with a little overshoot. */
    private fun unfurl(v: View) {
        v.pivotY = 0f
        v.scaleY = 0.05f
        v.alpha = 0f
        v.animate().scaleY(1f).alpha(1f).setDuration(480L).setInterpolator(OvershootInterpolator(0.7f)).start()
    }

    private fun setSize(wDp: Int, hDp: Int) {
        resizeKeepingCentre(dp(wDp), if (hDp == ViewGroup.LayoutParams.WRAP_CONTENT) hDp else dp(hDp))
        moveWindows()
    }

    /**
     * Resizes the window and keeps the dot's centre where it is. The window is anchored to the right edge,
     * so a wider window would otherwise move its centre, which looks like a jump.
     */
    private fun resizeKeepingCentre(newWidth: Int, newHeight: Int) {
        val oldWidth = params.width
        val oldHeight = params.height
        if (oldWidth > 0 && newWidth > 0) {
            // Right-edge offset: the centre sits at x + width / 2 from the right, so x changes by half the width change.
            params.x += (oldWidth - newWidth) / 2
        }
        if (oldHeight > 0 && newHeight > 0) {
            // Top-edge offset: the same rule for height, so a taller or shorter window does not move the dot.
            params.y += (oldHeight - newHeight) / 2
        }
        params.width = newWidth
        params.height = newHeight
    }

    /**
     * Makes sure the window is on screen, attached and visible before it is shown. If the system dropped the
     * window, it is added again. A window dragged or rotated off the edge is brought back.
     */
    private fun ensureWindow() {
        if (!root.isAttachedToWindow) {
            FlowLog.log("window detached, adding it again")
            runCatching { wm.addView(root, params) }.onFailure { FlowLog.log("addView failed: ${it.javaClass.simpleName}: ${it.message}") }
        }
        val m = resources.displayMetrics
        params.x = params.x.coerceIn(0, maxOf(0, m.widthPixels - params.width))
        params.y = params.y.coerceIn(0, maxOf(0, m.heightPixels - params.height))
        runCatching { wm.updateViewLayout(root, params) }.onFailure { FlowLog.log("updateViewLayout failed: ${it.javaClass.simpleName}: ${it.message}") }
    }

    /** True while the service's window is really on screen. */
    fun isUsable(): Boolean =
        ::root.isInitialized && (root.isAttachedToWindow || System.currentTimeMillis() - createdAt < STARTUP_GRACE_MS)

    private val createdAt = System.currentTimeMillis()
    private val STARTUP_GRACE_MS = 3000L

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    /** The app's colour scheme for the current theme and accent. The dot, the panel and the share card all use it. */
    private fun scheme() = tonal(darkUi(), androidx.compose.ui.graphics.Color(accent()))

    private fun islandColor(): Int = blend(scheme().surface.toArgb(), accent(), 0.10f)

    /** Applies the dot's size, opacity and colour from Settings and the current theme. */
    private fun applyLook() {
        val colour = dotColour()
        (dot as SphereView).setOffline(Settings.engine == "offline")
        val alpha = 255 * Settings.dotOpacity.coerceIn(20, 100) / 100
        (dot as SphereView).setStyle(colour, alpha)
        (dot as SphereView).setInstrument(app.infiniflow.dictation.ui.compose.Style.from(Settings.uiStyle) == app.infiniflow.dictation.ui.compose.Style.CONTROL_ROOM)
        PanelState.ink = ink()
        PanelState.accent = accent()
        PanelState.dark = ((ink() shr 16 and 0xff) * 0.299 + (ink() shr 8 and 0xff) * 0.587 + (ink() and 0xff) * 0.114) > 128
    }

    /** The window and the views: 2.2 times the visible dot, so the rings fit around it. */
    /**
     * The flow circle's visible diameter in dp. Control Room's glass reaches the outer edge of Classic's halo,
     * so the same size setting gives the same outermost size in both styles.
     */
    private fun circleDp(): Float = when {
        pillMode -> PILL_DP
        isControlRoom() -> classicOuterDp()
        else -> Settings.dotSize.coerceIn(10, 120) * 1.5f * dotScale()
    }

    /**
     * The Classic dot's outermost diameter in dp. SphereView draws the outer halo at 1.95 times the ring radius,
     * its wave adds up to about 0.07 and its outline about 0.08, so the widest point is about 2.1 times the ring
     * radius. The ring radius is half the ring diameter, so the outer diameter is 2.1 times the ring diameter.
     */
    private fun classicOuterDp(): Float = 2.1f * classicRingDp() * dotScale()

    /** The Classic ring's diameter in dp before the screen-height limit. */
    private fun classicRingDp(): Float {
        val circle = Settings.dotSize.coerceIn(10, 120) * 1.5f
        return if (Settings.syncFlow) circle else maxOf(Settings.ringSize.toFloat(), circle * 1.1f)
    }

    /** The largest the dot's outermost edge can be: 55% of the screen height. */
    private fun maxDotDp(): Float = resources.displayMetrics.let { 0.55f * it.heightPixels / it.density }

    /** 1 when the dot fits under the limit; otherwise the factor that brings its outermost edge down to the limit. */
    private fun dotScale(): Float {
        val outer = 2.1f * classicRingDp()
        val limit = maxDotDp()
        return if (outer <= limit) 1f else limit / outer
    }

    /**
     * The flow ring's diameter in dp. Synced: it equals the circle. Not synced: its own size,
     * but never smaller than 1.1 times the circle, so the rings always stay clear of the dot.
     */
    private fun ringDp(): Float = when {
        pillMode -> PILL_DP
        // Control Room's face has no separate rings, so the window only needs a small margin around the face.
        app.infiniflow.dictation.ui.compose.Style.from(Settings.uiStyle) == app.infiniflow.dictation.ui.compose.Style.CONTROL_ROOM -> circleDp() * 1.04f
        Settings.syncFlow -> circleDp()
        else -> maxOf(Settings.ringSize.toFloat() * dotScale(), circleDp() * 1.1f)
    }

    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    /**
     * Sets the one dot window from the settings: its size, and the circle and ring inside it.
     * Called when the dot appears and whenever a size setting changes.
     */
    /**
     * The dot's window size in pixels. It is set once, large enough for the biggest the drawing ever gets: the
     * outer halo in Classic, or the glass with its overshoot in Control Room. A window draws only inside its own
     * bounds, so a smaller window cuts the drawing off. A fixed size also means the window never has to move or
     * resize while the dot animates.
     */
    private fun dotSidePx(): Int {
        val reach = if (isControlRoom()) dpf(circleDp()) / 2f * 1.25f   // glass, its overshoot and its outline
                    else dpf(ringDp()) / 2f * 2.4f                       // outer halo: about 2.2 ring radii, plus its stroke
        return maxOf(dp(40), (2f * reach).toInt() + dp(4))
    }

    private fun applySize() {
        val base = dotSidePx()
        dotBasePx = base
        resizeKeepingCentre(base, base)
        (dot as SphereView).pillMode = pillMode
        (dot as SphereView).setGeometry(dpf(circleDp()) / 2f, dpf(ringDp()) / 2f)
        clampToScreen()
    }


    /** Width of the dot's window in pixels, as it was last set. */
    private var dotBasePx = 0

    private fun dotInset(): Int = if (isControlRoom()) 0 else dp(15)

    /** Control Room has no edge margin: its dot sits right up to the glass edge. */
    private fun isControlRoom(): Boolean =
        app.infiniflow.dictation.ui.compose.Style.from(Settings.uiStyle) == app.infiniflow.dictation.ui.compose.Style.CONTROL_ROOM

    /** Pushes the window's position and size to the screen. */
    /** A hidden dot must not take taps meant for the app underneath, so its window stops receiving touches. */
    private fun setDotTouchable(touchable: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val next = if (touchable) params.flags and flag.inv() else params.flags or flag
        if (next == params.flags) return
        params.flags = next
        runCatching { wm.updateViewLayout(root, params) }
    }

    private fun moveWindows() {
        // Diagnostic: if the window jumps by more than 30 dp between updates, record which code moved it.
        val jumpLimit = dp(30)
        val dx = params.x - lastX
        val dy = params.y - lastY
        if (lastX != Int.MIN_VALUE && (kotlin.math.abs(dx) > jumpLimit || kotlin.math.abs(dy) > jumpLimit)) {
            val caller = Throwable().stackTrace.getOrNull(1)?.methodName ?: "?"
            Settings.dotStatus = "Jump of ${dx}px, ${dy}px from $caller at state $state"
        }
        lastX = params.x
        lastY = params.y
        runCatching { wm.updateViewLayout(root, params) }
    }


    /** The system accent (light or dark variant) when Match app theme is on, else the fixed purple. */
    private fun dotColour(): Int {
        val c = if (Settings.dotAmbient) pastelAccent() else accent()
        // Offline: the dot is pulled toward grey, like the rest of the app.
        if (Settings.engine != "offline") return c
        val r = (c shr 16) and 0xff; val g = (c shr 8) and 0xff; val b = c and 0xff
        val grey = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
        return blend(c, Color.rgb(grey, grey, grey), 0.7f)
    }

    /** The accent for the dot. The light theme uses a deep accent, so the dot lifts it towards white to stay pastel. */
    private fun pastelAccent(): Int = if (darkUi()) accent() else blend(accent(), 0xFFFFFFFF.toInt(), 0.5f)

    /** The app's accent for this theme. Follows the Settings choice, or the wallpaper on Android 12+. */
    private fun accent(): Int {
        if (Settings.accent == "wallpaper" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.getColor(this, if (darkUi()) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
        }
        return Appearance.primary(darkUi(), Settings.accent)
    }

    private fun darkUi(): Boolean = Appearance.isDark(this)
    private fun bar(): Int = blend(accent(), 0xFFFFFFFF.toInt(), 0.5f)
    private fun ink(): Int = scheme().onSurface.toArgb()
    private fun muted(): Int = scheme().onSurfaceVariant.toArgb()
    private fun pill(): Int = scheme().surfaceContainerHigh.toArgb()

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
        setColor(pill())
        setStroke(dp(1), (0x59 shl 24) or (accent() and 0x00FFFFFF))
    }

    // ---------- Touch: tap to dictate, drag to move ----------

    /** Empty space between the dot and its window's edge. The window may run past the screen by this much. */


    /** Keeps the panel inside the screen, so it never runs past an edge. */
    /** The dot's centre on screen, in pixels. It moves only when the dot is dragged or snapped. */
    private var centreX = Float.NaN
    private var centreY = Float.NaN

    /** Reads the centre from the window as it is now. */
    private fun captureCentre() {
        val m = resources.displayMetrics
        val h = windowHeight()
        centreX = m.widthPixels - params.x - params.width / 2f
        centreY = params.y + h / 2f
    }

    /**
     * Places the window so its centre is at the stored centre, kept on screen.
     * Uses the window's measured height, so a panel that is still growing is placed correctly.
     */
    private fun placeFromCentre(heightOverride: Int? = null) {
        if (centreX.isNaN() || centreY.isNaN()) captureCentre()
        val m = resources.displayMetrics
        val w = params.width
        // The panel has no fixed height, so it is placed only once its real height is measured.
        if (heightOverride == null && params.height <= 0 && root.height <= 0) return
        val h = heightOverride ?: windowHeight()
        val panel = state == St.LISTEN || state == St.RESULT || state == St.LEARN
        val left: Int
        val top: Int
        if (panel) {
            // The panel grows away from the screen edge the dot is near, so the dot sits on the panel's
            // edge that is nearest that screen edge. The panel then never needs to shift to stay on screen.
            val half = dpf(circleDp()) / 2f
            left = ((if (centreX > m.widthPixels / 2f) centreX + half - w else centreX - half) + panelDx).toInt()
            top = ((if (centreY > m.heightPixels / 2f) centreY + half - h else centreY - half) + panelDy).toInt()
        } else {
            left = (centreX - w / 2f).toInt()
            top = (centreY - h / 2f).toInt()
        }
        val leftClamped = left.coerceIn(0, (m.widthPixels - w).coerceAtLeast(0))
        val topClamped = top.coerceIn(0, (m.heightPixels - h).coerceAtLeast(0))
        params.x = m.widthPixels - leftClamped - w
        params.y = topClamped
        moveWindows()
    }

    /** Adds the Compose panel to the window, at the panel's width. */
    private fun attachPanel() {
        if (panelView.parent == null) {
            root.addView(panelView, FrameLayout.LayoutParams(dp(330), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun detachPanel() {
        if (panelView.parent != null) root.removeView(panelView)
    }

    /** Measures the panel's real height now, then places it around the dot's centre. */
    private fun placePanelNow() {
        if (state != St.LISTEN && state != St.RESULT && state != St.LEARN) return
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dp(330), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        // The window keeps sizing to its content, so growing text is never clipped.
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT
        placeFromCentre(root.measuredHeight.coerceAtLeast(dp(40)))
    }

    /** The window's height: its fixed height for the dot, its measured height for the panel. */
    private fun windowHeight(): Int = params.height.takeIf { it > 0 } ?: root.height.takeIf { it > 0 } ?: dp(40)

    /** Kept under its old name: every caller now places the window around the stored centre. */
    private fun clampToScreen() = placeFromCentre()

    /**
     * The release. The dot becomes a light ball on the surface of a liquid. FlowDotPhysics moves it every frame:
     * pulled to the nearest edge, slowed by friction, bounced back from the edges, and drawn with a small visual
     * overshoot. The release speed comes from the drag, capped.
     */
    private fun snapToEdge() {
        stopSnap()
        val m = resources.displayMetrics
        val w = params.width
        val h = params.height
        val ball = flowBall
        ball.width = m.widthPixels.toFloat()
        ball.height = m.heightPixels.toFloat()
        // The padding is 15dp, measured from the outermost ring. The rings already take part of it, so when they
        // reach 15dp the padding is gone and the rings sit on the screen edge.
        val circleR = dpf(circleDp()) / 2f
        val outerRing = dpf(ringDp()) * 1.05f
        ball.radius = if (isControlRoom()) circleR else maxOf(circleR + dpf(15f), outerRing)
        ball.sideBuffer = 0f
        ball.bottomBuffer = 0f
        ball.topBuffer = flowTopBuffer()
        ball.x = (m.widthPixels - params.x - w / 2f).coerceIn(ball.radius, m.widthPixels - ball.radius)
        ball.y = (params.y + h / 2f).coerceIn(ball.radius + ball.topBuffer, m.heightPixels - ball.radius - ball.bottomBuffer)
        ball.visualX = 0f
        ball.visualY = 0f
        // The release speed from the drag, in screen pixels per second, capped at 4200.
        val sx = tracker?.xVelocity ?: 0f
        val sy = tracker?.yVelocity ?: 0f
        val speed = hypot(sx, sy)
        val scale = if (speed > 4200f) 4200f / speed else 1f
        ball.vx = sx * scale
        ball.vy = sy * scale

        var last = 0L
        val frame = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val dt = if (last == 0L) 1f / 60f else ((frameTimeNanos - last) / 1_000_000_000f).coerceAtMost(1f / 30f)
                last = frameTimeNanos
                ball.step(dt)
                placeBall(ball, w, h)
                centreX = ball.x
                centreY = ball.y
                if (ball.isAtRest()) {
                    flowFrame = null
                } else {
                    android.view.Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
        flowFrame = frame
        android.view.Choreographer.getInstance().postFrameCallback(frame)
    }

    /** The space kept clear at the top: the status bar, then a 10dp buffer. */
    private fun flowTopBuffer(): Float {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (id > 0) resources.getDimensionPixelSize(id) else dp(28)
        return statusBar.toFloat()
    }

    /** Puts the window around the ball, with its visual offset, and keeps the drawing on the screen. */
    private fun placeBall(ball: FlowDotPhysics, w: Int, h: Int) {
        val m = resources.displayMetrics
        val left = (ball.x + ball.visualX - w / 2f).coerceIn(0f, (m.widthPixels - w).coerceAtLeast(0).toFloat())
        val top = (ball.y + ball.visualY - h / 2f).coerceIn(0f, (m.heightPixels - h).coerceAtLeast(0).toFloat())
        params.x = m.widthPixels - left.roundToInt() - w
        params.y = top.roundToInt()
        moveWindows()
    }

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A touch always stops any glide still running, so the dot stays where the finger is.
                stopSnap()
                markUsed()
                // The stored centre must match where the dot is now, so no later re-placement moves it back.
                captureCentre()
                tracker?.recycle()
                tracker = android.view.VelocityTracker.obtain().also { it.addMovement(e) }
                downRawX = e.rawX; downRawY = e.rawY
                downX = params.x; downY = params.y
                moved = false
                // Press: the dot squeezes in a little, so it feels like a real button.
                dot.animate().scaleX(0.82f).scaleY(0.82f).setDuration(120).start()
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(e)
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!moved && hypot(dx.toDouble(), dy.toDouble()) > dp(8)) moved = true
                if (moved) {
                    val m = resources.displayMetrics
                    // Anchored to the right edge: moving left increases the right inset.
                    val ins = dotInset()
                    params.x = (downX - dx.toInt()).coerceIn(ins, (m.widthPixels - params.width - ins).coerceAtLeast(ins))
                    params.y = (downY + dy.toInt()).coerceIn(flowTopBuffer().toInt(), (m.heightPixels - params.height - ins).coerceAtLeast(ins))
                    moveWindows()
                    // Follow the finger: the stored centre moves with the dot, so it stays put after the drag.
                    captureCentre()
                }
            }
            MotionEvent.ACTION_UP -> {
                springBack()
                tracker?.computeCurrentVelocity(1000)
                if (moved) snapToEdge() else onTap()
                tracker?.recycle()
                tracker = null
            }
            MotionEvent.ACTION_CANCEL -> {
                moved = false
                tracker?.recycle()
                tracker = null
                springBack()
            }
        }
        return true
    }

    /** Release: the dot springs back past full size and settles. */
    private fun springBack() {
        dot.animate().scaleX(1f).scaleY(1f).setDuration(420)
            .setInterpolator(OvershootInterpolator(2.2f)).start()
    }

    /** Cancel while listening: stop the mic, drop the audio and words, and fade the panel away without pasting. */
    /** Hands the Compose panel's buttons the same actions the old buttons had. */
    private fun wirePanelActions() {
        PanelState.onStop = { if (state == St.LISTEN && !stopping && !delivering) stopAndDeliver() }
        PanelState.onCancel = { cancelDictation() }
        PanelState.onCopy = { copyToClipboard(PanelState.result) }
        PanelState.onDone = { applyState(St.DOT) }
        PanelState.onAcceptLearn = { acceptLearn() }
        PanelState.onDismissLearn = { dismissLearn() }
        PanelState.onRetry = {
            PanelState.error = ""
            PanelState.status = "working"; PanelState.stage = 0
            retryFailed(fromLater = false)
        }
        PanelState.onLater = {
            // Saved clips stay on the phone and send by themselves when the connection is back. No timer.
            PanelState.error = ""
            PanelState.notice = "Saved. Sends when the connection is back."
            synchronized(failedPhrases) { failedPhrases.clear() }
            // The saved dictation now belongs to the background sender.
            sessionClipId?.let { app.infiniflow.dictation.audio.AudioStore.inFlight.remove(it) }
            sessionClipId = null
            applyState(St.DOT)
        }
        PanelState.onDrag = { dx, dy ->
            panelDx += dx
            panelDy += dy
            placeFromCentre()
        }
        app.infiniflow.dictation.audio.PendingAudio.onBack = {
            if (synchronized(failedPhrases) { failedPhrases.isNotEmpty() }) retryFailed(fromLater = false)
        }
    }

    /** Stops listening without delivering. Used when the panel closes mid-listen, so nothing keeps recording. */
    private fun stopCapture() {
        stopping = true
        main.removeCallbacks(levelTick)
        runCatching { recorder.stop() }
        recorder.onPhrase = null
        setMicForeground(false)
    }

    private fun cancelDictation() {
        if (state != St.LISTEN || cancelling) return
        cancelling = true
        stopping = true
        session++
        synchronized(failedPhrases) { failedPhrases.clear() }
        main.removeCallbacks(laterTick)
        root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        main.removeCallbacks(levelTick)
        runCatching { recorder.stop() }
        setMicForeground(false)
        recorder.onPhrase = null
        synchronized(phrases) { phrases.clear() }
        cleanup.cancel()
        pill.animate().alpha(0f).scaleY(0.9f).setDuration(200).withEndAction {
            pill.alpha = 1f
            pill.scaleY = 1f
            cancelling = false
            applyState(St.DOT)
        }.start()
    }

    // ---------- Learning: ask before remembering a correction ----------

    /** Adds corrections from a field edit to the queue and asks about them, one question at a time. */
    private fun enqueueLearn(pairs: List<Pair<String, String>>) {
        for ((from, to) in pairs) {
            val existing = learnQueue.firstOrNull { it.first == to }
            if (existing != null) {
                if (from !in existing.second) existing.second.add(from)
            } else {
                learnQueue.addLast(to to mutableListOf(from))
            }
        }
        if (state == St.DOT || state == St.ICON) showLearn()
    }

    private fun showLearn() {
        val head = learnQueue.firstOrNull()
        if (head == null) {
            applyState(St.DOT)
            return
        }
        val misheard = head.second.joinToString(" or ") { "\u201c$it\u201d" }
        learnText.text = "Always write \u201c${head.first}\u201d instead of $misheard?"
        PanelState.learn = "Always write \u201c${head.first}\u201d instead of $misheard?"
        learnChips.visibility = View.VISIBLE
        applyState(St.LEARN)
    }

    private fun acceptLearn() {
        val head = learnQueue.removeFirstOrNull() ?: return
        val db = Db.get(applicationContext)
        head.second.forEach { db.addCorrection(it, head.first) }
        learnText.text = "Added to your dictionary: \u201c${head.first}\u201d."
        PanelState.learn = "Added to your dictionary: \u201c${head.first}\u201d."
        learnChips.visibility = View.GONE
        main.removeCallbacks(learnNext)
        main.postDelayed(learnNext, 1500L)
    }

    private fun dismissLearn() {
        learnQueue.removeFirstOrNull()
        advanceLearn()
    }

    private fun advanceLearn() {
        main.removeCallbacks(learnNext)
        // Only move on while the prompt is on screen. If the user has started dictating, the rest waits for DOT.
        if (state != St.LEARN) return
        if (learnQueue.isEmpty()) applyState(St.DOT) else showLearn()
    }

    // ---------- Folding the FlowDot into a FlowPill ----------

    /** The dot was used: touched, or just shown. The idle time starts again from now. */
    private fun markUsed() {
        lastUsed = android.os.SystemClock.uptimeMillis()
    }

    /** Looks at the idle time once a second while the FlowDot rests. */
    private fun scheduleIdleCheck() {
        main.removeCallbacks(idleTick)
        main.postDelayed(idleTick, 1000L)
    }

    private fun checkIdle() {
        if (state != St.DOT || pillMode || dotHidden || dismissing) return
        val now = android.os.SystemClock.uptimeMillis()
        // Typing in the field shortens the wait, so the dot gets out of the way sooner.
        val limit = if (now - lastTyped < TYPING_GAP_MS) IDLE_WHILE_TYPING_MS else IDLE_RESTING_MS
        if (now - lastUsed >= limit) toPill() else scheduleIdleCheck()
    }

    /** The FlowDot folds into a FlowPill. Tapping the FlowPill opens the FlowDot again. */
    private fun toPill() {
        pillMode = true
        applySize()
        (dot as SphereView).playAppear()
        FlowLog.log("FlowDot folded into a FlowPill")
    }

    /** The FlowPill opens into the FlowDot. Tapping the FlowDot again starts dictation. */
    private fun toDot() {
        pillMode = false
        markUsed()
        applySize()
        (dot as SphereView).playAppear()
        scheduleIdleCheck()
        FlowLog.log("FlowPill opened into the FlowDot")
    }

    private fun onTap() {
        if (cancelling) return
        when (state) {
            St.DOT -> if (pillMode) toDot() else startListening()
            St.ICON, St.RESULT, St.LEARN -> startListening()
            St.LISTEN -> stopAndDeliver()
        }
    }

    // ---------- Dictation ----------

    private fun startListening() {
        root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        (dot as SphereView).resetFace()
        AdaptiveLevel.reset()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Allow the microphone in InfiniFlow first")
            return
        }
        main.removeCallbacks(hideIcon)
        main.removeCallbacks(hideResult)
        synchronized(phrases) { phrases.clear() }
        cleanup.cancel()
        resultText.text = ""
        PanelState.result = ""
        synchronized(failedPhrases) { failedPhrases.clear() }
        pendingSamples = null
        stopping = false
        delivering = false
        session++
        recorder.onPhrase = { bytes -> phraseWorker.execute { transcribePhrase(bytes) } }
        if (!setMicForeground(true)) {
            dropForeground()
            toast("Dictation can't start from here. Open InfiniFlow and try again.")
            return
        }
        if (!recorder.start()) {
            dropForeground()
            toast("The microphone is unavailable right now")
            return
        }
        startedAt = System.currentTimeMillis()
        label.text = "Listening"
        PanelState.label = "Listening"
        timer.text = "0:00"
        PanelState.timer = "0:00"
        applyState(St.LISTEN)
        main.post(levelTick)
    }

    private fun stopAndDeliver() {
        if (delivering) return
        delivering = true
        val mySession = session
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        stopping = true
        main.removeCallbacks(levelTick)
        val samples = recorder.stop()
        setMicForeground(false)
        recorder.onPhrase = null
        val tailFrom = recorder.committedSamples
        label.text = "Working"
        PanelState.label = "Working"
        PanelState.status = "working"; PanelState.stage = 0
        val app = applicationContext
        // Queued after the phrases already being recognised, so order is kept.
        phraseWorker.execute {
            // Wait for any phrase still being retried, so none is left out.
            runCatching { retryWorker.submit { }.get() }
            if (mySession != session) return@execute
            try {
                if (!Recorder.heardSomething(samples)) {
                    main.post { if (mySession == session) finishWith("Heard nothing") }
                    return@execute
                }
                var failedAny = false
                if (tailFrom < samples.size) {
                    val tail = samples.copyOfRange(tailFrom, samples.size)
                    if (Recorder.heardSomething(tail)) {
                        val slot = synchronized(phrases) { phrases.add(""); phrases.size - 1 }
                        val t = runCatching { transcribeWithPatience(tail) }.getOrNull()
                        if (t != null) {
                            synchronized(phrases) { phrases[slot] = t.trim() }
                        } else {
                            synchronized(failedPhrases) { failedPhrases[slot] = tail }
                            failedAny = true
                        }
                    }
                }
                val anyFailed = failedAny || synchronized(failedPhrases) { failedPhrases.isNotEmpty() }
                if (anyFailed) {
                    // The whole dictation is kept as one clip until its text is in.
                    keepSessionClip(samples)
                    // Keep the panel open with Retry and Transcribe later. Nothing is thrown away.
                    pendingSamples = samples
                    main.post { if (mySession == session) { showError(); applyState(St.RESULT) } }
                    return@execute
                }
                finalDeliver(mySession, samples)
            } catch (e: Exception) {
                // Whatever broke, the words are kept: the whole dictation waits as one clip for Retry or later.
                keepSessionClip(samples)
                pendingSamples = samples
                main.post { if (mySession == session) { showError(); applyState(St.RESULT) } }
            }
        }
    }

    /** Runs on the phrase worker: recognise one finished phrase and show the words so far. */
    /** Phrases that failed, by their slot, so they can be retried or sent later. */
    private val failedPhrases = mutableMapOf<Int, FloatArray>()
    /** The one saved clip of the whole dictation, while its text is still waiting for the connection. */
    private var sessionClipId: String? = null

    /** Saves the whole dictation as one clip, so it can be sent later. Replaces any earlier one. */
    private fun keepSessionClip(samples: FloatArray) {
        dropSessionClip()
        val clip = app.infiniflow.dictation.audio.AudioStore.save(applicationContext, samples, pending = true, claim = true)
        sessionClipId = clip.id
    }

    /** Removes the saved dictation once its text is in. */
    private fun dropSessionClip() {
        sessionClipId?.let {
            app.infiniflow.dictation.audio.AudioStore.inFlight.remove(it)
            app.infiniflow.dictation.audio.AudioStore.remove(applicationContext, it)
        }
        sessionClipId = null
    }
    private val retryWorker = Executors.newSingleThreadExecutor()
    private val laterTick = Runnable { retryFailed(fromLater = true) }

    private fun transcribePhrase(bytes: ByteArray) {
        val samples = FloatArray(bytes.size / 2) { i ->
            val lo = bytes[2 * i].toInt() and 0xff
            val hi = bytes[2 * i + 1].toInt()
            ((hi shl 8) or lo).toShort() / 32768f
        }
        if (!Recorder.heardSomething(samples)) return
        // Reserve this phrase's place first, so the order of the words is kept.
        val slot = synchronized(phrases) { phrases.add(""); phrases.size - 1 }
        // One quick try keeps the live text moving. A failure goes to the retry worker,
        // so the phrases after it are not held up.
        val first = runCatching {
            AsrRouter.transcribe(applicationContext, samples, Settings.language, 16000).trim()
        }.getOrNull()
        if (first != null) {
            lastFailure = ""
            recorder.fastCut = false
            PanelState.notice = ""
            fill(slot, first)
        } else {
            recorder.fastCut = true
            main.post { if (state == St.LISTEN) PanelState.notice = "Connection dropped. Retrying..." }
            synchronized(failedPhrases) { failedPhrases[slot] = samples }
            retryWorker.execute { retrySlot(slot, samples) }
        }
    }

    /** Tries a failed phrase again, with the patient retries, and the offline model if it is installed. */
    private fun retrySlot(slot: Int, samples: FloatArray) {
        val text = runCatching { transcribeWithPatience(samples) }.getOrNull()
        if (text != null) {
            lastFailure = ""
            synchronized(failedPhrases) { failedPhrases.remove(slot) }
            fill(slot, text)
        } else {
            main.post { showError() }
        }
    }

    /** Puts a phrase's text in its place, and refreshes the live text. */
    private fun fill(slot: Int, text: String) {
        synchronized(phrases) { if (slot < phrases.size) phrases[slot] = text }
        val all = synchronized(phrases) { phrases.filter { it.isNotBlank() }.joinToString(" ") }
        val preview = Dictation.preview(applicationContext, all)
        main.post {
            if (state == St.LISTEN && !stopping) {
                cleanup.appendLive(preview, accent(), ink(), muted())
                PanelState.result = preview
            }
        }
    }

    /** Shows the error panel: the words are kept, and the user can retry or send them later. */
    private fun showError() {
        // An error stays on screen until the user acts, so no earlier auto-close may hide it.
        main.removeCallbacks(hideResult)
        (dot as SphereView).flash(FACE_ERROR)
        PanelState.notice = ""
        PanelState.status = "error"
        PanelState.error = if (lastFailure.isNotEmpty()) "Couldn't transcribe: $lastFailure. Your words are kept."
            else "Connection dropped. Your words are kept."
        PanelState.packMissing = app.infiniflow.dictation.models.ModelManager.speechPackFor(applicationContext, Settings.languages) == null
    }

    /** Samples of a final piece that failed, kept until the dictation can be delivered. */
    private var pendingSamples: FloatArray? = null

    /** Retries every failed phrase, then delivers the dictation if nothing is left failing. */
    private fun retryFailed(fromLater: Boolean) {
        val pending = synchronized(failedPhrases) { failedPhrases.toMap() }
        val session0 = session
        retryWorker.execute {
            for ((slot, samples) in pending) retrySlot(slot, samples)
            main.post {
                if (session0 != session) return@post
                if (synchronized(failedPhrases) { failedPhrases.isEmpty() }) {
                    resumeDelivery()
                } else if (fromLater) {
                    main.postDelayed(laterTick, 15_000L)
                }
            }
        }
    }

    /** Delivers a dictation that was held back by a failure, once every phrase is in. */
    private fun resumeDelivery() {
        val samples = pendingSamples ?: return
        pendingSamples = null
        dropSessionClip()
        PanelState.error = ""
        PanelState.status = "working"; PanelState.stage = 0
        phraseWorker.execute { finalDeliver(session, samples) }
    }

    /** Puts the phrases together and delivers them. Runs on the phrase worker. */
    private fun finalDeliver(mySession: Int, samples: FloatArray) {
        val app = applicationContext
        val raw = synchronized(phrases) { phrases.filter { it.isNotBlank() }.joinToString(" ") }
        if (raw.isBlank()) {
            main.post { if (mySession == session) finishWith("Heard nothing") }
            return
        }
        // The whole recording, as one clip, when saving is on.
        val kept = if (Settings.keepAudio && Features.enabled("saved_audio")) {
            AudioStore.save(applicationContext, samples, pending = false)
        } else null
        val result = Dictation.finish(app, raw, samples, Dictation.styleFor(InsertAccessibilityService.focusedPackage), kept?.id) { done ->
            main.post { PanelState.stage = done }
        }
        main.post { if (mySession == session) deliver(result.raw, result.cleaned) }
    }

    /**
     * A weak or dropping connection must not lose the speaker's words. The phrase is kept and tried again,
     * in order, with longer waits between tries. Every try sends the full-quality audio.
     * If the internet stays down and the offline model is installed, the offline model is used for that phrase.
     */
    private fun transcribeWithPatience(samples: FloatArray): String {
        val ctx = applicationContext
        // AsrRouter already makes its own tries and falls back to the on-device model, so one call is enough here.
        val waits = longArrayOf(0L)
        var last: Exception? = null
        for ((attempt, wait) in waits.withIndex()) {
            if (wait > 0L) Thread.sleep(wait)
            // Full quality, with the header matching the samples. A lower rate in the header plays
            // the audio back too fast, so the speech model hears a garbled or empty clip.
            try {
                return AsrRouter.transcribe(ctx, samples, Settings.language, 16000).trim()
            } catch (e: java.io.IOException) {
                last = e
                lastFailure = describeFailure(e)
                // The offline model has no connection to wait for, so retrying it makes no sense.
                if (Settings.engine == "offline") break
            } catch (e: Exception) {
                // Not a network problem: say what it was instead of calling it a dropped connection.
                lastFailure = describeFailure(e)
                throw e
            }
        }
        throw last ?: java.io.IOException("Connection is unavailable")
    }

    /** The reason the last transcription failed, shown on the error panel instead of a guess. */
    @Volatile private var lastFailure: String = ""

    private fun describeFailure(e: Exception): String {
        val text = (e.message ?: e.javaClass.simpleName).replace('\n', ' ').trim().take(120)
        android.util.Log.w("FlowDot", "Transcription failed", e)
        return text
    }

    /** Morphs to the final text in the dot first, then pastes it, so the change is seen before it lands. */
    private fun deliver(raw: String, cleaned: String) {
        PanelState.stage = 5
        if (cleaned.isBlank()) {
            finishWith("Nothing to insert")
            return
        }
        (dot as SphereView).flash(FACE_SUCCESS)
        val took = showResult(cleaned)
        if (Settings.readBack) app.infiniflow.dictation.tts.Speaker.speak(applicationContext, cleaned)
        main.postDelayed({ insertWithRetry(cleaned, 1) }, took)
    }

    /**
     * Writes the dictation into the focused field. A focus that is briefly unreported can clear within a moment,
     * so a failed attempt is tried again a few times before the text is copied instead.
     */
    private fun insertWithRetry(cleaned: String, attempt: Int) {
        if (InsertAccessibilityService.insert("$cleaned ")) return
        if (attempt < 4) {
            FlowLog.log("insert: attempt $attempt failed, retrying")
            main.postDelayed({ insertWithRetry(cleaned, attempt + 1) }, 350L)
            return
        }
        FlowLog.log("insert: gave up after $attempt attempts, copied to clipboard")
        copyToClipboard(cleaned)
        toast("Copied. Paste it into the box.")
    }

    private fun showResult(cleaned: String): Long {
        applyState(St.RESULT)
        main.removeCallbacks(hideResult)
        val took = cleanup.playFrom(cleaned, accent(), ink(), muted(), leadMs = 150L)
        PanelState.result = cleaned
        main.postDelayed(hideResult, 4000L + took)
        return took
    }

    private fun finishWith(msg: String) {
        root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        cleanup.cancel()
        resultText.text = msg
        PanelState.result = msg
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

    /** True while the hide timer is waiting. Later "hide" events must not restart it, or it never fires. */
    private var leavePending = false

    /** Runs after focus has left the text fields for [LEAVE_MS]. Stops the service unless the user is busy. */
    private val leaveStop: Runnable = Runnable {
        leavePending = false
        if (Settings.dotAlways) return@Runnable
        if (state == St.LISTEN || state == St.RESULT || state == St.LEARN) {
            leavePending = true
            main.postDelayed(leaveStop, 2000L) // never hide during a dictation or while a result or question is shown
        } else {
            // The dot implodes into a point, then the service stops. A field taking focus again cancels it.
            (dot as SphereView).playDisappear {
                // Only the dot hides. The service stays alive, so showing it again needs no background start.
                setDotTouchable(false)
                root.visibility = View.INVISIBLE
                dotHidden = true
                Settings.dotStatus = "Waiting for a text field"
            }
        }
    }

    /**
     * Brings the dot back with its appear animation if it is hidden. Used when "Always show" is switched on.
     * Does nothing if the dot is already showing.
     */
    private fun revealDot() {
        if (dismissing) return
        main.removeCallbacks(leaveStop)
        leavePending = false
        if (!dotHidden && !(dot as SphereView).isLeaving()) return
        root.animate().cancel()
        root.alpha = 1f
        setDotTouchable(true)
        root.visibility = View.VISIBLE
        dotHidden = false
        (dot as SphereView).playAppear()
        Settings.dotStatus = "Running"
    }

    /**
     * Switches FlowDot off. If the dot is on screen it shrinks away with its disappear animation, then the
     * service stops. Otherwise the service stops at once.
     */
    private fun dismissThenStop() {
        FlowLog.log("dismissThenStop state=$state hidden=$dotHidden")
        if (dismissing) return
        dismissing = true
        main.removeCallbacks(leaveStop)
        leavePending = false
        // Safety net: if the animation never reports its end, the service still stops.
        main.postDelayed({ if (dismissing) stopSelf() }, 1500L)
        if (state == St.DOT && !dotHidden && !(dot as SphereView).isLeaving()) {
            (dot as SphereView).playDisappear { stopSelf() }
        } else {
            stopSelf()
        }
    }

    /**
     * Makes the dot visible, touchable and on screen again. Used on every start and every focus event while
     * the dot is enabled, so a stuck state from an earlier animation or hide cannot keep it away.
     */
    private fun wake() {
        dismissing = false
        main.removeCallbacks(leaveStop)
        leavePending = false
        root.animate().cancel()
        root.alpha = 1f
        root.visibility = View.VISIBLE
        setDotTouchable(true)
        // Keep the window on the screen. A window that was dragged or rotated off the edge comes back.
        val m = resources.displayMetrics
        params.x = params.x.coerceIn(0, maxOf(0, m.widthPixels - params.width))
        params.y = params.y.coerceIn(0, maxOf(0, m.heightPixels - params.height))
        runCatching { wm.updateViewLayout(root, params) }
        if (dotHidden || (dot as SphereView).isLeaving()) {
            dotHidden = false
            (dot as SphereView).playAppear()
        }
        Settings.dotStatus = "Running"
    }

    private fun onFieldFocus(editable: Boolean) {
        FlowLog.log("onFieldFocus editable=$editable state=$state hidden=$dotHidden dismissing=$dismissing attached=${root.isAttachedToWindow}")
        if (!Settings.dotEnabled) return
        // The dot is enabled, so any earlier "switch off" is over. A stuck flag here would hide the dot for good.
        if (dismissing) wake()
        if (editable) {
            ensureWindow()
            main.removeCallbacks(leaveStop)
            leavePending = false
            root.animate().cancel()
            root.alpha = 1f
            setDotTouchable(true)
            root.visibility = View.VISIBLE
            // A new field gets the FlowDot, even if the last one left it as a FlowPill.
            pillMode = false
            // A dot that is imploding springs back in.
            if (dotHidden || (dot as SphereView).isLeaving()) {
                dotHidden = false
                (dot as SphereView).playAppear()
                Settings.dotStatus = "Running"
            }
            if (state != St.LISTEN && state != St.RESULT && state != St.LEARN) {
                main.removeCallbacks(hideIcon)
                applyState(St.DOT)
            }
            return
        }
        if (!Settings.dotAlways && !leavePending && !dotHidden) {
            leavePending = true
            main.postDelayed(leaveStop, LEAVE_MS)
        }
    }

    // ---------- Foreground notification ----------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            // Android keeps the importance of a channel once it exists, so the old, louder channel is removed.
            nm.deleteNotificationChannel(OLD_CHANNEL_ID)
            val ch = NotificationChannel(CHANNEL_ID, "FlowDot", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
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
            .setSmallIcon(R.drawable.ic_notification_flow)
            .setContentTitle("FlowDot")
            .setContentText(text)
            .setPriority(Notification.PRIORITY_MIN)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Close FlowDot", closeIntent
                ).build()
            )
            .build()
    }

    /**
     * Makes the service a foreground service while the microphone is open. Returns false if Android refuses.
     * The microphone type is declared only while listening. Android shows its mic indicator for a service that holds it.
     */
    private fun setMicForeground(on: Boolean): Boolean {
        return try {
            foreground(buildNotification(if (on) "Listening" else "Dictating"), micOn = on)
            true
        } catch (e: Exception) {
            FlowLog.log("foreground refused: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /**
     * Leaves the foreground state, which removes the notification. Called when the dot returns to rest, so the
     * notification is shown only while dictating. The service keeps running as an ordinary service.
     */
    private fun dropForeground() {
        if (!isForeground) return
        isForeground = false
        runCatching { stopForeground(Service.STOP_FOREGROUND_REMOVE) }
    }

    /**
     * Puts the service in the foreground with a type Android 14 accepts.
     * The dot is "specialUse" while idle, which needs no microphone permission. Listening adds the microphone type.
     * Android 14 refuses a service with no type, so "none" is never passed on SDK 34 and up.
     */
    private fun foreground(n: Notification, micOn: Boolean) {
        if (Build.VERSION.SDK_INT >= 34) {
            if (micOn) {
                try {
                    startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                    isForeground = true
                    return
                } catch (e: Exception) {
                    android.util.Log.w("FlowDot", "Microphone type refused, keeping the dot up", e)
                }
            }
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, 0)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
        isForeground = true
    }

    companion object {
        const val ACTION_STOP = "app.infiniflow.dictation.STOP_FLOWDOT"
        const val EXTRA_MANUAL = "manual"
        /** How long FlowDot stays after focus leaves a text field. */
        private const val LEAVE_MS = 2500L
        private const val CHANNEL_ID = "infiniflow_flowdot_quiet"
        private const val OLD_CHANNEL_ID = "infiniflow_flowdot"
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
        private val uiHandler by lazy { Handler(Looper.getMainLooper()) }

        /** Called from the accessibility service after the user edits a dictation. Asks rather than saving. */
        fun offerCorrections(pairs: List<Pair<String, String>>) {
            if (pairs.isEmpty()) return
            instance?.let { s -> uiHandler.post { s.enqueueLearn(pairs) } }
        }

        /**
         * Called by the accessibility service when focus moves into a text field (editable = true)
         * or out of one. Starts FlowDot when a field takes the cursor and it is not running yet.
         */
        fun fieldFocus(ctx: Context, editable: Boolean) {
            try {
                fieldFocusUnsafe(ctx, editable)
            } catch (e: Throwable) {
                // Never let a failure here reach the accessibility service: Android reports it as malfunctioning.
                runCatching { FlowLog.log("fieldFocus failed: ${e.javaClass.simpleName}: ${e.message} at ${e.stackTrace.firstOrNull()}") }
            }
        }

        private fun fieldFocusUnsafe(ctx: Context, editable: Boolean) {
            FlowLog.log("fieldFocus editable=$editable enabled=${Settings.dotEnabled} running=${instance != null} usable=${instance?.isUsable()} overlay=${Permissions.overlay(ctx)}")
            if (!Settings.dotEnabled) {
                if (instance != null) stop(ctx)
                return
            }
            val svc = instance
            if (svc != null && !svc.isUsable()) {
                // The service is running but its window has come off. Put the window back on the running service.
                // Stopping and starting again here raced with the old service's teardown, and could leave FlowDot with no service.
                FlowLog.log("window missing, adding it back")
                svc.main.post {
                    svc.ensureWindow()
                    if (svc.root.isAttachedToWindow) svc.onFieldFocus(editable)
                    else FlowLog.log("window could not be added back")
                }
                return
            }
            val live = instance
            if (live == null) {
                if (editable && !Permissions.overlay(ctx)) {
                    Settings.dotStatus = "Needs \"Display over other apps\" permission"
                    return
                }
                if ((editable || Settings.dotAlways) && Permissions.overlay(ctx)) {
                    FlowLog.log("starting FlowDot from the accessibility side")
                    runCatching { start(ctx, manual = false) }
                        .onSuccess { FlowLog.log("start accepted") }
                        .onFailure {
                            FlowLog.log("start refused: ${it.javaClass.simpleName}: ${it.message}")
                            Settings.dotStatus = "Failed to start: ${it.javaClass.simpleName}: ${it.message}"
                        }
                }
                return
            }
            live.main.post { live.onFieldFocus(editable) }
        }

        /** Re-reads size, opacity and colour after a settings change. Does nothing if the dot is off. */
        fun refresh() {
            val svc = instance ?: return
            svc.main.post {
                svc.applyLook()
                if (svc.state == St.DOT) svc.applySize()
            }
        }

        /**
         * [manual] is true when the user switched FlowDot on, or "Always show" is on; otherwise it follows the text fields.
         * Needs only the overlay permission. Starting it again while it runs just updates the running service.
         * This is the start that Android allows from the accessibility service. The service removes its notification
         * again straight away (see onStartCommand), so the dot rests without one.
         */
        fun start(ctx: Context, manual: Boolean = false) {
            if (!Permissions.overlay(ctx)) return
            ctx.startForegroundService(Intent(ctx, FlowDotService::class.java).putExtra(EXTRA_MANUAL, manual))
        }

        /** Called when "Always show" changes. Turning it off lets the dot follow the text fields again. */
        fun modeChanged() {
            val svc = instance ?: return
            svc.main.post {
                if (Settings.dotAlways) {
                    svc.revealDot()
                } else if (svc.state == St.DOT) {
                    svc.main.removeCallbacks(svc.leaveStop)
                    svc.leavePending = true
                    svc.main.postDelayed(svc.leaveStop, LEAVE_MS)
                }
            }
        }

        /** The user typed in a text field. Typing shortens the idle time before a FlowDot folds into a FlowPill. */
        fun typed() {
            val svc = instance ?: return
            svc.main.post { svc.lastTyped = android.os.SystemClock.uptimeMillis() }
        }

        /** True while the service runs, even when the dot is hidden between text fields. */
        fun isRunning(): Boolean = instance != null

        /** Switches FlowDot off. A visible dot disappears with its animation first. */
        fun stop(ctx: Context) {
            val svc = instance
            if (svc != null) {
                svc.main.post { svc.dismissThenStop() }
            } else {
                ctx.stopService(Intent(ctx, FlowDotService::class.java))
            }
        }
    }
}
