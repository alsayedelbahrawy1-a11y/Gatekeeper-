package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

class GatekeeperService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var tickerRunning = false
    private var inTicker = false
    private var lastBlockedPkg: String? = null
    private var lastKickTime: Long = 0L
    private var cachedImePkgs: Set<String> = emptySet()
    private var imeCacheAtMs: Long = 0L

    private var ambientKey: String = SessionSound.OFF
    private var ambientCustomUri: String = ""
    private var ambientVolume: Float = 0.6f
    private var countdownShown = false
    private var countdownPaused = false
    private var countdownText: String = ""

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (inTicker) return@OnSharedPreferenceChangeListener
        if (key == null ||
            key.startsWith("expiry_") ||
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
                var hasActiveUnlock = false

                for (pkg in blocked) {
                    val exp = Prefs.getExpiry(this@GatekeeperService, pkg)
                    if (exp <= 0L) continue

                    if (now < exp) {
                        hasActiveUnlock = true
                    } else {
                        Prefs.clearExpiry(this@GatekeeperService, pkg)
                        if (isScreenInteractive() && isAppVisible(pkg)) {
                            forceExitToHome(pkg)
                        }
                    }
                }

                SessionEndDispatch.alertIfDue(this@GatekeeperService)
                SessionEndDispatch.alertBreakIfDue(this@GatekeeperService)

                syncSessionState()

                if (hasActiveUnlock) {
                    tickerRunning = true
                    handler.postDelayed(this, 1000L)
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

    private fun rescheduleTicker() {
        handler.removeCallbacks(tickerRunnable)
        tickerRunning = false
        handler.removeCallbacks(syncRunnable)
        handler.post(syncRunnable)
        val now = System.currentTimeMillis()
        val anyActive = Prefs.getBlockedPackages(this).any { Prefs.getExpiry(this, it) > now }
        if (anyActive || Prefs.sessionAlertWatch(this)) {
            tickerRunning = true
            handler.post(tickerRunnable)
        }
    }

    private val syncRunnable = Runnable { syncSessionState() }

    private fun syncSessionState() {
        val flowRunning = Prefs.isFlowActive(this) && !Prefs.isBreakActive(this)
        val flowPaused = Prefs.isFlowPaused(this)
        val running = (Prefs.isSessionActive(this) || flowRunning) && !Prefs.isBreakActive(this)
        val paused = Prefs.isSessionPaused(this) || flowPaused

        // جلسة Flow: إشعار تصاعدي هادي (Pause أثناء التشغيل، Resume/Finish عند الإيقاف).
        if (flowRunning || flowPaused) {
            val elapsed = Prefs.flowElapsedMs(this)
            val flowText = if (flowPaused) "flow:${elapsed / 1000L}:p" else "flow:${elapsed / 1000L}"
            DndSync.sync(this, shouldBeActive = flowRunning)
            val wantKeyFlow = if (flowRunning) Prefs.sessionSound(this) else SessionSound.OFF
            val wantCustomFlow = if (wantKeyFlow == SessionSound.CUSTOM) Prefs.soundCustomUri(this) else ""
            if (wantKeyFlow != ambientKey || wantCustomFlow != ambientCustomUri) {
                if (wantKeyFlow == SessionSound.OFF) {
                    SessionSound.stop(immediate = false)
                } else {
                    SessionSound.start(this, wantKeyFlow)
                }
                ambientKey = wantKeyFlow
                ambientCustomUri = wantCustomFlow
            }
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
        val wantVol = Prefs.soundVolume(this)

        if (wantVol != ambientVolume) {
            ambientVolume = wantVol
            SessionSound.setTargetVolume(wantVol)
        }

        if (wantKey != ambientKey || wantCustomUri != ambientCustomUri) {
            if (wantKey == SessionSound.OFF) {
                SessionSound.stop(immediate = false)
            } else {
                SessionSound.start(this, wantKey)
            }
            ambientKey = wantKey
            ambientCustomUri = wantCustomUri
        }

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
            rescheduleTicker()
            return
        }

        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastKickTime < 400L) return
        lastBlockedPkg = pkg
        lastKickTime = now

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

    private fun forceExitToHome(pkg: String) {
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
                startActivity(home)
            }
        }, 350L)
    }

    private fun kickAndPrompt(pkg: String) {
        Prefs.noteBlock(this)
        val appCtx = applicationContext
        val label = Ui.safeAppLabel(this, pkg)
        Thread {
            HistoryStore.recordBlockEvent(appCtx, pkg, label)
        }.start()

        performGlobalAction(GLOBAL_ACTION_HOME)
        handler.postDelayed({ showBlockActivity(pkg) }, 300L)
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
        SessionCountdownNotifier.cancel(this)
        countdownShown = false
        countdownPaused = false
        countdownText = ""
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: GatekeeperService? = null
    }
}
