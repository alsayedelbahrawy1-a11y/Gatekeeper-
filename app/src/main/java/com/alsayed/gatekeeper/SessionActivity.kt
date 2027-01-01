package com.alsayed.gatekeeper

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SessionActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    private var countdownTv: TextView? = null
    private var subtitleTv: TextView? = null
    private var sessionLengthSubtitleRef: TextView? = null
    private var pauseIconRef: VectorIconView? = null
    private var sessionMarkRef: MeridianMarkView? = null
    private var barFill: View? = null
    private var barTotalWidthPx = 0
    private var breakOverlay: BreakView? = null
    private var breakFinishedUiShown = false
    private var sceneView: SessionSceneView? = null
    private var permissionsDialog: Dialog? = null
    private var pendingPermissionsRecap = false

    // ضغطة مطوّلة 5 ثوانٍ على زر End early.
    private var holdEndActive = false
    private var holdEndStartElapsed = 0L
    private var holdEndFillRef: View? = null
    private var holdEndLabelRef: TextView? = null
    private var holdEndBtnRef: FrameLayout? = null
    private var holdEndDefaultLabel: String = "Hold to end"
    private var holdEndDurationMs: Long = HOLD_TO_END_MS

    private val chromeViews = mutableListOf<View>()
    private var focusMode = false
    private var controlsHidden = false
    private var holdTouchActive = false
    private var contentRoot: View? = null
    private var donePromptVisible = false
    private var flowSceneRef: FlowSceneView? = null
    private var flowStyleChipRef: View? = null
    private var holdEndAction: (() -> Unit)? = null

    private val autoHideRunnable = Runnable {
        if (!isFinishing && !isDestroyed && !holdTouchActive && !isSessionCurrentlyPaused()) {
            setChromeVisible(visible = false, animate = true)
        }
    }

    private fun isSessionCurrentlyPaused(): Boolean =
        Prefs.isSessionPaused(this) || Prefs.isFlowPaused(this)

    private fun scheduleAutoHide() {
        handler.removeCallbacks(autoHideRunnable)
        if (isSessionCurrentlyPaused() || holdTouchActive) return
        handler.postDelayed(autoHideRunnable, AUTO_HIDE_MS)
    }

    private fun setChromeVisible(visible: Boolean, animate: Boolean) {
        controlsHidden = !visible
        focusMode = !visible
        val dyPx = Ui.dpf(this, 10f)
        chromeViews.forEachIndexed { idx, view ->
            view.animate().cancel()
            val shiftY = if (idx == 0) -dyPx else dyPx
            if (!animate) {
                view.alpha = if (visible) 1f else 0f
                view.translationY = if (visible) 0f else shiftY
                view.visibility = if (visible) View.VISIBLE else View.INVISIBLE
            } else if (visible) {
                if (view.visibility != View.VISIBLE) {
                    view.alpha = 0f
                    view.translationY = shiftY
                    view.visibility = View.VISIBLE
                }
                view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(280L)
                    .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                    .start()
            } else {
                view.animate()
                    .alpha(0f)
                    .translationY(shiftY)
                    .setDuration(440L)
                    .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                    .withEndAction {
                        if (controlsHidden) view.visibility = View.INVISIBLE
                    }
                    .start()
            }
        }
    }

    private fun toggleSessionChrome() {
        if (isSessionCurrentlyPaused() || controlsHidden) {
            setChromeVisible(visible = true, animate = true)
            scheduleAutoHide()
        } else {
            handler.removeCallbacks(autoHideRunnable)
            setChromeVisible(visible = false, animate = true)
        }
    }
    /** نص الزرار الأصلي (Hold to end / Hold to finish) عشان الإلغاء يرجّعه زي ما كان. */
    private var launchRitualRef: LaunchRitualView? = null
    private var pendingRitualCommit: (() -> Unit)? = null
    private var pendingRitualUi: (() -> Unit)? = null
    private val recapRunnable = Runnable { maybeShowPermissionsRecap() }

    /** جلسات Focus/Flow فاتحة افتراضياً في اللايت مود، إلا لو المستخدم ثبّتها غامقة. */
    private fun sessionIsDark(): Boolean = !Ui.isLight || Prefs.isKeepFocusDarkEnabled(this)

    private fun sessionFgText(): Int = if (sessionIsDark()) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
    private fun sessionFgSage(): Int = if (sessionIsDark()) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
    private fun sessionMarkColorMode(): MeridianColorMode = if (sessionIsDark()) MeridianColorMode.DARK else MeridianColorMode.LIGHT
    private fun sessionMetaColor(): Int = if (sessionIsDark()) Color.parseColor("#C2CABA") else Color.parseColor("#52584B")
    private fun sessionSubColor(): Int = if (sessionIsDark()) Color.parseColor("#D1D8CA") else Color.parseColor("#52584B")
    private fun sessionChipBg(): Int = if (sessionIsDark()) Color.parseColor("#C416180F") else Color.parseColor("#F2F7F4EA")
    private fun sessionChipBorder(): Int = if (sessionIsDark()) Color.parseColor("#26F2F1E8") else Color.parseColor("#2416180F")
    private fun sessionChipText(): Int = if (sessionIsDark()) Color.parseColor("#D6DCCD") else Color.parseColor("#16180F")
    private fun sessionCtrlBg(): Int = if (sessionIsDark()) Color.parseColor("#DA161D17") else Color.parseColor("#F2F7F4EA")
    private fun sessionCtrlBorder(): Int = if (sessionIsDark()) Color.parseColor("#33F2F1E8") else Color.parseColor("#2416180F")
    private fun sessionCloseBg(): Int = if (sessionIsDark()) Color.parseColor("#3816180F") else Color.parseColor("#F2F7F4EA")
    private fun sessionTrackBg(): Int = if (sessionIsDark()) Color.parseColor("#44F2F1E8") else Color.parseColor("#2616180F")
    private fun sessionTrackFill(): Int = if (sessionIsDark()) Ui.CREAM else Color.parseColor("#446437")
    private fun sessionBorderPx(): Int = Math.round(Ui.dpf(this, 0.75f)).coerceAtLeast(1)

    private val flowTick = object : Runnable {
        override fun run() {
            if (!Prefs.isFlowSession(this@SessionActivity)) return
            if (!Prefs.isFlowActive(this@SessionActivity) && !Prefs.isFlowPaused(this@SessionActivity)) return
            updateFlowDisplay()
            handler.postDelayed(this, 1000L)
        }
    }

    private val holdEndTick = object : Runnable {
        override fun run() {
            if (!holdEndActive) return
            val btn = holdEndBtnRef ?: return
            val elapsed = SystemClock.elapsedRealtime() - holdEndStartElapsed
            val frac = (elapsed.toFloat() / holdEndDurationMs.toFloat()).coerceIn(0f, 1f)
            val fill = holdEndFillRef
            if (fill != null && btn.width > 0) {
                val lp = fill.layoutParams
                lp.width = (btn.width * frac).toInt()
                fill.layoutParams = lp
            }
            if (elapsed >= holdEndDurationMs) {
                holdEndActive = false
                btn.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val action = holdEndAction
                holdEndAction = null
                if (action != null) action() else performEndEarly()
                return
            }
            val secsLeft = (((holdEndDurationMs - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(1)
            holdEndLabelRef?.text = "Hold \u00B7 ${secsLeft}s"
            handler.postDelayed(this, 50L)
        }
    }

    private fun cancelHoldToEnd() {
        holdEndActive = false
        holdTouchActive = false
        handler.removeCallbacks(holdEndTick)
        holdEndFillRef?.let { fill ->
            val lp = fill.layoutParams
            lp.width = 0
            fill.layoutParams = lp
        }
        holdEndLabelRef?.text = holdEndDefaultLabel
        if (!isSessionCurrentlyPaused() && countdownTv != null) {
            scheduleAutoHide()
        }
    }

    private fun performEndEarly() {
        if (Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis()) {
            completeSessionAndBreak(alert = true)
            return
        }
        if (!Prefs.isSessionActive(this) && !Prefs.isSessionPaused(this)) {
            refreshScreen()
            return
        }
        SessionAlarm.cancel(this)
        SessionAlarm.cancelPauseNudge(this)
        SessionCountdownNotifier.cancelPauseNudge(this)
        DndSync.restoreIfNeeded(this)
        Prefs.endSessionEarlyAndRecord(this)
        val back = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
        }
        startActivity(back)
        finish()
    }

    private val tick = object : Runnable {
        override fun run() {
            val endedAt = Prefs.getSessionEnd(this@SessionActivity)
            if (endedAt in 1L..System.currentTimeMillis()) {
                completeSessionAndBreak(alert = true)
                return
            }
            if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                when {
                    Prefs.pendingBreakPlan(this@SessionActivity) != null -> showSessionDonePrompt()
                    Prefs.isBreakActive(this@SessionActivity) -> showBreakScreen()
                    else -> renderSetup()
                }
                return
            }
            val active = Prefs.isSessionActive(this@SessionActivity)
            val leftMs = if (active) Prefs.sessionLeftMs(this@SessionActivity) else Prefs.pausedLeftMs(this@SessionActivity)

            if (active && leftMs <= 0L) {
                completeSessionAndBreak(alert = true)
                return
            }

            updateActiveDisplay(leftMs, active)
            if (active) {
                handler.postDelayed(this, leftMs.coerceIn(50L, 1000L))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            focusMode = savedInstanceState.getBoolean(STATE_FOCUS, focusMode)
        }
        Ui.applyTheme(this)
        if (savedInstanceState == null && handleStartIntent(intent)) {
            return
        }
        applySessionWindow()
        refreshScreen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FOCUS, focusMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleStartIntent(intent)) return
        refreshScreen()
    }

    /**
     * يفصل تثبيت حالة الجلسة (commit) عن بناء الواجهة/طلب الأذونات (showUi):
     * لو المستخدم قفل الشاشة أو بدّل التطبيق قبل ما الطقس يخلّص، الجلسة بتبدأ
     * في الخلفية فوراً من غير نداء setContentView أو requestPermissions داخل onPause.
     */
    private fun showLaunchRitualAndStart(commit: () -> Unit, showUi: () -> Unit) {
        pendingRitualCommit = commit
        pendingRitualUi = showUi
        val ritual = LaunchRitualView(this, darkMode = sessionIsDark()) {
            val c = pendingRitualCommit; val ui = pendingRitualUi
            pendingRitualCommit = null; pendingRitualUi = null
            launchRitualRef = null
            if (!isFinishing && !isDestroyed && c != null) {
                c()
                ui?.invoke()
            }
        }
        launchRitualRef = ritual
        setContentView(ritual)
        applySessionWindow()
    }

    private fun handleStartIntent(intent: Intent?): Boolean {
        if (intent != null && intent.getBooleanExtra(EXTRA_START_FLOW, false)) {
            BreakAlarmService.stop(this, repostQuietNotification = false)
            intent.removeExtra(EXTRA_START_FLOW)
            val flowTask = intent.getStringExtra(EXTRA_START_TASK) ?: Prefs.continueTask(this)
            intent.removeExtra(EXTRA_START_TASK)
            if (Prefs.pendingBreakPlan(this) != null ||
                Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis() ||
                Prefs.isBreakActive(this) ||
                Prefs.isSessionActive(this) ||
                Prefs.isSessionPaused(this) ||
                Prefs.isFlowActive(this) ||
                Prefs.isFlowPaused(this)
            ) {
                applySessionWindow()
                refreshScreen()
                return true
            }
            showLaunchRitualAndStart(
                commit = {
                    SessionAlarm.cancelPauseNudge(this)
                    SessionCountdownNotifier.cancelPauseNudge(this)
                    Prefs.startFlowSession(this, flowTask)
                },
                showUi = { renderFlowActive() }
            )
            return true
        }
        if (intent == null || !intent.hasExtra(EXTRA_START_MINUTES)) return false
        BreakAlarmService.stop(this, repostQuietNotification = false)
        val minutes = intent.getIntExtra(EXTRA_START_MINUTES, 0)
        val extraTask = intent.getStringExtra(EXTRA_START_TASK)
        intent.removeExtra(EXTRA_START_MINUTES)
        intent.removeExtra(EXTRA_START_TASK)
        if (minutes !in 1..600) return false
        if (Prefs.pendingBreakPlan(this) != null ||
            Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis() ||
            Prefs.isBreakActive(this) ||
            Prefs.isSessionActive(this) ||
            Prefs.isSessionPaused(this)
        ) {
            return false
        }
        val task = extraTask ?: Prefs.continueTask(this)
        showLaunchRitualAndStart(
            commit = { commitCountdownStart(minutes, task) },
            showUi = { showCountdownStartUi() }
        )
        return true
    }

    private fun refreshScreen() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(flowTick)
        cancelHoldToEnd()
        applySessionWindow()
        val endedAt = Prefs.getSessionEnd(this)
        when {
            Prefs.isFlowActive(this) || Prefs.isFlowPaused(this) -> renderFlowActive()
            Prefs.pendingBreakPlan(this) != null -> showSessionDonePrompt()
            endedAt in 1L..System.currentTimeMillis() -> completeSessionAndBreak(alert = true)
            Prefs.isBreakActive(this) -> showBreakScreen()
            BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this) -> {
                showBreakFinishedAlarmScreen(Prefs.breakAlarmMinutes(this).coerceAtLeast(1))
            }
            Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) -> renderActive()
            else -> renderSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        val endedAt = Prefs.getSessionEnd(this)
        when {
            Prefs.isFlowActive(this) || Prefs.isFlowPaused(this) -> {
                if (countdownTv == null || flowSceneRef == null) {
                    renderFlowActive()
                } else {
                    flowSceneRef?.startAnimating()
                    flowSceneRef?.setPaused(Prefs.isFlowPaused(this))
                    updateFlowDisplay()
                    handler.post(flowTick)
                    if (Prefs.isFlowPaused(this)) {
                        handler.removeCallbacks(autoHideRunnable)
                        setChromeVisible(visible = true, animate = true)
                    } else if (!controlsHidden) {
                        scheduleAutoHide()
                    }
                }
            }
            Prefs.pendingBreakPlan(this) != null -> {
                if (!donePromptVisible) showSessionDonePrompt()
            }
            endedAt in 1L..System.currentTimeMillis() -> {
                completeSessionAndBreak(alert = true)
            }
            Prefs.isBreakActive(this) -> {
                if (breakOverlay == null) {
                    showBreakScreen()
                } else {
                    sceneView?.stopAnimating()
                    handler.post(breakTick)
                }
            }
            breakOverlay != null -> {
                if (!breakFinishedUiShown) {
                    SessionEndDispatch.alertBreakIfDue(this)
                    breakFinishedUiShown = true
                    breakOverlay?.showFinished()
                }
                breakOverlay?.setAlarmRinging(
                    BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this)
                )
            }
            BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this) -> {
                showBreakFinishedAlarmScreen(Prefs.breakAlarmMinutes(this).coerceAtLeast(1))
            }
            donePromptVisible -> renderSetup()
            Prefs.isSessionActive(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
                    sceneView?.setSessionDurationMs(totalMin * 60_000L)
                    sceneView?.startAnimating()
                    sceneView?.setPaused(false)
                    pauseIconRef?.setState(IconKind.PAUSE, sessionFgText(), true)
                    sessionMarkRef?.setState(MeridianState.ACTIVE)
                    updateSessionMetaText(totalMin)
                    handler.post(tick)
                    if (!controlsHidden) scheduleAutoHide()
                }
            }
            Prefs.isSessionPaused(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
                    sceneView?.setSessionDurationMs(totalMin * 60_000L)
                    sceneView?.startAnimating()
                    sceneView?.setPaused(true)
                    pauseIconRef?.setState(IconKind.PLAY, sessionFgText(), true)
                    sessionMarkRef?.setState(MeridianState.PAUSED)
                    updateSessionMetaText(totalMin)
                    updateActiveDisplay(Prefs.pausedLeftMs(this), false)
                    handler.removeCallbacks(autoHideRunnable)
                    setChromeVisible(visible = true, animate = true)
                }
            }
            countdownTv != null -> renderSetup()
            else -> {
                sceneView?.startAnimating()
                sceneView?.setPaused(false)
            }
        }
    }

    override fun onPause() {
        if (launchRitualRef != null) {
            launchRitualRef?.cancel()
            launchRitualRef = null
            val commit = pendingRitualCommit
            pendingRitualCommit = null
            pendingRitualUi = null
            // Honor start intent unless the user explicitly closed the activity (e.g. Back).
            if (!isFinishing && !isDestroyed && commit != null) {
                commit()
            }
        }
        cancelHoldToEnd()
        handler.removeCallbacks(autoHideRunnable)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(recapRunnable)
        handler.removeCallbacks(flowTick)
        flowSceneRef?.stopAnimating()
        sceneView?.stopAnimating()
        super.onPause()
    }

    private fun renderSetup() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(false)
        breakOverlay = null
        breakFinishedUiShown = false
        donePromptVisible = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        sessionMarkRef = null
        barFill = null
        exitFocusMode()
        returnToFocusTab()
    }

    private fun returnToFocusTab() {
        val back = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
        }
        startActivity(back)
        finish()
    }

    private fun formatSessionPrefix(totalMin: Int): String = Ui.formatDuration(totalMin)

    private fun updateSessionMetaText(totalMin: Int) {
        sessionLengthSubtitleRef?.text = formatSessionPrefix(totalMin)
    }

    private fun buildInlineMetadataRow(totalMin: Int, textSizeSp: Float): LinearLayout {
        val blocked = Prefs.getBlockedPackages(this).toList()
        val metaCol = sessionMetaColor()
        val prefixTv = Ui.singleLineEllipsize(TextView(this).apply {
            text = formatSessionPrefix(totalMin)
            typeface = Ui.SANS_MEDIUM
            textSize = textSizeSp
            setTextColor(metaCol)
        })
        sessionLengthSubtitleRef = prefixTv

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(prefixTv)
            addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                text = " \u00B7 "
                typeface = Ui.SANS_MEDIUM
                textSize = textSizeSp
                setTextColor(metaCol)
            }))
        }

        if (blocked.isNotEmpty()) {
            blocked.take(2).forEachIndexed { idx, pkg ->
                val iv = ImageView(this).apply {
                    setImageDrawable(Ui.safeAppIcon(this@SessionActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                row.addView(iv, LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14)).apply {
                    marginStart = if (idx > 0) Ui.dp(this@SessionActivity, -4) else 0
                })
            }
        }

        row.addView(Ui.noBreak(TextView(this).apply {
            text = when {
                blocked.isEmpty() -> "No apps"
                blocked.size == 1 -> "1 app"
                else -> "${blocked.size} apps"
            }
            typeface = Ui.SANS_MEDIUM
            textSize = textSizeSp
            setTextColor(metaCol)
            setPadding(if (blocked.isEmpty()) 0 else Ui.dp(this@SessionActivity, 5), 0, 0, 0)
        }))
        return row
    }

    private fun bindPortraitSafeZone(
        root: View,
        scene: View,
        heroBlock: View,
        controls: View,
        applyZone: (topPx: Float, bottomPx: Float) -> Unit
    ) {
        val sceneLoc = IntArray(2)
        val heroLoc = IntArray(2)
        val ctrlLoc = IntArray(2)
        val sync = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            if (scene.height <= 0 || heroBlock.height <= 0 || controls.height <= 0) return@Runnable
            scene.getLocationInWindow(sceneLoc)
            heroBlock.getLocationInWindow(heroLoc)
            controls.getLocationInWindow(ctrlLoc)
            val topPx = (heroLoc[1] + heroBlock.height - sceneLoc[1] + Ui.dp(this, 14)).toFloat().coerceAtLeast(0f)
            val bottomPx = (sceneLoc[1] + scene.height - ctrlLoc[1] + Ui.dp(this, 10)).toFloat().coerceAtLeast(0f)
            applyZone(topPx, bottomPx)
        }
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            root.post(sync)
        }
        root.addOnLayoutChangeListener(listener)
        heroBlock.addOnLayoutChangeListener(listener)
        controls.addOnLayoutChangeListener(listener)
        root.post(sync)
    }

    private fun bindLandscapeSafeZone(
        root: View,
        scene: View,
        header: View,
        heroBlock: View,
        bottomRow: View,
        applyZone: (topPx: Float, leftPx: Float, bottomPx: Float) -> Unit
    ) {
        val sceneLoc = IntArray(2)
        val headLoc = IntArray(2)
        val heroLoc = IntArray(2)
        val botLoc = IntArray(2)
        val sync = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            if (scene.width <= 0 || scene.height <= 0 || heroBlock.width <= 0) return@Runnable
            scene.getLocationInWindow(sceneLoc)
            header.getLocationInWindow(headLoc)
            heroBlock.getLocationInWindow(heroLoc)
            bottomRow.getLocationInWindow(botLoc)
            val topPx = (headLoc[1] + header.height - sceneLoc[1] + Ui.dp(this, 6)).toFloat().coerceAtLeast(0f)
            val leftPx = (heroLoc[0] + heroBlock.width - sceneLoc[0] + Ui.dp(this, 16)).toFloat().coerceAtLeast(0f)
            val bottomPx = (sceneLoc[1] + scene.height - botLoc[1] + Ui.dp(this, 6)).toFloat().coerceAtLeast(0f)
            applyZone(topPx, leftPx, bottomPx)
        }
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            root.post(sync)
        }
        root.addOnLayoutChangeListener(listener)
        header.addOnLayoutChangeListener(listener)
        heroBlock.addOnLayoutChangeListener(listener)
        bottomRow.addOnLayoutChangeListener(listener)
        root.post(sync)
    }

    private fun renderActive() {
        barTotalWidthPx = Ui.dp(this, if (isLandscape()) 148 else 168)
        keepScreenOn(true)
        breakOverlay = null
        breakFinishedUiShown = false
        donePromptVisible = false
        chromeViews.clear()
        cancelHoldToEnd()
        val scene = SessionSceneView(this)
        scene.setDarkMode(sessionIsDark())
        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        scene.setSessionDurationMs(totalMin * 60_000L)
        val root = if (isLandscape()) buildActiveLandscape(scene) else buildActivePortrait(scene)
        presentScene(root, scene)
        val active = Prefs.isSessionActive(this)
        if (focusMode && active) {
            setChromeVisible(visible = false, animate = false)
        } else {
            setChromeVisible(visible = true, animate = false)
            if (active) scheduleAutoHide()
        }

        val initialLeft = if (active) Prefs.sessionLeftMs(this) else Prefs.pausedLeftMs(this)
        updateActiveDisplay(initialLeft, active)
        if (active) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    private fun buildActivePortrait(scene: SessionSceneView): View {
        val padH = Ui.dimenPx(this@SessionActivity, R.dimen.session_pad_h)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(this@SessionActivity, 16), padH, Ui.dp(this@SessionActivity, 28))
        }

        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // الصف الأول (الاختيار B): العنوان + سطر الميتاداتا على الشمال، والعين والإغلاق على اليمين.
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 29f
                    setTextColor(sessionFgText())
                }))
                addView(buildInlineMetadataRow(totalMin, 12f))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
            })
            addView(
                Ui.circleIconButton(
                    this@SessionActivity,
                    IconKind.CLOSE,
                    sizeDp = 40,
                    iconDp = 18,
                    bgColor = sessionCloseBg(),
                    borderColor = sessionChipBorder(),
                    tintColor = sessionFgText()
                ) { finish() }
            )
        }
        header.addView(row1)

        // الصف الثاني: شريحتا الخلفية والصوت فقط بعرض الشاشة بدون أي زحمة.
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
            addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@SessionActivity, 8)
            })
            addView(buildSoundChip())
        }
        header.addView(row2)

        root.addView(header)
        chromeViews.add(header)

        val markPx = Ui.dimenPx(this@SessionActivity, R.dimen.session_mark_size)
        val mark = MeridianMarkView(
            this,
            if (Prefs.isSessionPaused(this)) MeridianState.PAUSED else MeridianState.ACTIVE,
            0.72f,
            colorMode = sessionMarkColorMode()
        )
        sessionMarkRef = mark

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.session_clock_sp))
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            setTextColor(sessionFgText())
            gravity = Gravity.CENTER
            Ui.noBreak(this)
        }
        val sub = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(sessionSubColor())
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 10))
            Ui.noBreak(this)
        }
        subtitleTv = sub

        val track = buildTrack()
        val controls = buildSessionControls()

        // الساعة في النطاق العلوي فوق الأنيميشن عشان الاتنين ميغطوش على بعض خالص.
        val heroBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
            setPadding(0, Ui.dp(this@SessionActivity, 14), 0, Ui.dp(this@SessionActivity, 8))
            addView(mark, LinearLayout.LayoutParams(markPx, markPx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = Ui.dp(this@SessionActivity, 8)
            })
            addView(countdownTv)
            addView(sub)
            addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this@SessionActivity, 3)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        val artSpace = View(this).apply {
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
        }
        root.addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(artSpace, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(controls)

        bindPortraitSafeZone(root, scene, heroBlock, controls) { t, b -> scene.setSafeZone(t, 0f, b) }
        chromeViews.add(sub)
        chromeViews.add(track)
        chromeViews.add(controls)

        return root
    }

    private fun buildPauseButton(): FrameLayout {
        val pauseIcon = VectorIconView(
            this,
            if (Prefs.isSessionPaused(this)) IconKind.PLAY else IconKind.PAUSE,
            sessionFgText(),
            filled = true
        )
        pauseIconRef = pauseIcon
        return FrameLayout(this).apply {
            background = Ui.rippleRect(
                this@SessionActivity,
                sessionCtrlBg(),
                26f,
                sessionCtrlBorder(),
                sessionBorderPx()
            )
            isClickable = true
            isFocusable = true
            addView(pauseIcon, FrameLayout.LayoutParams(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 18), Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                when {
                    Prefs.isSessionPaused(this@SessionActivity) -> {
                        Prefs.resumeSession(this@SessionActivity)
                        val end = Prefs.getSessionEnd(this@SessionActivity)
                        if (end > System.currentTimeMillis()) {
                            SessionAlarm.schedule(this@SessionActivity, end)
                            SessionAlarm.cancelPauseNudge(this@SessionActivity)
                            SessionCountdownNotifier.cancelPauseNudge(this@SessionActivity)
                            DndSync.sync(this@SessionActivity, shouldBeActive = true)
                            pauseIcon.setState(IconKind.PAUSE, sessionFgText(), true)
                            sessionMarkRef?.setState(MeridianState.ACTIVE)
                            handler.removeCallbacks(tick)
                            handler.post(tick)
                            scheduleAutoHide()
                        } else {
                            completeSessionAndBreak(alert = true)
                        }
                    }
                    Prefs.isSessionActive(this@SessionActivity) -> {
                        Prefs.pauseSession(this@SessionActivity)
                        if (Prefs.isSessionPaused(this@SessionActivity)) {
                            SessionAlarm.cancel(this@SessionActivity)
                            SessionAlarm.schedulePauseNudge(this@SessionActivity)
                            DndSync.sync(this@SessionActivity, shouldBeActive = false)
                            pauseIcon.setState(IconKind.PLAY, sessionFgText(), true)
                            sessionMarkRef?.setState(MeridianState.PAUSED)
                            handler.removeCallbacks(tick)
                            handler.removeCallbacks(autoHideRunnable)
                            setChromeVisible(visible = true, animate = true)
                            updateActiveDisplay(Prefs.pausedLeftMs(this@SessionActivity), false)
                        } else if (Prefs.getSessionEnd(this@SessionActivity) in 1L..System.currentTimeMillis()) {
                            completeSessionAndBreak(alert = true)
                        } else {
                            refreshScreen()
                        }
                    }
                    Prefs.getSessionEnd(this@SessionActivity) in 1L..System.currentTimeMillis() -> {
                        completeSessionAndBreak(alert = true)
                    }
                    else -> refreshScreen()
                }
            }
        }
    }

    private fun buildAddFiveButton(): FrameLayout {
        val label = Ui.noBreak(TextView(this).apply {
            text = "+5m"
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(sessionFgSage())
            gravity = Gravity.CENTER
        })
        return FrameLayout(this).apply {
            background = Ui.rippleRect(
                this@SessionActivity,
                sessionCtrlBg(),
                26f,
                if (sessionIsDark()) Color.parseColor("#44C6D5B0") else Color.parseColor("#BCC9AB"),
                sessionBorderPx()
            )
            isClickable = true
            isFocusable = true
            addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                val wasActive = Prefs.isSessionActive(this@SessionActivity)
                val wasPaused = Prefs.isSessionPaused(this@SessionActivity)
                val newEnd = Prefs.addSessionMinutes(this@SessionActivity, 5)
                if (wasActive && newEnd <= System.currentTimeMillis()) {
                    completeSessionAndBreak(alert = true)
                    return@setOnClickListener
                }
                if (!wasActive && !wasPaused) {
                    refreshScreen()
                    return@setOnClickListener
                }
                if (newEnd > System.currentTimeMillis()) {
                    SessionAlarm.schedule(this@SessionActivity, newEnd)
                }
                val totalMin = Prefs.getSessionMinutes(this@SessionActivity).coerceAtLeast(1)
                sceneView?.setSessionDurationMs(totalMin * 60_000L)
                val active = Prefs.isSessionActive(this@SessionActivity)
                val left = if (active) Prefs.sessionLeftMs(this@SessionActivity) else Prefs.pausedLeftMs(this@SessionActivity)
                updateSessionMetaText(totalMin)
                updateActiveDisplay(left, active)
                if (active) {
                    handler.removeCallbacks(tick)
                    handler.post(tick)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHoldToEndButton(
        labelText: String = "Hold to end",
        durationMs: Long = HOLD_TO_END_MS,
        fillColor: Int = Color.parseColor("#55D9756B"),
        onConfirm: (() -> Unit)? = null
    ): FrameLayout {
        holdEndAction = onConfirm
        holdEndDefaultLabel = labelText
        holdEndDurationMs = durationMs
        val fill = View(this).apply {
            background = Ui.roundRect(
                fillColor,
                Ui.dpf(this@SessionActivity, 26f)
            )
        }
        val label = Ui.noBreak(TextView(this).apply {
            text = labelText
            typeface = Ui.SANS_MEDIUM
            textSize = 14.5f
            gravity = Gravity.CENTER
            setTextColor(sessionFgText())
        })
        val btn = FrameLayout(this).apply {
            background = Ui.roundRect(
                sessionCtrlBg(),
                Ui.dpf(this@SessionActivity, 26f),
                sessionCtrlBorder(),
                sessionBorderPx()
            )
            clipToOutline = true
            isClickable = true
            isFocusable = true
            addView(fill, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
            addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }

        holdEndFillRef = fill
        holdEndLabelRef = label
        holdEndBtnRef = btn

        btn.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    holdTouchActive = true
                    handler.removeCallbacks(autoHideRunnable)
                    holdEndActive = true
                    holdEndStartElapsed = SystemClock.elapsedRealtime()
                    handler.removeCallbacks(holdEndTick)
                    handler.post(holdEndTick)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (holdEndActive && (event.x < -16f || event.x > v.width + 16f || event.y < -16f || event.y > v.height + 16f)) {
                        cancelHoldToEnd()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (holdEndActive) {
                        cancelHoldToEnd()
                    }
                    true
                }
                else -> false
            }
        }
        return btn
    }

    private fun buildSessionControls(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildHoldToEndButton(), LinearLayout.LayoutParams(0, Ui.dp(this@SessionActivity, 52), 1f))
            addView(buildAddFiveButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
    }

    private fun applySessionWindow() {
        val dark = sessionIsDark()
        val bg = if (dark) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        Ui.applyWindowBars(this, dark = dark, navColor = bg)
    }

    private fun flowChromeBg(): Int =
        if (sessionIsDark()) Color.parseColor("#DA161D17") else Color.parseColor("#F2F7F4EA")

    private fun flowChromeBorder(): Int =
        if (sessionIsDark()) Color.parseColor("#33F2F1E8") else Ui.LINE_STRONG

    private fun flowSubColor(): Int =
        if (sessionIsDark()) Color.parseColor("#D1D8CA") else Ui.MUTED

    private fun buildFlowStyleChip(scene: FlowSceneView): LinearLayout {
        val labelTv = Ui.noBreak(TextView(this).apply {
            text = scene.getStyle().label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(sessionChipText())
        })
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRect(this@SessionActivity, flowChromeBg(), 99f, flowChromeBorder(), sessionBorderPx())
            setPadding(Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 13), Ui.dp(this@SessionActivity, 7))
            isClickable = true
            isFocusable = true
            addView(VectorIconView(this@SessionActivity, IconKind.WAVE, sessionFgSage(), strokeDp = 1.9f), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 13), Ui.dp(this@SessionActivity, 13)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 6)
            })
            addView(labelTv)
            setOnClickListener {
                IconAnim.tapBounce(this)
                scene.setStyle(scene.getStyle().next())
                labelTv.text = scene.getStyle().label
                scheduleAutoHide()
            }
        }
        flowStyleChipRef = chip
        return chip
    }

    private fun buildFlowPauseButton(): FrameLayout {
        val icon = VectorIconView(
            this,
            if (Prefs.isFlowPaused(this)) IconKind.PLAY else IconKind.PAUSE,
            sessionFgText(),
            filled = true
        )
        pauseIconRef = icon
        return FrameLayout(this).apply {
            background = Ui.rippleRect(this@SessionActivity, flowChromeBg(), 26f, flowChromeBorder(), sessionBorderPx())
            isClickable = true
            isFocusable = true
            addView(icon, FrameLayout.LayoutParams(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 18), Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                if (Prefs.isFlowPaused(this@SessionActivity)) {
                    Prefs.resumeFlowSession(this@SessionActivity)
                    SessionAlarm.cancelPauseNudge(this@SessionActivity)
                    SessionCountdownNotifier.cancelPauseNudge(this@SessionActivity)
                    DndSync.sync(this@SessionActivity, shouldBeActive = true)
                    icon.setState(IconKind.PAUSE, sessionFgText(), true)
                    sessionMarkRef?.setState(MeridianState.FLOW)
                    flowSceneRef?.setPaused(false)
                    handler.removeCallbacks(flowTick)
                    handler.post(flowTick)
                    scheduleAutoHide()
                } else if (Prefs.isFlowActive(this@SessionActivity)) {
                    Prefs.pauseFlowSession(this@SessionActivity)
                    SessionAlarm.schedulePauseNudge(this@SessionActivity)
                    DndSync.sync(this@SessionActivity, shouldBeActive = false)
                    icon.setState(IconKind.PLAY, sessionFgText(), true)
                    sessionMarkRef?.setState(MeridianState.PAUSED)
                    flowSceneRef?.setPaused(true)
                    handler.removeCallbacks(flowTick)
                    handler.removeCallbacks(autoHideRunnable)
                    setChromeVisible(visible = true, animate = true)
                }
                updateFlowDisplay()
            }
        }
    }

    private fun buildFlowHoldButton(): FrameLayout {
        val calmFill = if (sessionIsDark()) Color.parseColor("#47C6D5B0") else Color.parseColor("#47446437")
        return buildHoldToEndButton(
            labelText = "Hold to finish",
            durationMs = FLOW_HOLD_TO_FINISH_MS,
            fillColor = calmFill
        ) { finishFlowSession() }
    }

    private fun buildFlowControls(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildFlowPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildFlowHoldButton(), LinearLayout.LayoutParams(0, Ui.dp(this@SessionActivity, 52), 1f))
        }
    }

    private fun buildFlowMetadataRow(textSizeSp: Float): LinearLayout {
        val blocked = Prefs.getBlockedPackages(this).toList()
        val metaCol = flowSubColor()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                text = "Free session \u00B7 "
                typeface = Ui.SANS_MEDIUM
                textSize = textSizeSp
                setTextColor(metaCol)
            }))
        }
        blocked.take(2).forEachIndexed { idx, pkg ->
            val iv = ImageView(this).apply {
                setImageDrawable(Ui.safeAppIcon(this@SessionActivity, pkg))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            row.addView(iv, LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14)).apply {
                marginStart = if (idx > 0) Ui.dp(this@SessionActivity, -4) else 0
            })
        }
        row.addView(Ui.noBreak(TextView(this).apply {
            text = when {
                blocked.isEmpty() -> "No apps"
                blocked.size == 1 -> "1 app"
                else -> "${blocked.size} apps"
            }
            typeface = Ui.SANS_MEDIUM
            textSize = textSizeSp
            setTextColor(metaCol)
            setPadding(if (blocked.isEmpty()) 0 else Ui.dp(this@SessionActivity, 5), 0, 0, 0)
        }))
        return row
    }

    private fun buildFlowPortrait(scene: FlowSceneView): View {
        val padH = Ui.dimenPx(this@SessionActivity, R.dimen.session_pad_h)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(this@SessionActivity, 16), padH, Ui.dp(this@SessionActivity, 28))
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Flow"
                    typeface = Ui.SERIF
                    textSize = 29f
                    setTextColor(sessionFgText())
                }))
                addView(buildFlowMetadataRow(12f))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
            })
            addView(
                Ui.circleIconButton(
                    this@SessionActivity,
                    IconKind.CLOSE,
                    sizeDp = 40,
                    iconDp = 18,
                    bgColor = flowChromeBg(),
                    borderColor = flowChromeBorder(),
                    tintColor = sessionFgText()
                ) { finish() }
            )
        }
        header.addView(row1)
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
            addView(buildFlowStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@SessionActivity, 8)
            })
            addView(buildSoundChip())
        })
        root.addView(header)
        chromeViews.add(header)

        val markPx = Ui.dimenPx(this@SessionActivity, R.dimen.session_mark_size)
        val mark = MeridianMarkView(
            this,
            if (Prefs.isFlowPaused(this)) MeridianState.PAUSED else MeridianState.FLOW,
            0.5f,
            colorMode = sessionMarkColorMode()
        )
        sessionMarkRef = mark

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.session_clock_sp))
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            setTextColor(sessionFgText())
            gravity = Gravity.CENTER
            Ui.noBreak(this)
        }
        val sub = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(flowSubColor())
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 8))
            Ui.noBreak(this)
        }
        subtitleTv = sub
        // الساعة فوق والخلفية المتحركة للفلو تحتها في مساحتها الخاصة.
        val heroBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
            setPadding(0, Ui.dp(this@SessionActivity, 14), 0, Ui.dp(this@SessionActivity, 8))
            addView(mark, LinearLayout.LayoutParams(markPx, markPx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = Ui.dp(this@SessionActivity, 8)
            })
            addView(countdownTv)
            addView(sub)
        }
        val artSpace = View(this).apply {
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
        }
        root.addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(artSpace, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val controls = buildFlowControls()
        root.addView(controls)
        bindPortraitSafeZone(root, scene, heroBlock, controls) { t, b -> scene.setSafeZone(t, 0f, b) }
        chromeViews.add(sub)
        chromeViews.add(controls)
        return root
    }

    private fun buildFlowLandscape(scene: FlowSceneView): View {
        val padH = Ui.dimenPx(this@SessionActivity, R.dimen.session_pad_h)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(this@SessionActivity, 8), padH, Ui.dp(this@SessionActivity, 10))
        }

        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Flow"
                    typeface = Ui.SERIF
                    textSize = 24f
                    setTextColor(sessionFgText())
                }))
                addView(buildFlowMetadataRow(11.5f))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(buildFlowStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 8)
                })
                addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 10)
                })
                addView(
                    Ui.circleIconButton(
                        this@SessionActivity,
                        IconKind.CLOSE,
                        sizeDp = 36,
                        iconDp = 16,
                        bgColor = flowChromeBg(),
                        borderColor = flowChromeBorder(),
                        tintColor = sessionFgText()
                    ) { finish() }
                )
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(header)

        val markPx = Ui.dimenPx(this@SessionActivity, R.dimen.session_mark_size)
        val mark = MeridianMarkView(
            this,
            if (Prefs.isFlowPaused(this)) MeridianState.PAUSED else MeridianState.FLOW,
            0.5f,
            colorMode = sessionMarkColorMode()
        )
        sessionMarkRef = mark

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.session_clock_sp))
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            setTextColor(sessionFgText())
            gravity = Gravity.START
            Ui.noBreak(this)
        }
        val sub = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(flowSubColor())
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@SessionActivity, 2), 0, Ui.dp(this@SessionActivity, 4))
            Ui.noBreak(this)
        }
        subtitleTv = sub
        val heroBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
            setPadding(0, Ui.dp(this@SessionActivity, 4), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 4))
            addView(mark, LinearLayout.LayoutParams(markPx, markPx).apply {
                bottomMargin = Ui.dp(this@SessionActivity, 4)
            })
            addView(countdownTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
            addView(View(this@SessionActivity).apply {
                isClickable = true
                setOnClickListener { toggleSessionChrome() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        root.addView(midRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(View(this@SessionActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(buildFlowPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 48), Ui.dp(this@SessionActivity, 48)))
            addView(buildFlowHoldButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 160), Ui.dp(this@SessionActivity, 48)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
        root.addView(bottomRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        bindLandscapeSafeZone(root, scene, header, heroBlock, bottomRow) { t, l, b -> scene.setSafeZone(t, l, b) }
        chromeViews.add(sub)
        chromeViews.add(bottomRow)
        return root
    }

    private fun presentFlowScene(content: View, scene: FlowSceneView) {
        flowSceneRef = scene
        sceneView = null
        contentRoot = content
        content.isClickable = true
        content.setOnClickListener { toggleSessionChrome() }
        val host = FrameLayout(this)
        host.addView(
            scene,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        host.addView(
            content,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        setContentView(host)
        Ui.applyStatusBarInset(content)
    }

    private fun updateFlowDisplay() {
        val elapsedMs = Prefs.flowElapsedMs(this)
        countdownTv?.text = Ui.formatClock(elapsedMs, countUp = true)
        flowSceneRef?.setElapsedMs(elapsedMs)
        val paused = Prefs.isFlowPaused(this)
        subtitleTv?.text = if (paused) "Paused \u00B7 counting up" else "counting up \u00B7 apps locked"
        sessionMarkRef?.setState(if (paused) MeridianState.PAUSED else MeridianState.FLOW)
    }

    private fun renderFlowActive() {
        barTotalWidthPx = Ui.dp(this, 168)
        keepScreenOn(true)
        breakOverlay = null
        breakFinishedUiShown = false
        donePromptVisible = false
        chromeViews.clear()
        cancelHoldToEnd()
        barFill = null
        val scene = FlowSceneView(this)
        scene.setDarkMode(sessionIsDark())
        scene.setPaused(Prefs.isFlowPaused(this))
        val root = if (isLandscape()) buildFlowLandscape(scene) else buildFlowPortrait(scene)
        presentFlowScene(root, scene)
        val flowLive = Prefs.isFlowActive(this)
        if (focusMode && flowLive) {
            setChromeVisible(visible = false, animate = false)
        } else {
            setChromeVisible(visible = true, animate = false)
            if (flowLive) scheduleAutoHide()
        }
        updateFlowDisplay()
        if (flowLive) {
            handler.removeCallbacks(flowTick)
            handler.post(flowTick)
        }
    }

    /** إنهاء جلسة Flow: يسجّل الدقايق ويوري شاشة الإتمام (أو يرجع لتاب Focus لو أقل من دقيقة). */
    private fun finishFlowSession() {
        handler.removeCallbacks(flowTick)
        SessionAlarm.cancelPauseNudge(this)
        SessionCountdownNotifier.cancelPauseNudge(this)
        val plan = Prefs.finishFlowSessionPendingBreak(this)
        flowSceneRef?.stopAnimating()
        flowSceneRef = null
        sceneView = null
        if (plan == null) {
            Toast.makeText(this, "Nothing to log yet", Toast.LENGTH_SHORT).show()
            returnToFocusTab()
        } else {
            showSessionDonePrompt()
        }
    }

    private fun presentScene(content: View, scene: SessionSceneView) {
        flowSceneRef?.stopAnimating()
        flowSceneRef = null
        sceneView = scene
        contentRoot = content
        content.isClickable = true
        content.setOnClickListener { toggleSessionChrome() }
        val host = FrameLayout(this)
        host.addView(
            scene,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        host.addView(
            content,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        setContentView(host)
        Ui.applyStatusBarInset(content)
        if (Prefs.isSessionPaused(this)) scene.setPaused(true)
    }

    private fun exitFocusMode() {
        handler.removeCallbacks(autoHideRunnable)
        controlsHidden = false
        focusMode = false
        chromeViews.clear()
        val root = contentRoot
        contentRoot = null
        if (root != null) {
            root.setOnClickListener(null)
            root.isClickable = false
        }
    }

    private fun buildStyleChip(scene: SessionSceneView): LinearLayout {
        val labelTv = Ui.noBreak(TextView(this).apply {
            text = scene.getStyle().label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(sessionChipText())
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRect(
                this@SessionActivity,
                sessionChipBg(),
                18f,
                sessionChipBorder(),
                sessionBorderPx()
            )
            setPadding(Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7))
            isClickable = true
            isFocusable = true
            addView(VectorIconView(this@SessionActivity, IconKind.WAVE, sessionFgSage(), strokeDp = 1.9f), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 13), Ui.dp(this@SessionActivity, 13)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 6)
            })
            addView(labelTv)
            setOnClickListener {
                IconAnim.tapBounce(this)
                scene.setStyle(scene.getStyle().next())
                labelTv.text = scene.getStyle().label
                scheduleAutoHide()
            }
        }
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun buildTrack(): FrameLayout {
        val track = FrameLayout(this).apply {
            background = Ui.roundRect(sessionTrackBg(), Ui.dpf(this@SessionActivity, 2f))
        }
        barFill = View(this).apply {
            background = Ui.roundRect(sessionTrackFill(), Ui.dpf(this@SessionActivity, 2f))
        }
        track.addView(barFill, FrameLayout.LayoutParams(0, Ui.dp(this, 3)))
        return track
    }

    private fun commitCountdownStart(minutes: Int, task: String = "") {
        SessionAlarm.cancelBreak(this)
        SessionAlarm.cancelPauseNudge(this)
        SessionCountdownNotifier.cancelPauseNudge(this)
        SessionEndNotifier.cancelBreakEnd(this)
        Prefs.clearPendingBreak(this)
        val end = Prefs.startSession(this, minutes, task)
        SessionAlarm.schedule(this, end)
        DndSync.sync(this, shouldBeActive = true)
    }

    private fun showCountdownStartUi() {
        val askedRuntime = askNotificationPermissionIfNeeded()
        renderActive()
        if (askedRuntime) {
            pendingPermissionsRecap = true
        } else {
            handler.removeCallbacks(recapRunnable)
            handler.postDelayed(recapRunnable, 500L)
        }
    }

    private fun startSessionMinutes(minutes: Int, task: String = "") {
        commitCountdownStart(minutes, task)
        showCountdownStartUi()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATIONS && pendingPermissionsRecap) {
            pendingPermissionsRecap = false
            handler.removeCallbacks(recapRunnable)
            handler.postDelayed(recapRunnable, 300L)
        }
    }

    private fun maybeShowPermissionsRecap() {
        if (isFinishing || isDestroyed) return
        if (Prefs.permissionRecapShown(this)) return
        val missing = AppPermissions.missingLabels(this)
        if (missing.isEmpty()) return
        Prefs.setPermissionRecapShown(this, true)

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(this@SessionActivity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 18))
            addView(TextView(this@SessionActivity).apply {
                text = if (missing.size == 1) "One permission is off" else "Two permissions are off"
                typeface = Ui.SERIF
                textSize = 23f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@SessionActivity).apply {
                text = "The session starts anyway, but these keep alerts reliable in the background:"
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@SessionActivity, 8), 0, 0)
            })
            missing.forEach { label ->
                addView(TextView(this@SessionActivity).apply {
                    text = "\u00B7  $label"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.SAGE)
                    setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
                })
            }
            addView(
                Ui.creamButton(this@SessionActivity, "Open Settings") {
                    dialog.dismiss()
                    AppPermissions.openAppSettingsSection(this@SessionActivity)
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@SessionActivity, 52)).apply {
                    topMargin = Ui.dp(this@SessionActivity, 18)
                }
            )
        }

        val scroller = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val frame = FrameLayout(this).apply {
            setPadding(Ui.dp(this@SessionActivity, 18), 0, Ui.dp(this@SessionActivity, 18), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.show()
        Ui.applyDialogSafeArea(this, dialog, frame, scroller, 18, 12)
        permissionsDialog = dialog
    }

    override fun onDestroy() {
        permissionsDialog?.dismiss()
        permissionsDialog = null
        pendingRitualCommit = null
        pendingRitualUi = null
        launchRitualRef?.cancel()
        launchRitualRef = null
        cancelHoldToEnd()
        handler.removeCallbacks(autoHideRunnable)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(flowTick)
        handler.removeCallbacks(recapRunnable)
        flowSceneRef?.stopAnimating()
        flowSceneRef = null
        sceneView = null
        super.onDestroy()
    }

    private fun buildActiveLandscape(scene: SessionSceneView): View {
        val padH = Ui.dimenPx(this@SessionActivity, R.dimen.session_pad_h)
        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(this@SessionActivity, 8), padH, Ui.dp(this@SessionActivity, 10))
        }

        // في اللاندسكيب، TitleHeaderRow بيسيب الاتنين في صف واحد لو المكان كافي:
        // العنوان والميتاداتا على الشمال، والشرائح والعين والإغلاق على اليمين.
        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 24f
                    setTextColor(sessionFgText())
                }))
                addView(buildInlineMetadataRow(totalMin, 11.5f))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 8)
                })
                addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 10)
                })
                addView(
                    Ui.circleIconButton(
                        this@SessionActivity,
                        IconKind.CLOSE,
                        sizeDp = 36,
                        iconDp = 16,
                        bgColor = sessionCloseBg(),
                        borderColor = sessionChipBorder(),
                        tintColor = sessionFgText()
                    ) { finish() }
                )
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(header)

        val markPx = Ui.dimenPx(this@SessionActivity, R.dimen.session_mark_size)
        val mark = MeridianMarkView(
            this,
            if (Prefs.isSessionPaused(this)) MeridianState.PAUSED else MeridianState.ACTIVE,
            0.72f,
            colorMode = sessionMarkColorMode()
        )
        sessionMarkRef = mark

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.session_clock_sp))
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            setTextColor(sessionFgText())
            gravity = Gravity.START
            Ui.noBreak(this)
        }
        val sub = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(sessionSubColor())
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@SessionActivity, 2), 0, Ui.dp(this@SessionActivity, 4))
            Ui.noBreak(this)
        }
        subtitleTv = sub

        val track = buildTrack()
        val heroBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { toggleSessionChrome() }
            setPadding(0, Ui.dp(this@SessionActivity, 4), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 4))
            addView(mark, LinearLayout.LayoutParams(markPx, markPx).apply {
                bottomMargin = Ui.dp(this@SessionActivity, 4)
            })
            addView(countdownTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this@SessionActivity, 3)))
        }
        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
            addView(View(this@SessionActivity).apply {
                isClickable = true
                setOnClickListener { toggleSessionChrome() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        root.addView(midRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        chromeViews.add(sub)
        chromeViews.add(track)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(View(this@SessionActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 48), Ui.dp(this@SessionActivity, 48)))
            addView(buildHoldToEndButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 160), Ui.dp(this@SessionActivity, 48)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildAddFiveButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 48), Ui.dp(this@SessionActivity, 48)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
        root.addView(bottomRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(bottomRow)

        bindLandscapeSafeZone(root, scene, header, heroBlock, bottomRow) { t, l, b -> scene.setSafeZone(t, l, b) }

        return root
    }

    private fun buildSoundChip(): LinearLayout {
        val currentKey = Prefs.sessionSound(this)
        val icon = VectorIconView(
            this,
            if (currentKey == SessionSound.OFF) IconKind.SPEAKER_OFF else IconKind.SPEAKER,
            if (currentKey == SessionSound.OFF) sessionMetaColor() else sessionFgSage(),
            strokeDp = 1.9f
        )
        val labelTv = Ui.noBreak(TextView(this).apply {
            text = SessionSound.label(this@SessionActivity, currentKey)
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(sessionChipText())
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rippleRect(
                this@SessionActivity,
                sessionChipBg(),
                18f,
                sessionChipBorder(),
                sessionBorderPx()
            )
            setPadding(Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7))
            isClickable = true
            isFocusable = true
            addView(icon, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 13), Ui.dp(this@SessionActivity, 13)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 6)
            })
            addView(labelTv)
            setOnClickListener {
                IconAnim.tapBounce(this)
                val hasCustom = Prefs.soundCustomUri(this@SessionActivity).isNotBlank()
                val next = SessionSound.next(Prefs.sessionSound(this@SessionActivity), hasCustom)
                Prefs.setSessionSound(this@SessionActivity, next)
                labelTv.text = SessionSound.label(this@SessionActivity, next)
                icon.setState(
                    kind = if (next == SessionSound.OFF) IconKind.SPEAKER_OFF else IconKind.SPEAKER,
                    tintColor = if (next == SessionSound.OFF) sessionMetaColor() else sessionFgSage()
                )
                scheduleAutoHide()
            }
        }
    }

    private val breakTick = object : Runnable {
        override fun run() {
            val view = breakOverlay ?: return
            val left = Prefs.breakLeftMs(this@SessionActivity)
            if (left <= 0L) {
                SessionEndDispatch.alertBreakIfDue(this@SessionActivity)
                breakFinishedUiShown = true
                view.showFinished()
                view.setAlarmRinging(
                    BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this@SessionActivity)
                )
                return
            }
            view.setLeft(left)
            handler.postDelayed(this, left.coerceIn(50L, 1000L))
        }
    }

    private fun completeSessionAndBreak(alert: Boolean) {
        handler.removeCallbacks(tick)
        cancelHoldToEnd()
        DndSync.restoreIfNeeded(this)
        val endedAt = Prefs.getSessionEnd(this)
        val plan = if (alert) {
            SessionEndDispatch.alertIfDue(this)
            SessionAlarm.cancel(this)
            Prefs.pendingBreakPlan(this)
        } else {
            if (endedAt > 0L) Prefs.markSessionEndAlerted(this, endedAt)
            SessionAlarm.cancel(this)
            Prefs.completeSessionPendingBreak(this) ?: Prefs.pendingBreakPlan(this)
        }
        if (plan == null) {
            renderSetup()
            return
        }
        showSessionDonePrompt()
    }

    private fun showSessionDonePrompt() {
        val plan = Prefs.pendingBreakPlan(this)
        if (plan == null) {
            renderSetup()
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(false)
        sceneView?.stopAnimating()
        sceneView = null
        breakOverlay = null
        breakFinishedUiShown = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        exitFocusMode()
        donePromptVisible = true
        var handled = false
        val sessionTask = Prefs.pendingBreakTask(this)
        val initialDone = Prefs.isPendingBreakTaskDone(this)
        val dark = sessionIsDark()
        val host = FrameLayout(this)
        if (dark) {
            host.background = SessionBackdropDrawable()
        } else {
            host.setBackgroundColor(Color.parseColor("#E9EEE2"))
        }
        val canExtendFocus = !Prefs.isPendingBreakFromFlow(this)
        var chosenBreakMinutes = plan.minutes
        val view = SessionDoneView(
            this,
            plan.minutes,
            plan.isLong,
            onStartBreak = {
                if (handled) return@SessionDoneView
                handled = true
                Prefs.clearPendingBreak(this)
                val effectiveLong = plan.isLong && chosenBreakMinutes >= 15
                val breakEnd = Prefs.startBreak(this, chosenBreakMinutes, effectiveLong)
                SessionAlarm.scheduleBreak(this, breakEnd)
                GatekeeperService.instance?.ensureTickerRunning()
                showBreakScreen()
            },
            onSkip = {
                if (handled) return@SessionDoneView
                handled = true
                Prefs.clearPendingBreak(this)
                renderSetup()
            },
            sessionTask = sessionTask,
            initialTaskDone = initialDone,
            onTaskDoneChange = { done ->
                Prefs.setPendingBreakTaskDone(this, done)
            },
            onNextTaskChange = { nextTask ->
                Prefs.setContinueTask(this, nextTask)
            },
            onBreakMinutesChange = { mins ->
                chosenBreakMinutes = mins
            },
            darkMode = dark,
            onExtendFocus = if (canExtendFocus) {
                {
                    if (handled) return@SessionDoneView
                    val newEnd = Prefs.extendCompletedSession(this, 5)
                    if (newEnd > 0L) {
                        handled = true
                        SessionAlarm.schedule(this, newEnd)
                        DndSync.sync(this, shouldBeActive = true)
                        GatekeeperService.instance?.ensureTickerRunning()
                        renderActive()
                    } else {
                        handled = true
                        renderSetup()
                    }
                }
            } else {
                null
            }
        )
        host.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(host)
        Ui.applyStatusBarInset(host)
        showDispatchMoment(host)
    }

    private fun showDispatchMoment(host: FrameLayout) {
        val pending = ArchiveStore.pendingCount(this)
        val (lastAt, lastLabel) = ArchiveStore.lastEarnedSummary(this)
        if (pending <= 0 || System.currentTimeMillis() - lastAt > 180_000L) return
        val dark = sessionIsDark()
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                Color.parseColor(if (dark) "#211E14" else "#F7F0DE"),
                Ui.dpf(this@SessionActivity, 99f),
                Ui.GOLD_BORDER,
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 8), Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 8))
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                startActivity(Intent(this@SessionActivity, DispatchActivity::class.java))
            }
            addView(MeridianMarkView(this@SessionActivity, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 24), Ui.dp(this@SessionActivity, 24)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 8)
            })
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                    text = lastLabel.ifBlank { "Sealed Dispatch earned" }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.GOLD)
                }))
                addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                    text = "Tap to tear now \u00B7 or open later ($pending waiting)"
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(if (dark) Color.parseColor("#C2CABA") else Color.parseColor("#52584B"))
                }))
            })
        }
        host.addView(
            chip,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = Ui.dp(this@SessionActivity, 12)
            }
        )
        chip.alpha = 0f
        chip.translationY = -Ui.dpf(this@SessionActivity, 10f)
        chip.animate().alpha(1f).translationY(0f).setDuration(300L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            host.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            host.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    private fun showBreakScreen() {
        if (!Prefs.isBreakActive(this)) {
            if (BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this)) {
                showBreakFinishedAlarmScreen(Prefs.breakAlarmMinutes(this).coerceAtLeast(1))
            } else {
                finishBreak()
            }
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(true)
        DndSync.restoreIfNeeded(this)
        donePromptVisible = false
        breakFinishedUiShown = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        exitFocusMode()
        sceneView?.stopAnimating()
        sceneView = null
        val dark = sessionIsDark()
        val host = FrameLayout(this)
        if (dark) {
            host.background = SessionBackdropDrawable()
        } else {
            host.setBackgroundColor(Color.parseColor("#E9EEE2"))
        }
        val nextMins = Prefs.lastSessionMinutes(this)
        val view = BreakView(
            this,
            Prefs.breakMinutes(this).coerceAtLeast(1),
            Prefs.isLongBreak(this),
            onSkip = { finishBreak() },
            nextSessionMinutes = nextMins,
            onStartNext = {
                handler.removeCallbacks(breakTick)
                BreakAlarmService.stop(this, repostQuietNotification = false)
                SessionAlarm.cancelBreak(this)
                SessionEndNotifier.cancelBreakEnd(this)
                Prefs.endBreak(this)
                breakOverlay = null
                breakFinishedUiShown = false
                startSessionMinutes(Prefs.lastSessionMinutes(this), Prefs.continueTask(this))
            },
            darkMode = dark,
            onStopAlarm = {
                BreakAlarmService.stop(this, repostQuietNotification = false)
                breakOverlay?.setAlarmRinging(false)
            }
        )
        host.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        breakOverlay = view
        setContentView(host)
        view.setLeft(Prefs.breakLeftMs(this))
        handler.post(breakTick)
    }

    private fun showBreakFinishedAlarmScreen(breakMinutes: Int) {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(true)
        DndSync.restoreIfNeeded(this)
        donePromptVisible = false
        breakFinishedUiShown = true
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        exitFocusMode()
        sceneView?.stopAnimating()
        sceneView = null
        val dark = sessionIsDark()
        val host = FrameLayout(this)
        if (dark) {
            host.background = SessionBackdropDrawable()
        } else {
            host.setBackgroundColor(Color.parseColor("#E9EEE2"))
        }
        val nextMins = Prefs.lastSessionMinutes(this)
        val view = BreakView(
            this,
            breakMinutes.coerceAtLeast(1),
            Prefs.isBreakAlarmLong(this),
            onSkip = { finishBreak() },
            nextSessionMinutes = nextMins,
            onStartNext = {
                handler.removeCallbacks(breakTick)
                BreakAlarmService.stop(this, repostQuietNotification = false)
                SessionAlarm.cancelBreak(this)
                SessionEndNotifier.cancelBreakEnd(this)
                Prefs.endBreak(this)
                breakOverlay = null
                breakFinishedUiShown = false
                startSessionMinutes(Prefs.lastSessionMinutes(this), Prefs.continueTask(this))
            },
            darkMode = dark,
            onStopAlarm = {
                BreakAlarmService.stop(this, repostQuietNotification = false)
                breakOverlay?.setAlarmRinging(false)
            }
        )
        view.showFinished()
        view.setAlarmRinging(BreakAlarmService.isRinging() || Prefs.isBreakAlarmRinging(this))
        host.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        breakOverlay = view
        setContentView(host)
    }

    private fun finishBreak() {
        handler.removeCallbacks(breakTick)
        BreakAlarmService.stop(this, repostQuietNotification = false)
        SessionAlarm.cancelBreak(this)
        SessionEndNotifier.cancelBreakEnd(this)
        Prefs.endBreak(this)
        breakOverlay?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
        breakOverlay = null
        breakFinishedUiShown = false
        renderSetup()
    }

    private fun keepScreenOn(on: Boolean) {
        try {
            if (on) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateActiveDisplay(leftMs: Long, active: Boolean) {
        countdownTv?.text = Ui.formatClock(leftMs)
        subtitleTv?.text = if (active) "left \u00B7 ends ${Ui.formatEndTime(leftMs)}" else "Session paused"

        val totalMs = Prefs.getSessionMinutes(this).coerceAtLeast(1) * 60_000L
        val frac = ((totalMs - leftMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        sceneView?.setProgress(frac)
        val paused = Prefs.isSessionPaused(this)
        sceneView?.setPaused(paused)
        sessionMarkRef?.setProgress(frac)
        sessionMarkRef?.setState(if (paused) MeridianState.PAUSED else MeridianState.ACTIVE)
        barFill?.let { view ->
            val lp = view.layoutParams
            lp.width = (barTotalWidthPx * frac).toInt().coerceAtLeast(Ui.dp(this, 4))
            view.layoutParams = lp
        }
    }

    private fun askNotificationPermissionIfNeeded(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val EXTRA_START_MINUTES = "extra_start_minutes"
        const val EXTRA_START_TASK = "extra_start_task"
        const val EXTRA_START_FLOW = "extra_start_flow"
        private const val HOLD_TO_END_MS = 5_000L
        private const val FLOW_HOLD_TO_FINISH_MS = 2_000L
        private const val AUTO_HIDE_MS = 5_000L
        private const val REQ_NOTIFICATIONS = 4201
        private const val STATE_FOCUS = "session_focus_mode"
    }
}
