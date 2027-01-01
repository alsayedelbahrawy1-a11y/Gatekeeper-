package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class GatekeeperService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var tickerRunning = false
    private var inTicker = false
    private var lastBlockedPkg: String? = null
    private var lastKickTime: Long = 0L
    private var pendingKickRunnable: Runnable? = null
    private var pendingKickPkg: String? = null
    private val suppressKickUntilMs = HashMap<String, Long>()
    private var cachedImePkgs: Set<String> = emptySet()
    private var imeCacheAtMs: Long = 0L

    private var ambientKey: String = SessionSound.OFF
    private var ambientCustomUri: String = ""
    private var ambientVolume: Float = 0.6f
    private var lastSoundSessionId: String = ""
    private var countdownShown = false
    private var countdownPaused = false
    private var countdownText: String = ""

    private var warningOverlay: View? = null
    private var warningPillTv: TextView? = null
    private var warningPillContainerRef: View? = null
    private var warningVignetteRef: EdgeVignetteView? = null
    private var warningPkg: String = ""
    private var lastWarningSec: Int = -1

    private class EdgeVignetteView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastW = -1
        private var lastH = -1

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            if (w != lastW || h != lastH) {
                lastW = w
                lastH = h
                val radius = maxOf(w, h) * 0.68f
                paint.shader = RadialGradient(
                    w * 0.5f, h * 0.5f, radius,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb(30, 11, 13, 10),
                        Color.argb(128, 11, 13, 10)
                    ),
                    floatArrayOf(0.46f, 0.78f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (inTicker) return@OnSharedPreferenceChangeListener
        if (key == null ||
            // expiry_set_ و expiry_min_ بيبدأوا بـ expiry_ كمان، فبنستثنيهم عشان
            // التصريح الواحد ميعملش ٣ إعادات جدولة.
            (key.startsWith("expiry_") && !key.startsWith("expiry_set_") && !key.startsWith("expiry_min_")) ||
            key == "session_end_at" ||
            key == "session_paused_left" ||
            key == "session_is_flow" ||
            key == "session_start_at" ||
            key == "session_paused_elapsed" ||
            key == "session_minutes" ||
            key == "session_sound" ||
            key == "sound_volume" ||
            key == "sound_custom_uri" ||
            key == "dnd_sync_enabled" ||
            key == "alerted_session_end_at" ||
            key == "alerted_break_end_at" ||
            key == "break_end_at" ||
            key == "break_minutes" ||
            key == "break_is_long" ||
            key == "blocked_packages"
        ) {
            rescheduleTicker()
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            inTicker = true
            try {
                val now = System.currentTimeMillis()
                val blocked = Prefs.getBlockedPackages(this@GatekeeperService)
                val screenOn = isScreenInteractive()
                var hasActiveUnlock = false
                var minLeftMs = Long.MAX_VALUE
                var warningCandidatePkg: String? = null
                var warningCandidateLeftMs = Long.MAX_VALUE

                for (pkg in blocked) {
                    val exp = Prefs.getExpiry(this@GatekeeperService, pkg)
                    if (exp <= 0L) continue

                    if (now < exp) {
                        hasActiveUnlock = true
                        val left = exp - now
                        if (left < minLeftMs) minLeftMs = left
                        if (left <= EXIT_WARNING_WINDOW_MS && screenOn && isAppVisible(pkg) && left < warningCandidateLeftMs) {
                            warningCandidatePkg = pkg
                            warningCandidateLeftMs = left
                        }
                    } else {
                        if (warningPkg == pkg) dismissExitWarning()
                        Prefs.clearExpiry(this@GatekeeperService, pkg)
                        if (screenOn && isAppVisible(pkg)) {
                            forceExitToHome(pkg)
                        }
                    }
                }

                if (warningCandidatePkg != null) {
                    val secsLeft = ((warningCandidateLeftMs + 999L) / 1000L).toInt().coerceIn(1, 10)
                    showOrUpdateExitWarning(warningCandidatePkg, secsLeft)
                } else {
                    dismissExitWarning()
                }

                SessionEndDispatch.alertIfDue(this@GatekeeperService)
                SessionEndDispatch.alertBreakIfDue(this@GatekeeperService)

                syncSessionState()

                if (hasActiveUnlock) {
                    tickerRunning = true
                    val nextPoll = if (minLeftMs <= EXIT_WARNING_WINDOW_MS + 1000L) 500L else 1000L
                    handler.postDelayed(this, nextPoll)
                } else if (Prefs.isFlowActive(this@GatekeeperService)) {
                    tickerRunning = true
                    handler.postDelayed(this, 60_000L)
                } else if (Prefs.isSessionActive(this@GatekeeperService)) {
                    val left = Prefs.getSessionEnd(this@GatekeeperService) - System.currentTimeMillis()
                    val delay = if (left in 1L..59_999L) left else 60_000L
                    tickerRunning = true
                    handler.postDelayed(this, delay)
                } else if (Prefs.isBreakActive(this@GatekeeperService)) {
                    val left = Prefs.getBreakEnd(this@GatekeeperService) - System.currentTimeMillis()
                    val delay = if (left > 0L) left else 1000L
                    tickerRunning = true
                    handler.postDelayed(this, delay)
                } else if (Prefs.sessionAlertWatch(this@GatekeeperService)) {
                    val sEnd = Prefs.getSessionEnd(this@GatekeeperService)
                    val bEnd = Prefs.getBreakEnd(this@GatekeeperService)
                    val nextTarget = listOf(sEnd, bEnd).filter { it > now }.minOrNull()
                    val delay = if (nextTarget != null) (nextTarget - now) else 1000L
                    tickerRunning = true
                    handler.postDelayed(this, delay)
                } else {
                    tickerRunning = false
                }
            } finally {
                inTicker = false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefListener)
        syncSessionState()
        rescheduleTicker()
    }

    fun ensureTickerRunning() {
        rescheduleTicker()
    }

    fun cancelPendingKick(pkg: String? = null) {
        if (pkg == null || pendingKickPkg == pkg) {
            pendingKickRunnable?.let { handler.removeCallbacks(it) }
            pendingKickRunnable = null
            pendingKickPkg = null
        }
    }

    fun grantLaunchGrace(pkg: String, durationMs: Long = LAUNCH_GRACE_MS) {
        if (pkg.isBlank()) return
        cancelPendingKick(pkg)
        suppressKickUntilMs[pkg] = SystemClock.elapsedRealtime() + durationMs
        if (lastBlockedPkg == pkg) {
            lastBlockedPkg = null
            lastKickTime = 0L
        }
    }

    private fun rescheduleTicker() {
        handler.removeCallbacks(tickerRunnable)
        tickerRunning = false
        handler.removeCallbacks(syncRunnable)
        handler.post(syncRunnable)
        val now = System.currentTimeMillis()
        val anyActive = Prefs.getBlockedPackages(this).any { Prefs.getExpiry(this, it) > now }
        if (anyActive || Prefs.sessionAlertWatch(this) || Prefs.isFlowActive(this)) {
            tickerRunning = true
            handler.post(tickerRunnable)
        }
    }

    private val syncRunnable = Runnable { syncSessionState() }

    private fun syncAmbientSound(running: Boolean, wantKey: String, wantCustomUri: String) {
        val wantVol = Prefs.soundVolume(this)
        if (wantVol != ambientVolume) {
            ambientVolume = wantVol
            SessionSound.setTargetVolume(wantVol)
        }
        val curSid = if (running) Prefs.sessionId(this) else ""
        if (!running || wantKey == SessionSound.OFF) {
            if (ambientKey != SessionSound.OFF) {
                SessionSound.stop(immediate = false)
            }
            ambientKey = SessionSound.OFF
            ambientCustomUri = ""
            lastSoundSessionId = ""
            return
        }
        val sessionChanged = curSid.isNotBlank() && curSid != lastSoundSessionId
        val changed = wantKey != ambientKey || wantCustomUri != ambientCustomUri
        val needsErrorRecovery = !SessionSound.isActiveFor(wantKey, wantCustomUri) && SessionSound.wasLostByError()
        if (changed || sessionChanged || needsErrorRecovery) {
            SessionSound.start(this, wantKey)
            ambientKey = wantKey
            ambientCustomUri = wantCustomUri
            lastSoundSessionId = curSid
        }
    }

    private fun syncSessionState() {
        val flowRunning = Prefs.isFlowActive(this) && !Prefs.isBreakActive(this)
        val flowPaused = Prefs.isFlowPaused(this)
        val running = (Prefs.isSessionActive(this) || flowRunning) && !Prefs.isBreakActive(this)
        val paused = Prefs.isSessionPaused(this) || flowPaused

        // جلسة Flow: إشعار تصاعدي هادي (Pause أثناء التشغيل، Resume/Finish عند الإيقاف).
        if (flowRunning || flowPaused) {
            val elapsed = Prefs.flowElapsedMs(this)
            val flowText = if (flowPaused) "flow:${elapsed / 1000L}:p" else "flow:${elapsed / 60_000L}"
            DndSync.sync(this, shouldBeActive = flowRunning)
            val wantKeyFlow = if (flowRunning) Prefs.sessionSound(this) else SessionSound.OFF
            val wantCustomFlow = if (wantKeyFlow == SessionSound.CUSTOM) Prefs.soundCustomUri(this) else ""
            syncAmbientSound(flowRunning, wantKeyFlow, wantCustomFlow)
            if (!countdownShown || countdownPaused != flowPaused || flowText != countdownText) {
                SessionCountdownNotifier.updateFlow(this, elapsed, paused = flowPaused)
                countdownShown = true
                countdownPaused = flowPaused
                countdownText = flowText
            }
            return
        }

        // عدم الإزعاج التلقائي: يشتغل فقط والجلسة نشطة ومش متوقفة ومش في استراحة.
        DndSync.sync(this, shouldBeActive = running)

        val wantKey = if (running) Prefs.sessionSound(this) else SessionSound.OFF
        val wantCustomUri = if (wantKey == SessionSound.CUSTOM) Prefs.soundCustomUri(this) else ""
        syncAmbientSound(running, wantKey, wantCustomUri)

        val total = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        if (running) {
            SessionEndNotifier.cancelBreakEnd(this)
            val left = Prefs.sessionLeftMs(this)
            val text = SessionCountdownNotifier.leftText(left)
            if (!countdownShown || countdownPaused || text != countdownText) {
                SessionCountdownNotifier.update(this, total, left, paused = false)
                countdownShown = true
                countdownPaused = false
                countdownText = text
            }
        } else if (paused) {
            val left = Prefs.pausedLeftMs(this)
            val text = SessionCountdownNotifier.pausedText(left)
            if (!countdownShown || !countdownPaused || text != countdownText) {
                SessionCountdownNotifier.update(this, total, left, paused = true)
                countdownShown = true
                countdownPaused = true
                countdownText = text
            }
        } else if (countdownShown) {
            SessionCountdownNotifier.cancel(this)
            countdownShown = false
            countdownPaused = false
            countdownText = ""
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "com.samsung.android.app.cocktailbarservice") return
        if (isKeyboardPackage(pkg)) return

        val blocked = Prefs.getBlockedPackages(this)
        if (!blocked.contains(pkg)) return

        if (Prefs.isUnlocked(this, pkg)) {
            cancelPendingKick(pkg)
            rescheduleTicker()
            return
        }

        if (BlockActivity.isForegroundOrLaunching(pkg)) return

        val nowMono = SystemClock.elapsedRealtime()
        val supUntil = suppressKickUntilMs[pkg] ?: 0L
        if (nowMono < supUntil) return

        if (pendingKickPkg == pkg && pendingKickRunnable != null) return
        if (pkg == lastBlockedPkg && nowMono - lastKickTime < KICK_COOLDOWN_MS) return
        lastBlockedPkg = pkg
        lastKickTime = nowMono

        kickAndPrompt(pkg)
    }

    private fun isKeyboardPackage(pkg: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (imeCacheAtMs == 0L || now - imeCacheAtMs > 60_000L) {
            cachedImePkgs = try {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.enabledInputMethodList.mapTo(HashSet()) { it.packageName }
            } catch (_: Exception) {
                emptySet()
            }
            imeCacheAtMs = now
        }
        return cachedImePkgs.contains(pkg)
    }

    private fun isScreenInteractive(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            pm.isInteractive
        } catch (_: Exception) {
            true
        }
    }

    private fun recycleNode(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try {
                @Suppress("DEPRECATION")
                node.recycle()
            } catch (_: Exception) {
            }
        }
    }

    private fun isAppVisible(targetPkg: String): Boolean {
        try {
            for (w in windows) {
                if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    val root = w.root
                    if (root != null) {
                        try {
                            if (root.packageName?.toString() == targetPkg) return true
                        } finally {
                            recycleNode(root)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        val activeRoot = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return false
        return try {
            activeRoot.packageName?.toString() == targetPkg
        } finally {
            recycleNode(activeRoot)
        }
    }

    private fun statusBarHeightPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else Ui.dp(this, 28)
    }

    private fun showOrUpdateExitWarning(pkg: String, secondsLeft: Int) {
        val secs = secondsLeft.coerceIn(1, 10)
        if (warningOverlay != null && warningPkg == pkg) {
            if (secs != lastWarningSec) {
                lastWarningSec = secs
                warningPillTv?.text = "Locking in ${secs}s..."
                val targetAlpha = (0.40f + (10 - secs) * 0.06f).coerceIn(0.40f, 0.96f)
                warningVignetteRef?.animate()
                    ?.alpha(targetAlpha)
                    ?.setDuration(260L)
                    ?.setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                    ?.start()
            }
            return
        }

        dismissExitWarning()
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        try {
            Ui.initFonts(this)
            val root = FrameLayout(this).apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            val vignette = EdgeVignetteView(this).apply {
                alpha = 0f
            }
            root.addView(
                vignette,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val borderPx = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)
            val pillTv = TextView(this).apply {
                text = "Locking in ${secs}s..."
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                setTextColor(Color.parseColor("#F3EFE2"))
                fontFeatureSettings = "tnum"
                Ui.noBreak(this)
            }
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(
                    Color.parseColor("#EB191D16"),
                    Ui.dpf(this@GatekeeperService, 99f),
                    Color.parseColor("#66E0877D"),
                    borderPx
                )
                setPadding(
                    Ui.dp(this@GatekeeperService, 15),
                    Ui.dp(this@GatekeeperService, 8),
                    Ui.dp(this@GatekeeperService, 15),
                    Ui.dp(this@GatekeeperService, 8)
                )
                addView(
                    View(this@GatekeeperService).apply {
                        background = Ui.roundRect(Color.parseColor("#E0877D"), Ui.dpf(this@GatekeeperService, 4f))
                    },
                    LinearLayout.LayoutParams(Ui.dp(this@GatekeeperService, 7), Ui.dp(this@GatekeeperService, 7)).apply {
                        marginEnd = Ui.dp(this@GatekeeperService, 8)
                    }
                )
                addView(pillTv)
                alpha = 0f
                translationY = -Ui.dpf(this@GatekeeperService, 12f)
            }
            root.addView(
                pill,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply {
                    topMargin = statusBarHeightPx() + Ui.dp(this@GatekeeperService, 10)
                }
            )

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            wm.addView(root, lp)
            warningOverlay = root
            warningPillTv = pillTv
            warningPillContainerRef = pill
            warningVignetteRef = vignette
            warningPkg = pkg
            lastWarningSec = secs

            vignette.animate()
                .alpha((0.40f + (10 - secs) * 0.06f).coerceIn(0.40f, 0.96f))
                .setDuration(240L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            pill.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(240L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
        } catch (_: Throwable) {
            warningOverlay = null
            warningPillTv = null
            warningPillContainerRef = null
            warningVignetteRef = null
            warningPkg = ""
            lastWarningSec = -1
        }
    }

    private fun dismissExitWarning() {
        val view = warningOverlay
        val vignette = warningVignetteRef
        val pill = warningPillContainerRef
        warningOverlay = null
        warningPillTv = null
        warningPillContainerRef = null
        warningVignetteRef = null
        warningPkg = ""
        lastWarningSec = -1
        vignette?.animate()?.cancel()
        pill?.animate()?.cancel()
        if (view != null) {
            try {
                // بنلغي أنيميشن الشفافية قبل الإزالة عشان ميفضلش شغّال على فيو متشالة.
                view.animate().cancel()
                val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.removeView(view)
            } catch (_: Throwable) {
            }
        }
    }

    private fun forceExitToHome(pkg: String) {
        suppressKickUntilMs[pkg] = SystemClock.elapsedRealtime() + LAUNCH_GRACE_MS
        dismissExitWarning()
        if (!isScreenInteractive()) return
        val label = try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }

        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(this, "Time\u2019s up in $label", Toast.LENGTH_LONG).show()

        handler.postDelayed({
            if (isScreenInteractive() && isAppVisible(pkg)) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    startActivity(home)
                } catch (_: Throwable) {
                }
            }
        }, 350L)
    }

    private fun kickAndPrompt(pkg: String) {
        cancelPendingKick(null)
        Prefs.noteBlock(this)
        val appCtx = applicationContext
        val label = Ui.safeAppLabel(this, pkg)
        Thread {
            HistoryStore.recordBlockEvent(appCtx, pkg, label)
        }.start()

        if (!BlockActivity.isAnyForeground() && isAppVisible(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
        val task = object : Runnable {
            override fun run() {
                if (pendingKickRunnable !== this) return
                pendingKickRunnable = null
                pendingKickPkg = null
                if (!isScreenInteractive()) return
                if (!Prefs.getBlockedPackages(this@GatekeeperService).contains(pkg)) return
                if (Prefs.isUnlocked(this@GatekeeperService, pkg)) return
                if (BlockActivity.isForegroundOrLaunching(pkg)) return
                showBlockActivity(pkg)
            }
        }
        pendingKickPkg = pkg
        pendingKickRunnable = task
        handler.postDelayed(task, 300L)
    }

    private fun showBlockActivity(pkg: String) {
        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
        }

        var launchError: Exception? = null

        try {
            startActivity(intent)
            return
        } catch (e: Exception) {
            launchError = e
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                pending.send(this, 0, null, null, null, null, options.toBundle())
                return
            } catch (e: Exception) {
                launchError = e
            }
        }

        Toast.makeText(
            this,
            "Could not open block screen: ${launchError?.message ?: "Unknown error"}",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        dismissExitWarning()
        cancelPendingKick(null)
        handler.removeCallbacksAndMessages(null)
        inTicker = false
        tickerRunning = false
        try {
            getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (_: Exception) {
        }
        DndSync.restoreIfNeeded(this)
        SessionSound.stop(immediate = true)
        ambientKey = SessionSound.OFF
        ambientCustomUri = ""
        lastSoundSessionId = ""
        SessionCountdownNotifier.cancel(this)
        countdownShown = false
        countdownPaused = false
        countdownText = ""
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val EXIT_WARNING_WINDOW_MS = 10_500L
        private const val KICK_COOLDOWN_MS = 1_600L
        private const val LAUNCH_GRACE_MS = 1_500L

        @Volatile
        var instance: GatekeeperService? = null
    }
}
