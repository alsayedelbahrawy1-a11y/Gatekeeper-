package com.alsayed.gatekeeper

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class BlockActivity : Activity() {

    private data class ChatBubble(val fromUser: Boolean, val text: String, val meta: String = "")

    private var targetPkg = ""
    private var appLabel = "App"
    private var requestToken = 0
    private var isSending = false
    private var sendCancelled = false
    private var sendBtnActiveState: Boolean? = null
    private var passMinutes = 0
    private var passReply: String? = null
    private var passIsEmergency = false
    private var pendingPassCheckInId = ""
    private var pendingPassReason = ""
    private var pendingPassGranted = false
    private var pendingPassOfferedAtMs = 0L
    private var draftReason: String = ""
    private var lastError: String? = null
    private var skipFirstResume = false
    private var pendingStampAdvance = false
    private var pendingTearLaunch = false
    private var tearLaunched = false
    private var needsRebuildOnResume = false
    private var needsFinishOnResume = false

    private var pendingVerdict: Prefs.PendingVerdict? = null
    private var stampAnimLock = false
    private var cachedHadithKey = ""
    private var cachedHadith: Hadith.HadithEntry? = null

    private val conversationTurns = ArrayList<GeminiClient.Turn>()
    private val chatMessages = ArrayList<ChatBubble>()
    private var clarificationUsed = false

    private var breathEndsAtMs = 0L
    private var breathTotalMs = BREATH_SHORT_MS
    private var breathPromptText = "Take a calm breath before asking."
    private var breathDone = false
    private var breathRingRef: View? = null
    private var breathPromptRef: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private var holdTimerTv: TextView? = null
    private var holdComposerHint: EditText? = null
    private var sessionTimerTv: TextView? = null
    private var sessionSubtitleTv: TextView? = null
    private var breakTimerTv: TextView? = null

    private var breathBannerRef: LinearLayout? = null
    private var breathLabelRef: TextView? = null
    private var breathFillRef: View? = null
    private var inputRef: EditText? = null
    private var sendBtnRef: FrameLayout? = null
    private var sendIconRef: VectorIconView? = null
    private var pullNudgeAnim: ObjectAnimator? = null

    private fun uiPrefs() = getSharedPreferences("gatekeeper_ui_prefs", Context.MODE_PRIVATE)

    private fun holdKey(pkg: String): String = "hold_until_$pkg"
    private fun holdEscalatedKey(pkg: String): String = "hold_escalated_$pkg"

    private fun getHoldUntil(pkg: String): Long = uiPrefs().getLong(holdKey(pkg), 0L)

    private fun isHoldEscalated(pkg: String): Boolean = uiPrefs().getBoolean(holdEscalatedKey(pkg), false)

    private fun setHoldUntil(pkg: String, untilMs: Long, escalated: Boolean) {
        uiPrefs().edit()
            .putLong(holdKey(pkg), untilMs)
            .putBoolean(holdEscalatedKey(pkg), escalated)
            .apply()
    }

    private fun clearHold(pkg: String) {
        uiPrefs().edit()
            .remove(holdKey(pkg))
            .remove(holdEscalatedKey(pkg))
            .apply()
    }

    private fun isLateNightNow(): Boolean {
        val cal = Calendar.getInstance()
        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return mins >= 23 * 60 + 30 || mins < 5 * 60
    }

    private fun lockScreenIsDark(): Boolean = !Ui.isLight || Prefs.isKeepFocusDarkEnabled(this)

    private fun applyBarsForContent(dark: Boolean) {
        val nav = if (dark) Color.parseColor("#131C16") else Ui.BG
        val bg = if (dark) Color.parseColor("#0F1714") else Ui.BG
        Ui.applyWindowBars(this, dark = dark, navColor = nav, bgColor = bg)
    }

    private fun disabledSendBg(): Int =
        if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#353B31")

    private fun hairlinePx(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    private fun getHadithFor(moment: Hadith.HadithMoment): Hadith.HadithEntry? {
        val key = "$targetPkg|${moment.name}"
        if (cachedHadithKey == key && cachedHadith != null) return cachedHadith
        val entry = Hadith.forMoment(this, moment)
        cachedHadithKey = key
        cachedHadith = entry
        return entry
    }

    private fun completeExpiredSessionIfNeeded(): Boolean {
        val endedAt = Prefs.getSessionEnd(this)
        if (endedAt in 1L..System.currentTimeMillis()) {
            // alertIfDue بياخد الجلسة ويتعامل معاها بشكل ذري، فمش بنكمّل بعده تاني.
            SessionEndDispatch.alertIfDue(this)
            return Prefs.getSessionEnd(this) <= 0L
        }
        return false
    }

    private fun applyComposerEnabledState() {
        val input = inputRef ?: return
        val enabled = !isSending && breathDone
        input.isEnabled = enabled
        input.alpha = if (enabled) 1f else 0.45f
        input.hint = when {
            isSending -> "Reviewing with Gatekeeper..."
            !breathDone -> "Take a breath first..."
            clarificationUsed -> "Answer to clarify..."
            else -> "Write your reason..."
        }
        val hasText = enabled && !input.text.isNullOrBlank()
        sendBtnRef?.isEnabled = enabled
        sendBtnRef?.background = Ui.roundRect(if (hasText) Ui.SAGE else disabledSendBg(), Ui.dpf(this, 24f))
        sendIconRef?.setState(IconKind.ARROW_UP, if (hasText) (if (Ui.isLight) Ui.CREAM else Ui.INK) else Ui.DIM, false, 2.2f)
    }

    private val breathTick = object : Runnable {
        override fun run() {
            val leftMs = breathEndsAtMs - System.currentTimeMillis()
            if (leftMs <= 0L) {
                breathDone = true
                breathBannerRef?.visibility = View.GONE
                applyComposerEnabledState()
                return
            }
            val secs = ((leftMs + 999L) / 1000L).toInt().coerceAtLeast(1)
            breathLabelRef?.text = "Take a breath \u00B7 ${secs}s"
            breathPromptRef?.text = breathPromptText
            val total = breathTotalMs.coerceAtLeast(1000L).toFloat()
            val frac = (1f - (leftMs.toFloat() / total)).coerceIn(0f, 1f)
            (breathFillRef as? UrgeWaveView)?.setProgress(frac)
            val wave = kotlin.math.sin((System.currentTimeMillis() % 3200L) / 3200.0 * Math.PI * 2.0).toFloat()
            val ringScale = 0.86f + (0.5f + 0.5f * wave) * 0.20f
            breathRingRef?.scaleX = ringScale
            breathRingRef?.scaleY = ringScale
            val anchor = breathRingRef ?: breathBannerRef
            if (anchor != null && anchor.isAttachedToWindow) {
                anchor.postOnAnimation(this)
            } else {
                handler.postDelayed(this, 16L)
            }
        }
    }

    private val holdTick = object : Runnable {
        override fun run() {
            val leftMs = getHoldUntil(targetPkg) - System.currentTimeMillis()
            if (leftMs <= 0L) {
                clearHold(targetPkg)
                buildScreen()
                return
            }
            val clock = Ui.formatClockShort(leftMs)
            holdTimerTv?.text = clock
            holdComposerHint?.hint = "Hold active \u00B7 try again in $clock"
            handler.postDelayed(this, 1000L)
        }
    }

    private val sessionTick = object : Runnable {
        override fun run() {
            if (completeExpiredSessionIfNeeded()) {
                buildScreen()
                return
            }
            val flowActive = Prefs.isFlowActive(this@BlockActivity)
            val flowPaused = Prefs.isFlowPaused(this@BlockActivity)
            if (flowActive || flowPaused) {
                sessionTimerTv?.text = Ui.formatClock(Prefs.flowElapsedMs(this@BlockActivity))
                sessionSubtitleTv?.text = if (flowActive) "Flow session active" else "Flow session paused"
                if (flowActive) {
                    handler.postDelayed(this, 1000L)
                }
                return
            }
            val active = Prefs.isSessionActive(this@BlockActivity)
            val paused = Prefs.isSessionPaused(this@BlockActivity)
            if (!active && !paused) {
                buildScreen()
                return
            }
            val left = if (active) Prefs.sessionLeftMs(this@BlockActivity) else Prefs.pausedLeftMs(this@BlockActivity)
            if (active && left <= 0L) {
                SessionEndDispatch.alertIfDue(this@BlockActivity)
                buildScreen()
                return
            }
            sessionTimerTv?.text = Ui.formatClock(left)
            sessionSubtitleTv?.text = if (active) "Focus session active" else "Session paused"
            if (active) {
                handler.postDelayed(this, left.coerceIn(50L, 1000L))
            }
        }
    }

    private val breakTick = object : Runnable {
        override fun run() {
            val left = Prefs.breakLeftMs(this@BlockActivity)
            if (left <= 0L) {
                // البريك بيخلص وإحنا واقفين على شاشة الحجب: لازم النغمة والاهتزاز والإشعار زي أي مسار تاني.
                SessionEndDispatch.alertBreakIfDue(this@BlockActivity)
                buildScreen()
                return
            }
            breakTimerTv?.text = Ui.formatClock(left)
            handler.postDelayed(this, left.coerceIn(50L, 1000L))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incomingPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        if (incomingPkg.isBlank()) {
            finish()
            return
        }
        if (Prefs.isUnlocked(this, incomingPkg) &&
            !Prefs.isAnySessionLive(this) && !Prefs.isBreakActive(this) && Prefs.pendingBreakPlan(this) == null
        ) {
            targetPkg = incomingPkg
            launchUnlockedApp()
            return
        }
        Ui.applyTheme(this)
        val restoreMatches = savedInstanceState != null &&
            savedInstanceState.getString(STATE_PKG, "") == incomingPkg
        resetAndRead(intent, runBreath = !restoreMatches)
        if (restoreMatches && savedInstanceState != null) {
            restoreUiState(savedInstanceState)
        }
        buildScreen()
        skipFirstResume = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PKG, targetPkg)
        outState.putBooleanArray(STATE_CHAT_FROM, BooleanArray(chatMessages.size) { chatMessages[it].fromUser })
        outState.putStringArrayList(STATE_CHAT_TEXT, ArrayList(chatMessages.map { it.text }))
        outState.putStringArrayList(STATE_CHAT_META, ArrayList(chatMessages.map { it.meta }))
        outState.putBooleanArray(STATE_TURN_FROM, BooleanArray(conversationTurns.size) { conversationTurns[it].fromUser })
        outState.putStringArrayList(STATE_TURN_TEXT, ArrayList(conversationTurns.map { it.text }))
        outState.putStringArrayList(STATE_TURN_PARTS, ArrayList(conversationTurns.map { it.rawPartsJson ?: "" }))
        outState.putBoolean(STATE_CLARIFY_USED, clarificationUsed)
        outState.putString(STATE_DRAFT, draftReason)
        outState.putString(STATE_ERROR, lastError)
        outState.putInt(STATE_PASS_MIN, passMinutes)
        outState.putString(STATE_PASS_REPLY, passReply)
        outState.putBoolean(STATE_PASS_EMERG, passIsEmergency)
        outState.putString(STATE_PASS_CHECKIN_ID, pendingPassCheckInId)
        outState.putString(STATE_PASS_REASON, pendingPassReason)
        outState.putBoolean(STATE_PASS_GRANTED, pendingPassGranted)
        outState.putLong(STATE_PASS_OFFERED_AT, pendingPassOfferedAtMs)
        outState.putBoolean(STATE_BREATH_DONE, breathDone)
        outState.putLong(STATE_BREATH_END, breathEndsAtMs)
        outState.putLong(STATE_BREATH_TOTAL, breathTotalMs)
        outState.putString(STATE_BREATH_PROMPT, breathPromptText)
    }

    private fun restoreUiState(state: Bundle) {
        val chatFrom = state.getBooleanArray(STATE_CHAT_FROM)
        val chatText = state.getStringArrayList(STATE_CHAT_TEXT)
        val chatMeta = state.getStringArrayList(STATE_CHAT_META)
        if (chatFrom != null && chatText != null) {
            chatMessages.clear()
            val count = minOf(chatFrom.size, chatText.size)
            for (i in 0 until count) {
                chatMessages.add(ChatBubble(chatFrom[i], chatText[i] ?: "", chatMeta?.getOrNull(i) ?: ""))
            }
        }
        val turnFrom = state.getBooleanArray(STATE_TURN_FROM)
        val turnText = state.getStringArrayList(STATE_TURN_TEXT)
        val turnParts = state.getStringArrayList(STATE_TURN_PARTS)
        if (turnFrom != null && turnText != null) {
            conversationTurns.clear()
            val count = minOf(turnFrom.size, turnText.size)
            for (i in 0 until count) {
                val rawParts = turnParts?.getOrNull(i)?.takeIf { it.isNotBlank() }
                conversationTurns.add(GeminiClient.Turn(turnFrom[i], turnText[i] ?: "", rawParts))
            }
        }
        clarificationUsed = state.getBoolean(STATE_CLARIFY_USED, false)
        draftReason = state.getString(STATE_DRAFT, "") ?: ""
        lastError = state.getString(STATE_ERROR, null)
        val savedPassMin = state.getInt(STATE_PASS_MIN, 0)
        val savedPassReply = state.getString(STATE_PASS_REPLY, null)
        val savedGranted = state.getBoolean(STATE_PASS_GRANTED, false)
        val savedOfferedAt = state.getLong(STATE_PASS_OFFERED_AT, 0L)
        val untornStillValid = !savedGranted &&
            (savedOfferedAt <= 0L || System.currentTimeMillis() - savedOfferedAt <= UNTORN_PASS_TTL_MS)
        if (savedPassMin > 0 && savedPassReply != null &&
            (untornStillValid || (savedGranted && Prefs.isUnlocked(this, targetPkg)))
        ) {
            passMinutes = savedPassMin
            passReply = savedPassReply
            passIsEmergency = state.getBoolean(STATE_PASS_EMERG, false)
            pendingPassCheckInId = state.getString(STATE_PASS_CHECKIN_ID, "") ?: ""
            pendingPassReason = state.getString(STATE_PASS_REASON, "") ?: ""
            pendingPassGranted = savedGranted
            pendingPassOfferedAtMs = savedOfferedAt
        } else {
            passMinutes = 0
            passReply = savedPassReply.takeIf { getHoldUntil(targetPkg) > System.currentTimeMillis() }
            passIsEmergency = false
            pendingPassCheckInId = ""
            pendingPassReason = ""
            pendingPassGranted = false
            pendingPassOfferedAtMs = 0L
        }
        breathDone = state.getBoolean(STATE_BREATH_DONE, breathDone)
        breathEndsAtMs = state.getLong(STATE_BREATH_END, breathEndsAtMs)
        breathTotalMs = state.getLong(STATE_BREATH_TOTAL, breathTotalMs)
        breathPromptText = state.getString(STATE_BREATH_PROMPT, breathPromptText) ?: breathPromptText
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incomingPkg = intent.getStringExtra(EXTRA_PACKAGE) ?: ""
        if (incomingPkg.isNotBlank() && Prefs.isUnlocked(this, incomingPkg) &&
            !Prefs.isAnySessionLive(this) && !Prefs.isBreakActive(this) && Prefs.pendingBreakPlan(this) == null
        ) {
            targetPkg = incomingPkg
            launchUnlockedApp()
            return
        }
        resetAndRead(intent)
        if (targetPkg.isBlank()) {
            finish()
            return
        }
        buildScreen()
        skipFirstResume = true
    }

    override fun onResume() {
        super.onResume()
        isResumedForeground = true
        foregroundPkg = targetPkg
        markLaunching(targetPkg)
        if (skipFirstResume) {
            skipFirstResume = false
            return
        }
        if (needsFinishOnResume) {
            needsFinishOnResume = false
            finish()
            return
        }
        handler.removeCallbacks(holdTick)
        handler.removeCallbacks(sessionTick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(breathTick)
        // رجعنا للشاشة بعد ما البريك خلص وهو في الخلفية: بنطلّق نهايته بدل ما تسكت.
        if (Prefs.getBreakEnd(this) in 1L..System.currentTimeMillis()) {
            SessionEndDispatch.alertBreakIfDue(this)
        }
        if (needsRebuildOnResume) {
            needsRebuildOnResume = false
            buildScreen()
            return
        }

        if (completeExpiredSessionIfNeeded()) {
            buildScreen()
            return
        }

        when {
            sessionTimerTv != null -> {
                when {
                    Prefs.isFlowActive(this) -> handler.post(sessionTick)
                    Prefs.isFlowPaused(this) -> {
                        sessionTimerTv?.text = Ui.formatClock(Prefs.flowElapsedMs(this))
                        sessionSubtitleTv?.text = "Flow session paused"
                    }
                    Prefs.isSessionActive(this) -> handler.post(sessionTick)
                    Prefs.isSessionPaused(this) -> {
                        sessionTimerTv?.text = Ui.formatClock(Prefs.pausedLeftMs(this))
                        sessionSubtitleTv?.text = "Session paused"
                    }
                    else -> buildScreen()
                }
            }
            breakTimerTv != null -> {
                if (Prefs.isBreakActive(this)) {
                    handler.post(breakTick)
                } else {
                    SessionEndDispatch.alertBreakIfDue(this)
                    Prefs.endBreak(this)
                    buildScreen()
                }
            }
            holdTimerTv != null -> {
                val leftMs = getHoldUntil(targetPkg) - System.currentTimeMillis()
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || leftMs <= 0L) {
                    if (leftMs <= 0L) clearHold(targetPkg)
                    buildScreen()
                } else {
                    handler.post(holdTick)
                }
            }
            Prefs.isAnySessionLive(this) ||
                Prefs.isBreakActive(this) ||
                Prefs.pendingBreakPlan(this) != null ||
                (targetPkg.isNotBlank() && Prefs.isUnlocked(this, targetPkg)) ||
                getHoldUntil(targetPkg) > System.currentTimeMillis() ||
                (passMinutes > 0 && !pendingPassGranted && pendingPassOfferedAtMs > 0L &&
                    System.currentTimeMillis() - pendingPassOfferedAtMs > UNTORN_PASS_TTL_MS) -> buildScreen()
            !breathDone && breathEndsAtMs > 0L && inputRef != null -> handler.post(breathTick)
        }
    }

    override fun onPause() {
        if (foregroundPkg == targetPkg) {
            isResumedForeground = false
        }
        pullNudgeAnim?.cancel()
        pullNudgeAnim = null
        handler.removeCallbacksAndMessages(null)
        if (pendingStampAdvance) {
            pendingStampAdvance = false
            stampAnimLock = false
            pendingVerdict = null
            scheduleFrictionBreath()
            needsRebuildOnResume = true
        }
        if (pendingTearLaunch) {
            pendingTearLaunch = false
            if (!isFinishing && !isDestroyed && targetPkg.isNotBlank() && Prefs.isUnlocked(this, targetPkg) &&
                !Prefs.isAnySessionLive(this) && !Prefs.isBreakActive(this) && Prefs.pendingBreakPlan(this) == null
            ) {
                launchUnlockedApp()
            } else {
                needsFinishOnResume = true
            }
        }
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Pressing the system Home gesture during an active hold counts as a clean deflection too.
        if (holdTimerTv != null) {
            noteHoldDeflectionIfActive()
        }
    }

    override fun onDestroy() {
        if (foregroundPkg == targetPkg) {
            isResumedForeground = false
            foregroundPkg = ""
        }
        pullNudgeAnim?.cancel()
        pullNudgeAnim = null
        requestToken++
        pendingStampAdvance = false
        pendingTearLaunch = false
        UnblockChallenge.dismissIfFor(this)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHomeAndFinish()
    }

    private fun resetAndRead(intent: Intent?, runBreath: Boolean = true) {
        requestToken++
        handler.removeCallbacksAndMessages(null)
        pendingStampAdvance = false
        pendingTearLaunch = false
        tearLaunched = false
        needsRebuildOnResume = false
        needsFinishOnResume = false
        isSending = false
        sendCancelled = false
        passMinutes = 0
        passReply = null
        passIsEmergency = false
        pendingPassCheckInId = ""
        pendingPassReason = ""
        pendingPassGranted = false
        pendingPassOfferedAtMs = 0L
        draftReason = ""
        lastError = null
        stampAnimLock = false
        cachedHadithKey = ""
        cachedHadith = null
        conversationTurns.clear()
        chatMessages.clear()
        clarificationUsed = false
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        markLaunching(targetPkg)
        appLabel = Ui.safeAppLabel(this, targetPkg)
        pendingVerdict = if (targetPkg.isNotBlank() && !Prefs.isUnlocked(this, targetPkg)) {
            Prefs.getPendingVerdict(this, targetPkg)
        } else {
            null
        }
        if (runBreath) {
            scheduleFrictionBreath()
        }
    }

    private fun scheduleFrictionBreath() {
        if (!Prefs.isBreathPauseEnabled(this)) {
            breathDone = true
            breathEndsAtMs = 0L
            return
        }
        val startedAt = System.currentTimeMillis()
        breathDone = false
        breathTotalMs = BREATH_SHORT_MS
        breathPromptText = "Take a calm breath before asking."
        breathEndsAtMs = startedAt + breathTotalMs
        val appCtx = applicationContext
        val pkg = targetPkg
        val tok = requestToken
        if (pkg.isNotBlank()) {
            Thread {
                val opensToday = try {
                    HistoryStore.appTodayStats(appCtx, pkg).blocks
                } catch (_: Throwable) {
                    1
                }
                val tier = Prefs.appFriction(appCtx, pkg)
                val (targetMs, prompt) = when (tier) {
                    AppFriction.UTILITY -> BREATH_SHORT_MS to "Quick utility check \u2014 state one clear action."
                    AppFriction.DEEP -> maxOf(10_000L, if (opensToday >= 6) BREATH_LONG_MS else 10_000L) to
                        "Deep friction app \u2014 notice the urge rise and fall."
                    AppFriction.STANDARD -> when {
                        opensToday >= 6 -> BREATH_LONG_MS to "Still want to open $appLabel right now?"
                        opensToday >= 3 -> BREATH_MID_MS to "You have checked this a few times today. Pause for a moment."
                        else -> BREATH_SHORT_MS to "Take a calm breath before asking."
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed || tok != requestToken || breathDone) return@runOnUiThread
                    breathTotalMs = targetMs
                    breathPromptText = prompt
                    breathEndsAtMs = startedAt + targetMs
                    breathPromptRef?.text = prompt
                }
            }.start()
        }
    }

    private fun buildScreen() {
        handler.removeCallbacksAndMessages(null)
        holdTimerTv = null
        holdComposerHint = null
        sessionTimerTv = null
        sessionSubtitleTv = null
        breakTimerTv = null
        breathBannerRef = null
        breathLabelRef = null
        breathFillRef = null
        breathRingRef = null
        breathPromptRef = null
        inputRef = null
        sendBtnRef = null
        sendIconRef = null
        stampAnimLock = false

        completeExpiredSessionIfNeeded()
        if (Prefs.getBreakEnd(this) in 1L..System.currentTimeMillis()) {
            SessionEndDispatch.alertBreakIfDue(this)
        }

        if (Prefs.isAnySessionLive(this)) {
            buildSessionLockScreen()
            return
        }

        if (Prefs.isBreakActive(this)) {
            buildBreakLockScreen()
            return
        }

        if (Prefs.pendingBreakPlan(this) != null) {
            buildPendingBreakLockScreen()
            return
        }

        if (targetPkg.isNotBlank() && Prefs.isUnlocked(this, targetPkg)) {
            launchUnlockedApp()
            return
        }

        val activeCurfew = Prefs.activeGuardWindowNow(this)
        if (activeCurfew != null) {
            buildCurfewLockScreen(activeCurfew)
            return
        }

        val holdLeft = getHoldUntil(targetPkg) - System.currentTimeMillis()
        if (holdLeft > 0L) {
            buildHoldScreen(holdLeft)
            return
        } else if (getHoldUntil(targetPkg) > 0L) {
            clearHold(targetPkg)
        }

        if (passMinutes > 0 && passReply != null) {
            if (!pendingPassGranted && pendingPassOfferedAtMs > 0L &&
                System.currentTimeMillis() - pendingPassOfferedAtMs > UNTORN_PASS_TTL_MS
            ) {
                passMinutes = 0
                passReply = null
                passIsEmergency = false
                pendingPassCheckInId = ""
                pendingPassReason = ""
                pendingPassOfferedAtMs = 0L
                android.widget.Toast.makeText(
                    this,
                    "Pass expired before tearing \u2014 please check in again.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                buildPassScreen(passMinutes, passReply!!, passIsEmergency)
                return
            }
        }

        val pending = pendingVerdict
        if (pending != null && !Prefs.isUnlocked(this, targetPkg)) {
            buildVerdictStampScreen(pending)
            return
        }

        buildInputScreen()
    }

    private class UrgeWaveView(context: Context, private val waveColor: Int) : View(context) {
        private var progress = 0f
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = Ui.dpf(context, 1.8f); strokeCap = Paint.Cap.ROUND; color = waveColor
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = Ui.dpf(context, 1.0f); color = Color.argb(64, Color.red(waveColor), Color.green(waveColor), Color.blue(waveColor))
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = waveColor }
        private val path = Path()

        fun setProgress(frac: Float) {
            progress = frac.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 4f || h <= 4f) return
            val baseY = h * 0.78f; val amp = h * 0.56f
            path.reset()
            var x = 0f
            while (x <= w) {
                val u = (x / w).coerceIn(0f, 1f)
                val crest = kotlin.math.sin(u * Math.PI).toFloat()
                val y = baseY - crest * crest * amp
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 4f
            }
            canvas.drawPath(path, bgPaint)
            val endX = w * progress
            if (endX > 2f) {
                path.reset(); x = 0f
                while (x <= endX) {
                    val u = (x / w).coerceIn(0f, 1f)
                    val crest = kotlin.math.sin(u * Math.PI).toFloat()
                    val y = baseY - crest * crest * amp
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += 4f
                }
                canvas.drawPath(path, linePaint)
                val cu = progress.coerceIn(0f, 1f)
                val cs = kotlin.math.sin(cu * Math.PI).toFloat()
                canvas.drawCircle(endX, baseY - cs * cs * amp, Ui.dpf(context, 3.2f), dotPaint)
            }
        }
    }

    private class PulsingDotsView(context: Context, dotColor: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        private var phase = 0f
        private var anim: ValueAnimator? = null

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(Ui.dp(context, 30), Ui.dp(context, 12))
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            anim?.cancel()
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1200L
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            anim?.cancel()
            anim = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val rBase = Ui.dpf(context, 2.8f)
            val cy = height * 0.5f
            val step = Ui.dpf(context, 9.5f)
            val startX = width * 0.5f - step
            for (i in 0 until 3) {
                val shifted = (phase - i * 0.18f + 1f) % 1f
                val pulse = if (shifted < 0.55f) kotlin.math.sin((shifted / 0.55f) * Math.PI).toFloat() else 0f
                paint.alpha = (64 + pulse * 191f).toInt().coerceIn(0, 255)
                canvas.drawCircle(startX + i * step, cy, rBase * (0.82f + pulse * 0.28f), paint)
            }
        }
    }

    private fun buildTopBar(): LinearLayout {
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10))
        }

        topBar.addView(
            Ui.circleIconButton(this, IconKind.CLOSE, sizeDp = 40, iconDp = 17) { goHomeAndFinish() },
            LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
        )

        val appPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 99f), Ui.LINE_STRONG, hairlinePx())
            setPadding(Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 6))
            addView(ImageView(this@BlockActivity).apply {
                setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 20)).apply {
                marginEnd = Ui.dp(this@BlockActivity, 8)
            })
            addView(Ui.singleLineEllipsize(TextView(this@BlockActivity).apply {
                text = "$appLabel \u00B7 Blocked"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.TEXT)
            }))
        }
        val pillHost = FrameLayout(this).apply {
            addView(appPill, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        topBar.addView(pillHost, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = Ui.dp(this@BlockActivity, 8)
            marginEnd = Ui.dp(this@BlockActivity, 8)
        })
        topBar.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        return topBar
    }

    private fun buildHadithMomentCard(entry: Hadith.HadithEntry, tagLabel: String): LinearLayout {
        val cardBg = if (Ui.isLight) Ui.SURFACE else Color.parseColor("#EB141713")
        val cardBorder = if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#33C6D5B0")
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(cardBg, Ui.dpf(this@BlockActivity, 18f), cardBorder, hairlinePx())
            clipToOutline = true
        }
        card.addView(View(this).apply {
            setBackgroundColor(Ui.SAGE)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 2).coerceAtLeast(2)))

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 14))
        }

        inner.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 8))
            addView(Ui.capsLabel(this@BlockActivity, tagLabel, Ui.SAGE, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.capsLabel(this@BlockActivity, "Reminder", Ui.DIM, 9.5f))
        })

        val bodyText = if (entry.arabic.isNotBlank()) {
            "قال النبي \uFDFA: \"${entry.arabic}\""
        } else {
            entry.display
        }
        inner.addView(TextView(this).apply {
            text = bodyText
            typeface = Ui.ARABIC_SERIF
            textSize = 16f
            setTextColor(Ui.TEXT)
            setLineSpacing(Ui.dpf(this@BlockActivity, 4f), 1.3f)
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.END
        })

        val src = Hadith.sourceLine(entry)
        if (src.isNotBlank()) {
            inner.addView(Ui.divider(this, 9))
            inner.addView(TextView(this).apply {
                text = src
                typeface = Ui.ARABIC_SERIF
                textSize = 12f
                setTextColor(Ui.MUTED)
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = Gravity.END
            })
        }

        card.addView(inner)
        return card
    }

    private fun buildVerdictStampScreen(verdict: Prefs.PendingVerdict) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.25f)
        }

        outer.addView(buildTopBar())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = Ui.dpf(this@BlockActivity, 20f)
            setColor(Ui.TICKET_BG)
            setStroke(
                hairlinePx(),
                Ui.TICKET_DIV,
                Ui.dpf(this@BlockActivity, 5f),
                Ui.dpf(this@BlockActivity, 4f)
            )
        }

        val cardHost = FrameLayout(this).apply {
            background = cardBg
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val cardContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18))
        }

        val timeFmt = SimpleDateFormat("h:mm a", Locale.US).format(Date(verdict.grantedAtMs))
        cardContent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.capsLabel(this@BlockActivity, "Previous Pass", Ui.TICKET_MUTED, 10.5f),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                text = "$timeFmt \u00B7 ${verdict.minutes}m"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.TICKET_MUTED)
            }))
        })

        val shownReason = verdict.reason.ifBlank { "No reason recorded" }
        val quoteBg = if (Ui.isLight) Color.argb(26, 243, 239, 226) else Color.parseColor("#1216180F")
        cardContent.addView(TextView(this).apply {
            text = "\u201C$shownReason\u201D"
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            setTextColor(Ui.TICKET_FG)
            setLineSpacing(Ui.dpf(this@BlockActivity, 2f), 1.18f)
            background = Ui.roundRect(quoteBg, Ui.dpf(this@BlockActivity, 12f))
            setPadding(Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 10))
            Ui.applySmartDirection(this, shownReason)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 12)
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            }
        })

        cardContent.addView(TextView(this).apply {
            text = "Did you stick to it?"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TICKET_FG)
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 12))
        })

        val stampOverlayBg = if (Ui.isLight) Color.parseColor("#EC191D16") else Color.parseColor("#ECEAE4D2")
        val stampOverlay = TextView(this).apply {
            text = "DONE"
            typeface = Ui.MONO
            textSize = 12f
            letterSpacing = 0.14f
            setTextColor(Ui.TICKET_GREEN)
            background = Ui.roundRect(stampOverlayBg, Ui.dpf(this@BlockActivity, 6f), Ui.TICKET_GREEN, Ui.dp(this@BlockActivity, 2).coerceAtLeast(2))
            setPadding(Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 4), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 4))
            rotation = -12f
            alpha = 0f
            scaleX = 1.6f
            scaleY = 1.6f
        }

        fun makeStampBtn(label: String, outcome: String, fg: Int, border: Int, bg: Int): TextView {
            return Ui.fitSingleLine(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(fg)
                background = Ui.rippleRect(this@BlockActivity, bg, 14f, border, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 8), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 8), Ui.dp(this@BlockActivity, 12))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (stampAnimLock) return@setOnClickListener
                    stampAnimLock = true
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    IconAnim.tapBounce(this)

                    stampOverlay.text = when (outcome) {
                        HistoryStore.OUTCOME_DONE -> "DONE \u2713"
                        HistoryStore.OUTCOME_CUTOFF -> "CUTOFF"
                        else -> "DRIFTED"
                    }
                    stampOverlay.setTextColor(fg)
                    stampOverlay.background = Ui.roundRect(stampOverlayBg, Ui.dpf(this@BlockActivity, 6f), border, Ui.dp(this@BlockActivity, 2).coerceAtLeast(2))
                    stampOverlay.animate()
                        .alpha(0.95f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(210L)
                        .setInterpolator(OvershootInterpolator(1.6f))
                        .start()

                    Prefs.clearPendingVerdict(this@BlockActivity, verdict.pkg)
                    pendingVerdict = null
                    pendingStampAdvance = true
                    val appCtx = applicationContext
                    val id = verdict.checkInId
                    Thread {
                        HistoryStore.updateCheckInOutcome(appCtx, id, outcome)
                    }.start()

                    handler.postDelayed({
                        pendingStampAdvance = false
                        if (isFinishing || isDestroyed) return@postDelayed
                        stampAnimLock = false
                        scheduleFrictionBreath()
                        buildScreen()
                    }, 560L)
                }
            }, 10, 13)
        }

        val doneFg = Ui.TICKET_GREEN
        val cutoffFg = if (Ui.isLight) Color.parseColor("#E2BE78") else Color.parseColor("#6A5328")
        val driftFg = Ui.TICKET_HOLD
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                makeStampBtn("Done \u2713", HistoryStore.OUTCOME_DONE, doneFg, doneFg, Color.argb(30, Color.red(doneFg), Color.green(doneFg), Color.blue(doneFg))),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 6) }
            )
            addView(
                makeStampBtn("Cutoff", HistoryStore.OUTCOME_CUTOFF, cutoffFg, cutoffFg, Color.argb(30, Color.red(cutoffFg), Color.green(cutoffFg), Color.blue(cutoffFg))),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = Ui.dp(this@BlockActivity, 3)
                    marginEnd = Ui.dp(this@BlockActivity, 3)
                }
            )
            addView(
                makeStampBtn("Drifted", HistoryStore.OUTCOME_DRIFTED, driftFg, driftFg, Color.argb(30, Color.red(driftFg), Color.green(driftFg), Color.blue(driftFg))),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(this@BlockActivity, 6) }
            )
        }
        cardContent.addView(btnRow)

        cardHost.addView(cardContent)
        cardHost.addView(
            stampOverlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
                marginEnd = Ui.dp(this@BlockActivity, 14)
            }
        )
        list.addView(cardHost)

        list.addView(TextView(this).apply {
            text = "Honest tracking helps Gatekeeper judge future requests fairly \u2014 admitting a drift is never punished harshly."
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setLineSpacing(Ui.dpf(this@BlockActivity, 2f), 1.15f)
            setPadding(Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 12), 0)
        })

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(buildDisabledComposer("Stamp previous pass to continue"))

        setContentView(outer)
        applyBarsForContent(!Ui.isLight)
        Ui.applyStatusBarInset(outer)
    }

    private fun gatekeeperBubble(text: String, meta: String = ""): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@BlockActivity, 5), 0, Ui.dp(this@BlockActivity, 5))
            addView(TextView(this@BlockActivity).apply {
                this.text = text
                typeface = Ui.SANS
                textSize = 14.5f
                setTextColor(Ui.TEXT)
                setLineSpacing(Ui.dpf(this@BlockActivity, 3f), 1.18f)
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 16f), Ui.LINE, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11))
                maxWidth = (Ui.usableWidthPx(this@BlockActivity) * 0.84f).toInt()
                Ui.applySmartDirection(this, text)
            })
            if (meta.isNotBlank()) {
                addView(TextView(this@BlockActivity).apply {
                    this.text = meta
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(Ui.DIM)
                    setPadding(Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 4), 0, 0)
                })
            }
        }
    }

    private fun userBubble(text: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@BlockActivity, 5), 0, Ui.dp(this@BlockActivity, 5))
            addView(TextView(this@BlockActivity).apply {
                this.text = text
                typeface = Ui.SANS_MEDIUM
                textSize = 14.5f
                setTextColor(Ui.USER_BUBBLE_FG)
                setLineSpacing(Ui.dpf(this@BlockActivity, 2f), 1.15f)
                background = Ui.roundRect(Ui.USER_BUBBLE_BG, Ui.dpf(this@BlockActivity, 18f))
                setPadding(Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11))
                maxWidth = (Ui.usableWidthPx(this@BlockActivity) * 0.82f).toInt()
                Ui.applySmartDirection(this, text)
            })
        }
    }

    private fun errorBubble(text: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@BlockActivity, 5), 0, Ui.dp(this@BlockActivity, 5))
            addView(TextView(this@BlockActivity).apply {
                this.text = text
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.RED)
                setLineSpacing(Ui.dpf(this@BlockActivity, 3f), 1.15f)
                background = Ui.roundRect(Ui.ERROR_BG, Ui.dpf(this@BlockActivity, 18f), Ui.ERROR_LINE, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11))
                maxWidth = (Ui.usableWidthPx(this@BlockActivity) * 0.84f).toInt()
                Ui.applySmartDirection(this, text)
            })
        }
    }

    private fun buildSessionLockScreen() {
        val dark = lockScreenIsDark()
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = if (dark) {
                SessionBackdropDrawable()
            } else {
                AmbientBackgroundDrawable(Color.parseColor("#DBE5D0"), Color.parseColor("#E9EEE2"), 0.36f)
            }
            setPadding(
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 14 else 24),
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 16 else 26)
            )
        }

        val titleCol = if (dark) Ui.CREAM else Color.parseColor("#16180F")
        val subCol = if (dark) Color.parseColor("#C7D0BF") else Color.parseColor("#52584B")
        val sageCol = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        val markMode = if (dark) MeridianColorMode.DARK else MeridianColorMode.LIGHT
        val flowLive = Prefs.isFlowActive(this@BlockActivity) || Prefs.isFlowPaused(this@BlockActivity)
        val markState = when {
            flowLive && Prefs.isFlowActive(this@BlockActivity) -> MeridianState.FLOW
            Prefs.isSessionActive(this@BlockActivity) -> MeridianState.ACTIVE
            else -> MeridianState.PAUSED
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val markSizeDp = if (isLand) 48 else 64
        val icoSizeDp = if (isLand) 36 else 44
        centerCol.addView(
            MeridianMarkView(this, markState, 0.72f, colorMode = markMode),
            LinearLayout.LayoutParams(Ui.dp(this, markSizeDp), Ui.dp(this, markSizeDp)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
            }
        )
        centerCol.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, icoSizeDp), Ui.dp(this, icoSizeDp)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
        })
        centerCol.addView(Ui.capsLabel(this, "Session Lock", sageCol))

        sessionSubtitleTv = Ui.noBreak(TextView(this).apply {
            text = when {
                flowLive && Prefs.isFlowActive(this@BlockActivity) -> "Flow session active"
                flowLive -> "Flow session paused"
                Prefs.isSessionActive(this@BlockActivity) -> "Focus session active"
                else -> "Session paused"
            }
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, if (isLand) 6 else 10), 0, Ui.dp(this@BlockActivity, if (isLand) 6 else 14))
        })
        centerCol.addView(sessionSubtitleTv)

        sessionTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = if (isLand) 46f else 60f
            fontFeatureSettings = "tnum"
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            val left = if (Prefs.isSessionActive(this@BlockActivity)) Prefs.sessionLeftMs(this@BlockActivity) else Prefs.pausedLeftMs(this@BlockActivity)
            text = if (flowLive) Ui.formatClock(Prefs.flowElapsedMs(this@BlockActivity)) else Ui.formatClock(left)
        }
        centerCol.addView(sessionTimerTv)

        centerCol.addView(TextView(this).apply {
            text = if (flowLive) {
                "$appLabel cannot be opened during a Flow session."
            } else {
                "$appLabel cannot be opened during a Focus session."
            }
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(subCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 8), 0, Ui.dp(this@BlockActivity, 16))
        })
        scroll.addView(centerCol)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildLockHomeButton(dark), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)).apply {
            topMargin = Ui.dp(this@BlockActivity, 8)
        })

        setContentView(root)
        applyBarsForContent(dark)
        Ui.applyStatusBarInset(root)
        handler.post(sessionTick)
    }


    private fun buildBreakLockScreen() {
        val dark = lockScreenIsDark()
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = if (dark) {
                SessionBackdropDrawable()
            } else {
                AmbientBackgroundDrawable(Color.parseColor("#DBE5D0"), Color.parseColor("#E9EEE2"), 0.36f)
            }
            setPadding(
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 14 else 24),
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 14 else 26)
            )
        }

        val titleCol = if (dark) Ui.CREAM else Color.parseColor("#16180F")
        val subCol = if (dark) Color.parseColor("#C7D0BF") else Color.parseColor("#52584B")
        val sageCol = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        val markMode = if (dark) MeridianColorMode.DARK else MeridianColorMode.LIGHT

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val markSizeDp = if (isLand) 48 else 64
        val icoSizeDp = if (isLand) 36 else 44
        centerCol.addView(
            MeridianMarkView(this, MeridianState.BREAK, 0.72f, colorMode = markMode),
            LinearLayout.LayoutParams(Ui.dp(this, markSizeDp), Ui.dp(this, markSizeDp)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
            }
        )
        centerCol.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, icoSizeDp), Ui.dp(this, icoSizeDp)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
        })

        val minutes = Prefs.breakMinutes(this).coerceAtLeast(1)
        centerCol.addView(Ui.capsLabel(this, if (Prefs.isLongBreak(this)) "Long break" else "Break", sageCol))

        centerCol.addView(TextView(this).apply {
            text = "$minutes minute break"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, if (isLand) 6 else 10), 0, Ui.dp(this@BlockActivity, if (isLand) 6 else 14))
        })

        breakTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = if (isLand) 46f else 60f
            fontFeatureSettings = "tnum"
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            text = Ui.formatClock(Prefs.breakLeftMs(this@BlockActivity))
        }
        centerCol.addView(breakTimerTv)

        centerCol.addView(TextView(this).apply {
            text = "$appLabel stays locked during the break."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(subCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 8), 0, Ui.dp(this@BlockActivity, 14))
        })

        scroll.addView(centerCol)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildLockHomeButton(dark), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)).apply {
            topMargin = Ui.dp(this@BlockActivity, 8)
        })
        root.addView(Ui.ghostButton(this, "Skip break", subCol) {
            BreakAlarmService.stop(this@BlockActivity, repostQuietNotification = false)
            SessionAlarm.cancelBreak(this@BlockActivity)
            SessionEndNotifier.cancelBreakEnd(this@BlockActivity)
            Prefs.endBreak(this@BlockActivity)
            AwarenessWidgets.refreshAll(this@BlockActivity)
            buildScreen()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@BlockActivity, 6)
        })

        setContentView(root)
        applyBarsForContent(dark)
        Ui.applyStatusBarInset(root)
        handler.post(breakTick)
    }

    private fun buildPendingBreakLockScreen() {
        val dark = lockScreenIsDark()
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = if (dark) {
                SessionBackdropDrawable()
            } else {
                AmbientBackgroundDrawable(Color.parseColor("#DBE5D0"), Color.parseColor("#E9EEE2"), 0.36f)
            }
            setPadding(
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 14 else 24),
                Ui.dp(this@BlockActivity, 24),
                Ui.dp(this@BlockActivity, if (isLand) 14 else 26)
            )
        }

        val titleCol = if (dark) Ui.CREAM else Color.parseColor("#16180F")
        val subCol = if (dark) Color.parseColor("#C7D0BF") else Color.parseColor("#52584B")
        val sageCol = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        val markMode = if (dark) MeridianColorMode.DARK else MeridianColorMode.LIGHT

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val markSizeDp = if (isLand) 48 else 64
        val icoSizeDp = if (isLand) 36 else 44
        centerCol.addView(
            MeridianMarkView(this, MeridianState.COMPLETE, 1f, colorMode = markMode),
            LinearLayout.LayoutParams(Ui.dp(this, markSizeDp), Ui.dp(this, markSizeDp)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
            }
        )
        centerCol.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, icoSizeDp), Ui.dp(this, icoSizeDp)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, if (isLand) 8 else 14)
        })
        centerCol.addView(Ui.capsLabel(this, "Session Complete", sageCol))
        centerCol.addView(TextView(this).apply {
            text = "Break waiting"
            typeface = Ui.SERIF
            textSize = if (isLand) 30f else 36f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 8))
        })
        centerCol.addView(TextView(this).apply {
            text = "$appLabel stays locked until you start or skip your break."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(subCol)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 14))
        })
        scroll.addView(centerCol)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Ui.sageButton(this, "Open Session") {
            val openSession = Intent(this@BlockActivity, SessionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(openSession)
            finish()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)))
        root.addView(buildLockHomeButton(dark), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)).apply {
            topMargin = Ui.dp(this@BlockActivity, 8)
        })

        setContentView(root)
        applyBarsForContent(dark)
        Ui.applyStatusBarInset(root)
    }

    private fun buildCurfewLockScreen(window: GuardWindow) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.25f)
        }
        outer.addView(buildTopBar())
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 24), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 20))
        }
        val endStr = String.format(Locale.US, "%02d:%02d", window.endHour, window.endMin)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.TICKET_BG)
            setPadding(Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 20))
            addView(Ui.capsLabel(this@BlockActivity, window.label, Ui.TICKET_MUTED, 10f))
            addView(TextView(this@BlockActivity).apply {
                text = "Protected window"
                typeface = Ui.SERIF
                textSize = 28f
                setTextColor(Ui.TICKET_FG)
                setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
            })
            addView(TextView(this@BlockActivity).apply {
                text = "$appLabel is locked until $endStr. No check-in review runs during this scheduled window."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.TICKET_MUTED)
            })
        })
        getHadithFor(Hadith.HadithMoment.LATE_NIGHT)?.let { entry ->
            body.addView(buildHadithMomentCard(entry, "Value of time"), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
            })
        }
        scroll.addView(body)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 8), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18))
        }
        footer.addView(Ui.creamButton(this, "Back to Home") { goHomeAndFinish() })
        footer.addView(Ui.ghostButton(this, "Emergency unlock ($EMERGENCY_PASS_MIN min)", Ui.DIM) {
            UnblockChallenge.request(
                this,
                appLabel,
                onPassed = {
                    if (isFinishing || isDestroyed) return@request
                    pendingPassCheckInId = HistoryStore.newCheckInId(targetPkg)
                    pendingPassReason = "Emergency unlock during ${window.label}"
                    pendingPassGranted = false
                    pendingPassOfferedAtMs = System.currentTimeMillis()
                    passMinutes = EMERGENCY_PASS_MIN
                    passReply = "Emergency unlock approved for $EMERGENCY_PASS_MIN minutes."
                    passIsEmergency = true
                    buildPassScreen(EMERGENCY_PASS_MIN, passReply!!, emergency = true)
                },
                eyebrow = "Scheduled guard",
                title = "Emergency unlock for $appLabel",
                description = "$EMERGENCY_PASS_MIN-minute override during ${window.label}.",
                confirmLabel = "Unlock ${EMERGENCY_PASS_MIN}m",
                allowBiometric = false
            )
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@BlockActivity, 6) })
        outer.addView(footer)
        setContentView(outer)
        applyBarsForContent(!Ui.isLight)
        Ui.applyStatusBarInset(outer)
    }

    private fun buildInputScreen() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.25f)
        }

        outer.addView(buildTopBar())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }

        list.addView(gatekeeperBubble("What are you opening $appLabel for?"))

        val blockedCompanions = blockedCompanionsFor(targetPkg)
        if (blockedCompanions.isNotEmpty()) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@BlockActivity, Ui.WARN_BG, 16, Ui.WARN_BORDER)
                setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@BlockActivity, 8)
                }
                addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                    text = "Companion app also blocked"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.AMBER)
                }))
                addView(TextView(this@BlockActivity).apply {
                    text = "$appLabel may launch ${blockedCompanions.joinToString(", ")}, which is still blocked and can bounce you back after a pass."
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@BlockActivity, 2), 0, 0)
                })
            })
        }

        if (Prefs.getApiKey(this).isBlank()) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@BlockActivity, Ui.WARN_BG, 16, Ui.WARN_BORDER)
                setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@BlockActivity, 10)
                }
                addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                    text = "Gemini API key not set"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.AMBER)
                }))
                addView(TextView(this@BlockActivity).apply {
                    text = "Reasons cannot be reviewed until you add a key in Awareness \u2192 Settings \u2192 Gemini API."
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@BlockActivity, 2), 0, 0)
                })
            })
        }

        for (bubble in chatMessages) {
            list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text, bubble.meta))
        }
        if (isSending && draftReason.isNotBlank()) {
            list.addView(userBubble(draftReason))
        }
        lastError?.let {
            // النص لسه في خانة الكتابة (retryText) بعد الفشل، فمفيش فقاعة مكرّرة فوق رسالة الخطأ.
            list.addView(errorBubble(it))
        }

        if (isSending) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
                addView(LinearLayout(this@BlockActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, hairlinePx())
                    setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
                    addView(PulsingDotsView(this@BlockActivity, Ui.SAGE), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 30), Ui.dp(this@BlockActivity, 12)).apply { marginEnd = Ui.dp(this@BlockActivity, 9) })
                    addView(TextView(this@BlockActivity).apply {
                        text = "Reviewing with Gatekeeper..."
                        typeface = Ui.SANS
                        textSize = 13.5f
                        setTextColor(Ui.MUTED)
                    })
                })
                addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                    text = "Cancel"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(Ui.TEXT)
                    background = Ui.rippleRect(this@BlockActivity, Ui.SURFACE_2, 99f, Ui.LINE_STRONG, hairlinePx())
                    setPadding(Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 6))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        sendCancelled = true
                        requestToken++
                        isSending = false
                        lastError = "Cancelled \u2014 edit or send again."
                        buildInputScreen()
                    }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = Ui.dp(this@BlockActivity, 8)
                })
            })
        }

        val showBreath = !breathDone && !isSending && chatMessages.isEmpty() && lastError == null
        if (showBreath) {
            val breathCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@BlockActivity, Ui.SURFACE, 18, Ui.LINE_STRONG)
                setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 14))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@BlockActivity, 16)
                }
            }
            val ringView = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(30, Color.red(Ui.SAGE), Color.green(Ui.SAGE), Color.blue(Ui.SAGE)))
                    setStroke(hairlinePx(), Ui.SAGE)
                }
            }
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val labelTv = TextView(this).apply {
                text = "Take a breath \u00B7 ${(breathTotalMs / 1000L)}s"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.SAGE)
            }
            Ui.noBreak(labelTv)
            val promptTv = TextView(this).apply {
                text = breathPromptText
                typeface = Ui.SANS
                textSize = 12f
                setTextColor(Ui.MUTED)
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            textCol.addView(labelTv)
            textCol.addView(promptTv)
            headerRow.addView(ringView, LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)).apply {
                marginEnd = Ui.dp(this@BlockActivity, 11)
            })
            headerRow.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val waveView = UrgeWaveView(this, Ui.SAGE)
            breathCard.addView(headerRow)
            breathCard.addView(waveView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 36)).apply {
                topMargin = Ui.dp(this@BlockActivity, 10)
            })
            breathCard.addView(TextView(this).apply {
                text = "An urge is a wave \u2014 watch it pass."
                typeface = Ui.SANS
                textSize = 11f
                setTextColor(Ui.DIM)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@BlockActivity, 2), 0, Ui.dp(this@BlockActivity, 10))
            })
            breathCard.addView(Ui.creamButton(this, "Go back") { goHomeAndFinish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)))

            breathBannerRef = breathCard
            breathLabelRef = labelTv
            breathPromptRef = promptTv
            breathRingRef = ringView
            breathFillRef = waveView
            list.addView(breathCard)
        } else if (!breathDone && (chatMessages.isNotEmpty() || lastError != null)) {
            breathDone = true
        }

        if (isLateNightNow() && chatMessages.isEmpty() && lastError == null && !isSending) {
            getHadithFor(Hadith.HadithMoment.LATE_NIGHT)?.let { entry ->
                list.addView(
                    buildHadithMomentCard(entry, "Value of time"),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(this@BlockActivity, 14)
                    }
                )
            }
        }

        scroll.addView(list)
        val fadeWrap = FadeEdgeFrameLayout(this).apply {
            val maxFade = Ui.dpf(this@BlockActivity, 21f)
            addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                topFadePx = (scrollY / Ui.dpf(this@BlockActivity, 24f)).coerceIn(0f, 1f) * maxFade
                val canDown = scroll.canScrollVertically(1)
                bottomFadePx = if (canDown) maxFade else 0f
            }
            post {
                val canDown = scroll.canScrollVertically(1)
                bottomFadePx = if (canDown) maxFade else 0f
            }
        }
        outer.addView(fadeWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 20))
        }

        val retryText = if (lastError != null && !isSending) draftReason else ""
        val input = EditText(this).apply {
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14.5f
            maxLines = 3
            if (retryText.isNotEmpty()) {
                setText(retryText)
                setSelection(text.length)
            }
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, hairlinePx())
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }

        val sendIcon = VectorIconView(this, IconKind.ARROW_UP, Ui.DIM, strokeDp = 2.2f)
        val sendBtn = FrameLayout(this).apply {
            background = Ui.roundRect(disabledSendBg(), Ui.dpf(this@BlockActivity, 24f))
            isClickable = true
            isFocusable = true
            addView(sendIcon, FrameLayout.LayoutParams(Ui.dp(this@BlockActivity, 19), Ui.dp(this@BlockActivity, 19), Gravity.CENTER))
            setOnClickListener {
                val reason = input.text.toString().trim()
                if (isSending || !breathDone || reason.isEmpty()) return@setOnClickListener
                IconAnim.tapBounce(this)
                submitReason(reason)
            }
        }

        inputRef = input
        sendBtnRef = sendBtn
        sendIconRef = sendIcon

        // الشاشة بتتبني من جديد، فالزرار الجديد محتاج يتظبط من أول حرف.
        sendBtnActiveState = null
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !isSending && breathDone && !s.isNullOrBlank()
                // الزرار بيتبني مرة واحدة عند تغيّر الحالة بس، مش مع كل حرف.
                if (sendBtnActiveState != hasText) {
                    sendBtnActiveState = hasText
                    sendBtn.background = Ui.roundRect(if (hasText) Ui.SAGE else disabledSendBg(), Ui.dpf(this@BlockActivity, 24f))
                    sendIcon.setState(IconKind.ARROW_UP, if (hasText) (if (Ui.isLight) Ui.CREAM else Ui.INK) else Ui.DIM, false, 2.2f)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        applyComposerEnabledState()

        composer.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 10) })
        composer.addView(sendBtn, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        outer.addView(composer)

        outer.alpha = 0f
        setContentView(outer)
        applyBarsForContent(!Ui.isLight)
        Ui.applyStatusBarInset(outer)
        Ui.applyImeBottomPadding(composer)
        outer.animate().alpha(1f).setDuration(220L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

        if (showBreath) {
            if (breathEndsAtMs <= System.currentTimeMillis()) {
                breathDone = true
                breathBannerRef?.visibility = View.GONE
                applyComposerEnabledState()
            } else {
                handler.post(breathTick)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildPassScreen(minutes: Int, reply: String, emergency: Boolean) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.25f)
        }

        outer.addView(buildTopBar())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }

        if (!emergency) {
            list.addView(gatekeeperBubble("What are you opening $appLabel for?"))
            for (bubble in chatMessages) {
                list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text))
            }
        } else {
            list.addView(gatekeeperBubble(reply))
        }

        TicketTearAudio.warmUp()

        val ticketH = Ui.dp(this, 142)
        val notchR = Ui.dpf(this, 8f)
        val outerR = Ui.dpf(this, 20f)
        val seamR = Ui.dpf(this, 4f)
        val strokeW = Ui.dpf(this, 0.85f).coerceAtLeast(1f)

        val leftHalfDrawable = object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.TICKET_BG }
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                color = Ui.TICKET_DIV
            }
            private val p = Path()
            private val arcRect = RectF()
            override fun draw(canvas: Canvas) {
                val b = bounds
                val l = b.left.toFloat()
                val t = b.top.toFloat()
                val r = b.right.toFloat()
                val bt = b.bottom.toFloat()
                val midY = t + b.height() * 0.5f
                val lNotch = notchR * 0.72f
                p.reset()
                p.moveTo(l + outerR, t)
                p.lineTo(r - notchR, t)
                arcRect.set(r - notchR, t - notchR, r + notchR, t + notchR)
                p.arcTo(arcRect, 180f, -90f, false)
                p.lineTo(r, bt - notchR)
                arcRect.set(r - notchR, bt - notchR, r + notchR, bt + notchR)
                p.arcTo(arcRect, -90f, -90f, false)
                p.lineTo(l + outerR, bt)
                p.quadTo(l, bt, l, bt - outerR)
                p.lineTo(l, midY + lNotch)
                arcRect.set(l - lNotch, midY - lNotch, l + lNotch, midY + lNotch)
                p.arcTo(arcRect, 90f, -180f, false)
                p.lineTo(l, t + outerR)
                p.quadTo(l, t, l + outerR, t)
                p.close()
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, strokePaint)
            }
            override fun setAlpha(alpha: Int) { fillPaint.alpha = alpha; strokePaint.alpha = alpha }
            override fun setColorFilter(cf: ColorFilter?) { fillPaint.colorFilter = cf }
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }

        val rightHalfDrawable = object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.TICKET_BG }
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                color = Ui.TICKET_DIV
            }
            private val p = Path()
            private val arcRect = RectF()
            override fun draw(canvas: Canvas) {
                val b = bounds
                val l = b.left.toFloat()
                val t = b.top.toFloat()
                val r = b.right.toFloat()
                val bt = b.bottom.toFloat()
                p.reset()
                p.moveTo(l + notchR, t)
                p.lineTo(r - outerR, t)
                p.quadTo(r, t, r, t + outerR)
                p.lineTo(r, bt - outerR)
                p.quadTo(r, bt, r - outerR, bt)
                p.lineTo(l + notchR, bt)
                arcRect.set(l - notchR, bt - notchR, l + notchR, bt + notchR)
                p.arcTo(arcRect, 0f, -90f, false)
                p.lineTo(l, t + notchR)
                arcRect.set(l - notchR, t - notchR, l + notchR, t + notchR)
                p.arcTo(arcRect, 90f, -90f, false)
                p.close()
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, strokePaint)
            }
            override fun setAlpha(alpha: Int) { fillPaint.alpha = alpha; strokePaint.alpha = alpha }
            override fun setColorFilter(cf: ColorFilter?) { fillPaint.colorFilter = cf }
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }

        val tearHost = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ticketH).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val revealPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Ui.SAGE_SOFT, outerR, Ui.SAGE_BORDER, hairlinePx())
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
        }
        val revealTitle = TextView(this).apply {
            text = "Opening $appLabel\u2026"
            typeface = Ui.SERIF
            textSize = 20f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }
        val revealSub = TextView(this).apply {
            text = "$minutes-minute pass \u00B7 auto-closes when timer ends"
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 4), 0, 0)
        }
        revealPanel.addView(revealTitle)
        revealPanel.addView(revealSub)
        tearHost.addView(revealPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val ticketRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }

        val mainPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = leftHalfDrawable
            setPadding(Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16))
        }
        val mainTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mainTopRow.addView(
            Ui.capsLabel(this, if (emergency) "Emergency Pass" else "Pass \u00B7 Valid Now", Ui.TICKET_MUTED, 10f),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val passAppTv = TextView(this).apply {
            text = appLabel
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(Ui.TICKET_MUTED)
        }
        Ui.singleLineEllipsize(passAppTv)
        mainTopRow.addView(passAppTv)
        val passMinTv = TextView(this).apply {
            text = "$minutes min"
            typeface = Ui.SERIF
            textSize = 38f
            setTextColor(Ui.TICKET_FG)
            setPadding(0, Ui.dp(this@BlockActivity, 4), 0, 0)
        }
        Ui.noBreak(passMinTv)
        mainPart.addView(mainTopRow)
        mainPart.addView(passMinTv)

        val pullBg = if (Ui.isLight) Color.parseColor("#2A3025") else Color.parseColor("#E3DCC7")
        val pullCircle = FrameLayout(this).apply {
            background = Ui.roundRect(pullBg, Ui.dpf(this@BlockActivity, 22f), Ui.TICKET_DIV, hairlinePx())
        }
        pullCircle.addView(
            VectorIconView(this, IconKind.ARROW_RIGHT, Ui.TICKET_FG, strokeDp = 2.0f),
            FrameLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17), Gravity.CENTER)
        )
        val pullPctTv = TextView(this).apply {
            text = "DRAG"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.TICKET_MUTED)
        }
        Ui.noBreak(pullPctTv)

        val stubPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rightHalfDrawable
            isClickable = true
            isFocusable = true
        }
        stubPart.addView(Ui.capsLabel(this, "Pull", Ui.TICKET_MUTED, 10f))
        stubPart.addView(pullCircle, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)).apply {
            topMargin = Ui.dp(this@BlockActivity, 7)
            bottomMargin = Ui.dp(this@BlockActivity, 5)
        })
        stubPart.addView(pullPctTv)

        ticketRow.addView(mainPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.72f))
        ticketRow.addView(stubPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.28f))
        tearHost.addView(ticketRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val seamDotCount = 12
        val seamDots = ArrayList<View>(seamDotCount)
        val seamCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        for (i in 0 until seamDotCount) {
            val dot = View(this).apply {
                background = Ui.roundRect(Ui.TICKET_DIV, seamR)
            }
            seamDots.add(dot)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 2).coerceAtLeast(2), 0, 1f).apply {
                topMargin = Ui.dp(this@BlockActivity, 2)
                bottomMargin = Ui.dp(this@BlockActivity, 2)
            }
            seamCol.addView(dot, lp)
        }
        tearHost.addView(seamCol, FrameLayout.LayoutParams(Ui.dp(this, 4), ticketH - Ui.dp(this, 22), Gravity.TOP or Gravity.START).apply {
            topMargin = Ui.dp(this@BlockActivity, 11)
        })
        tearHost.post {
            seamCol.translationX = tearHost.width * 0.72f - seamCol.width * 0.5f
        }

        val maxDragPx = Ui.dpf(this, 108f)
        var startRawX = 0f
        var tearFrac = 0f
        var lastSnappedDots = 0
        var hit30 = false
        var hit60 = false
        var tearCompleted = false

        fun applyTearVisual(f: Float) {
            tearFrac = f.coerceIn(0f, 1f)
            stubPart.translationX = tearFrac * Ui.dpf(this, 76f)
            stubPart.translationY = tearFrac * Ui.dpf(this, 18f)
            stubPart.rotation = tearFrac * 13f
            mainPart.translationX = -tearFrac * Ui.dpf(this, 7f)
            mainPart.rotation = -tearFrac * 1.4f
            pullPctTv.text = if (tearFrac > 0.04f) "${(tearFrac * 100f).toInt()}%" else "DRAG"

            val snapped = (tearFrac * seamDotCount * 1.25f).toInt()
            if (snapped > lastSnappedDots && !tearCompleted) {
                lastSnappedDots = snapped
                TicketTearAudio.playFiberTick()
            }
            for (i in 0 until seamDotCount) {
                val gone = i < snapped
                seamDots[i].alpha = if (gone) 0f else 1f
                seamDots[i].scaleY = if (gone) 0.2f else 1f
            }
            if (tearFrac >= 0.30f && !hit30) {
                hit30 = true
                stubPart.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            if (tearFrac >= 0.60f && !hit60) {
                hit60 = true
                stubPart.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
        }

        fun resetTearVisual() {
            lastSnappedDots = 0
            hit30 = false
            hit60 = false
            tearFrac = 0f
            stubPart.animate().translationX(0f).translationY(0f).rotation(0f).setDuration(300L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            mainPart.animate().translationX(0f).rotation(0f).setDuration(300L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            for (dot in seamDots) {
                dot.animate().alpha(1f).scaleY(1f).setDuration(220L).start()
            }
            pullPctTv.text = "DRAG"
        }

        fun finishTearAndLaunch() {
            if (tearCompleted) return
            completeExpiredSessionIfNeeded()
            if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                buildScreen()
                return
            }
            if (!pendingPassGranted && pendingPassOfferedAtMs > 0L &&
                System.currentTimeMillis() - pendingPassOfferedAtMs > UNTORN_PASS_TTL_MS
            ) {
                passMinutes = 0
                passReply = null
                passIsEmergency = false
                pendingPassCheckInId = ""
                pendingPassReason = ""
                pendingPassOfferedAtMs = 0L
                android.widget.Toast.makeText(
                    this,
                    "Pass expired before tearing \u2014 please check in again.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                buildScreen()
                return
            }
            if (!pendingPassGranted && passMinutes > 0) {
                pendingPassGranted = true
                val grantedAt = System.currentTimeMillis()
                clearHold(targetPkg)
                if (!passIsEmergency) {
                    Prefs.clearDenials(this, targetPkg)
                    Prefs.setPendingVerdict(
                        this,
                        targetPkg,
                        pendingPassCheckInId,
                        grantedAt,
                        passMinutes,
                        pendingPassReason
                    )
                }
                Prefs.setExpiry(this, targetPkg, passMinutes)
                Prefs.notePass(this, passMinutes)
                GatekeeperService.instance?.grantLaunchGrace(targetPkg)
                GatekeeperService.instance?.ensureTickerRunning()
                val appCtx = applicationContext
                val pkg = targetPkg
                val label = appLabel
                val mins = passMinutes
                val checkInId = pendingPassCheckInId.ifBlank { HistoryStore.newCheckInId(pkg) }
                val reason = pendingPassReason
                val replyText = passReply ?: ""
                val isEmergency = passIsEmergency
                Thread {
                    HistoryStore.recordCheckIn(
                        appCtx,
                        pkg = pkg,
                        appLabel = label,
                        decision = "YES",
                        minutes = mins,
                        reason = reason,
                        reply = if (isEmergency) "$mins-minute emergency pass granted." else replyText,
                        emergency = isEmergency,
                        id = checkInId
                    )
                }.start()
            }
            tearCompleted = true
            Prefs.markPassTearHintSeen(this)
            TicketTearAudio.playPaperRip()
            stubPart.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            pullPctTv.text = "DONE"
            for (dot in seamDots) {
                dot.alpha = 0f
            }
            stubPart.animate()
                .translationX(Ui.dpf(this, 138f))
                .translationY(Ui.dpf(this, 48f))
                .rotation(26f)
                .alpha(0f)
                .setDuration(380L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            mainPart.animate()
                .translationX(-Ui.dpf(this, 24f))
                .rotation(-3f)
                .alpha(0f)
                .setDuration(360L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            revealPanel.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(120L)
                .setDuration(280L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            pendingTearLaunch = true
            handler.postDelayed({
                pendingTearLaunch = false
                if (!isFinishing && !isDestroyed) launchUnlockedApp()
            }, 460L)
        }

        pullNudgeAnim?.cancel()
        pullCircle.postDelayed({
            if (!isFinishing && !isDestroyed && !tearCompleted && tearFrac == 0f) {
                pullNudgeAnim = ObjectAnimator.ofFloat(
                    pullCircle,
                    View.TRANSLATION_X,
                    0f,
                    Ui.dpf(this, 7f),
                    Ui.dpf(this, 2f),
                    Ui.dpf(this, 5f),
                    0f
                ).apply {
                    duration = 950L
                    interpolator = Ui.SMOOTH_INTERPOLATOR
                    start()
                }
            }
        }, 420L)

        stubPart.setOnTouchListener { v, event ->
            if (tearCompleted) return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pullNudgeAnim?.cancel()
                    pullCircle.translationX = 0f
                    startRawX = event.rawX
                    stubPart.animate().cancel()
                    mainPart.animate().cancel()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - startRawX).coerceAtLeast(0f)
                    applyTearVisual(dx / maxDragPx)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (tearFrac >= 0.72f) {
                        finishTearAndLaunch()
                    } else if (abs(event.rawX - startRawX) < Ui.dpf(this, 10f)) {
                        IconAnim.tapBounce(pullCircle)
                        v.performClick()
                    } else {
                        resetTearVisual()
                    }
                    true
                }
                else -> false
            }
        }

        list.addView(tearHost)
        if (!Prefs.hasSeenPassTearHint(this)) {
            list.addView(TextView(this).apply {
                text = "Drag PULL right to tear & open $appLabel"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.SAGE)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@BlockActivity, 6), 0, 0)
            })
        }

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(buildDisabledComposer("Check-in complete \u00B7 Pull pass to open"))

        setContentView(outer)
        applyBarsForContent(!Ui.isLight)
        Ui.applyStatusBarInset(outer)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildHoldScreen(holdLeftMs: Long) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.25f)
        }

        outer.addView(buildTopBar())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }

        if (chatMessages.isNotEmpty()) {
            for (bubble in chatMessages) {
                list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text))
            }
        } else {
            passReply?.let { list.addView(gatekeeperBubble(it)) }
        }

        val ticket = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.TICKET_BG)
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 10)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val escalated = isHoldEscalated(targetPkg)
        // Ticket polarity is inverted relative to app background (Light mode -> dark ticket #191D16, Dark mode -> cream ticket #F3EFE2).
        val holdMarkMode = if (Ui.isLight) MeridianColorMode.DARK else MeridianColorMode.LIGHT
        ticket.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                MeridianMarkView(this@BlockActivity, MeridianState.HOLD, 1f, colorMode = holdMarkMode),
                LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 48), Ui.dp(this@BlockActivity, 48)).apply {
                    marginEnd = Ui.dp(this@BlockActivity, 12)
                }
            )
            addView(LinearLayout(this@BlockActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(this@BlockActivity, "Hold", Ui.TICKET_HOLD, 10.5f))
                addView(Ui.singleLineEllipsize(TextView(this@BlockActivity).apply {
                    text = appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.TICKET_MUTED)
                    setPadding(0, Ui.dp(this@BlockActivity, 2), 0, 0)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(VectorIconView(this@BlockActivity, IconKind.LOCK, Ui.TICKET_HOLD, strokeDp = 2.1f), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 15)))
        })

        ticket.addView(Ui.noBreak(TextView(this).apply {
            text = "Not right now"
            typeface = Ui.SERIF
            textSize = 32f
            setTextColor(Ui.TICKET_FG)
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }))

        val holdDesc = if (escalated) {
            "Extended hold after repeated refusals this hour. Closing & reopening won\u2019t reset the timer."
        } else {
            "Hold is saved per app. Closing & reopening won\u2019t reset the timer."
        }
        ticket.addView(TextView(this).apply {
            text = holdDesc
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.TICKET_MUTED)
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 12))
        })

        ticket.addView(View(this).apply {
            setBackgroundColor(Ui.TICKET_DIV)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx()).apply {
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            }
        })

        val isNarrowHold = Ui.usableWidthPx(this) < Ui.dp(this, 360)
        val timerTv = Ui.fitSingleLine(TextView(this).apply {
            text = Ui.formatClockShort(holdLeftMs)
            typeface = Ui.SERIF
            textSize = 28f
            fontFeatureSettings = "tnum"
            setTextColor(Ui.TICKET_FG)
        }, 18, 28)
        holdTimerTv = timerTv

        val okBtn = Ui.noBreak(TextView(this).apply {
            text = "Done"
            typeface = Ui.SANS_MEDIUM
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.TICKET_BTN_FG)
            background = Ui.rippleRect(
                this@BlockActivity,
                Ui.TICKET_BTN_BG,
                20f,
                rippleColor = if (Ui.isLight) Color.argb(30, 22, 24, 15) else Color.argb(42, 243, 239, 226)
            )
            setPadding(Ui.dp(this@BlockActivity, if (isNarrowHold) 16 else 20), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, if (isNarrowHold) 16 else 20), Ui.dp(this@BlockActivity, 10))
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                goHomeAndFinish()
            }
        })

        val defsToday = ArchiveStore.deflectionsToday(this)
        ticket.addView(Ui.singleLineEllipsize(TextView(this).apply {
            text = if (defsToday >= ArchiveStore.DEFLECTIONS_FOR_SEAL) {
                "Iron Wall earned today ($defsToday/${ArchiveStore.DEFLECTIONS_FOR_SEAL})"
            } else {
                "Iron Wall mark: $defsToday/${ArchiveStore.DEFLECTIONS_FOR_SEAL} clean holds today"
            }
            typeface = Ui.MONO
            textSize = 10f
            setTextColor(Ui.TICKET_MUTED)
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 10))
        }))

        val canPivotToFocus = !Prefs.isAnySessionLive(this) && !Prefs.isBreakActive(this) && Prefs.pendingBreakPlan(this) == null
        val focusInsteadBtn = if (canPivotToFocus) {
            Ui.fitSingleLine(TextView(this).apply {
                text = "Focus instead"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTextColor(Ui.TICKET_GREEN)
                background = Ui.rippleRect(this@BlockActivity, Color.TRANSPARENT, 20f, Ui.TICKET_GREEN, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    noteHoldDeflectionIfActive()
                    val openFocus = Intent(this@BlockActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
                        putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
                    }
                    startActivity(openFocus)
                    finish()
                }
            }, 10, 13)
        } else null

        ticket.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(timerTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@BlockActivity, 8)
            })
            if (focusInsteadBtn != null && !isNarrowHold) {
                addView(focusInsteadBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@BlockActivity, 6)
                })
            }
            addView(okBtn)
        })
        if (focusInsteadBtn != null && isNarrowHold) {
            ticket.addView(focusInsteadBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 8)
            })
        }

        list.addView(ticket)

        if (escalated && canPivotToFocus) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@BlockActivity, Ui.SAGE_SOFT, 16, Ui.SAGE_BORDER)
                setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@BlockActivity, 8)
                }
                addView(TextView(this@BlockActivity).apply {
                    text = "3 refusals this hour \u2014 pivot to 20m calm focus?"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.TEXT)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 8) })
                addView(Ui.pillAction(this@BlockActivity, "Start 20m", Ui.CTA_BG, Ui.CTA_FG, null) {
                    noteHoldDeflectionIfActive()
                    val go = Intent(this@BlockActivity, SessionActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(SessionActivity.EXTRA_START_MINUTES, 20)
                        putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this@BlockActivity))
                    }
                    startActivity(go)
                    finish()
                })
            })
        }

        val moment = when {
            escalated -> Hadith.HadithMoment.ESCALATED_HOLD
            isLateNightNow() -> Hadith.HadithMoment.LATE_NIGHT
            else -> Hadith.HadithMoment.HOLD
        }
        val tagLabel = when (moment) {
            Hadith.HadithMoment.ESCALATED_HOLD -> "Self-restraint"
            Hadith.HadithMoment.LATE_NIGHT -> "Value of time"
            else -> "Time & discipline"
        }
        getHadithFor(moment)?.let { entry ->
            list.addView(
                buildHadithMomentCard(entry, tagLabel),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@BlockActivity, 10)
                    bottomMargin = Ui.dp(this@BlockActivity, 4)
                }
            )
        }

        list.addView(
            Ui.ghostButton(this, "Urgent need? Emergency unlock ($EMERGENCY_PASS_MIN min)", Ui.DIM) {
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                    buildScreen()
                    return@ghostButton
                }
                UnblockChallenge.request(
                    this,
                    appLabel,
                    onPassed = {
                        if (isFinishing || isDestroyed) return@request
                        completeExpiredSessionIfNeeded()
                        if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                            buildScreen()
                            return@request
                        }
                        pendingPassCheckInId = HistoryStore.newCheckInId(targetPkg)
                        pendingPassReason = "Emergency unlock (manual code)"
                        pendingPassGranted = false
                        pendingPassOfferedAtMs = System.currentTimeMillis()
                        passMinutes = EMERGENCY_PASS_MIN
                        passReply = "Emergency unlock approved for $EMERGENCY_PASS_MIN minutes."
                        passIsEmergency = true
                        buildPassScreen(EMERGENCY_PASS_MIN, passReply!!, emergency = true)
                    },
                    eyebrow = "Emergency override",
                    title = "Emergency unlock for $appLabel",
                    description = "$EMERGENCY_PASS_MIN-minute override without Gemini review. Typed by hand to keep it deliberate.",
                    confirmLabel = "Unlock ${EMERGENCY_PASS_MIN}m"
                )
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 6)
            }
        )

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(buildDisabledComposer("Hold active \u00B7 try again in ${Ui.formatClockShort(holdLeftMs)}", trackHold = true))

        setContentView(outer)
        applyBarsForContent(!Ui.isLight)
        Ui.applyStatusBarInset(outer)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        handler.postDelayed(holdTick, 1000L)
    }

    private fun buildDisabledComposer(hintText: String, trackHold: Boolean = false): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 20))
        }
        val input = EditText(this).apply {
            hint = hintText
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 13.5f
            isEnabled = false
            alpha = 0.45f
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, hairlinePx())
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }
        if (trackHold) {
            holdComposerHint = input
        }
        val send = FrameLayout(this).apply {
            background = Ui.roundRect(disabledSendBg(), Ui.dpf(this@BlockActivity, 24f))
            addView(
                VectorIconView(this@BlockActivity, IconKind.ARROW_UP, Ui.DIM, strokeDp = 2.2f),
                FrameLayout.LayoutParams(Ui.dp(this@BlockActivity, 19), Ui.dp(this@BlockActivity, 19), Gravity.CENTER)
            )
        }
        bar.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 10) })
        bar.addView(send, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        return bar
    }

    private fun submitReason(reason: String) {
        isSending = true
        sendCancelled = false
        draftReason = reason
        lastError = null
        val apiKey = Prefs.getApiKey(this)
        val allowClarify = !clarificationUsed
        val sentTurns = ArrayList(conversationTurns).apply {
            add(GeminiClient.Turn(true, reason))
        }
        val token = ++requestToken
        val appCtx = applicationContext
        val pkg = targetPkg
        val label = appLabel
        buildInputScreen()

        Thread {
            val appToday = HistoryStore.appTodayStats(appCtx, pkg)
            val memory = HistoryStore.appMemoryStats(appCtx, pkg, reason)
            val nowMs = System.currentTimeMillis()
            val openNow = Prefs.getBlockedPackages(appCtx)
                .filter { it != pkg && Prefs.getExpiry(appCtx, it) > nowMs }
                .sortedBy { Prefs.getExpiry(appCtx, it) }
                .take(3)
                .map { p ->
                    val minsLeft = ((Prefs.getExpiry(appCtx, p) - nowMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                    "${Ui.safeAppLabel(appCtx, p)} (${minsLeft}m left)"
                }
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
            val todayTasks = try {
                HistoryStore.groupedTasksForDate(appCtx, todayKey)
                    .take(4)
                    .map { t -> "\"${t.task.take(40)}\" (${Ui.formatDuration(t.totalMinutes)}${if (t.done) ", DONE" else ""})" }
            } catch (_: Throwable) {
                emptyList()
            }
            val timeLabel = SimpleDateFormat("HH:mm (EEE)", Locale.US).format(Date())
            val ctxInfo = GeminiClient.ContextInfo(
                timeLabel = timeLabel,
                appBlocksToday = appToday.blocks,
                appDenialsToday = appToday.denials,
                appPassesToday = appToday.passes,
                appPassMinutesToday = appToday.passMinutes,
                totalPassesToday = Prefs.passesToday(appCtx),
                totalPassMinutesToday = Prefs.passMinutesToday(appCtx),
                focusMinutesToday = Prefs.focusMinutesToday(appCtx),
                dailyGoalMinutes = Prefs.dailyGoalMinutes(appCtx).let { if (it <= 0) 120 else it },
                memory = memory,
                crossApp = HistoryStore.crossAppContext(appCtx, pkg),
                unfinishedTask = Prefs.continueTask(appCtx),
                seasonNote = Prefs.seasonNote(appCtx),
                isLateNight = isLateNightNow(),
                trustRankLabel = ArchiveStore.trustRank(appCtx).label,
                openAppsNow = openNow,
                todayFocusTasks = todayTasks,
                frictionTier = Prefs.appFriction(appCtx, pkg).key,
                userGoals = Prefs.getGoals(appCtx),
                toneKey = Prefs.gatekeeperTone(appCtx).key,
                replyLangKey = Prefs.gatekeeperLang(appCtx).key
            )
            val decisionMeta = GeminiClient.transparentContextLine(ctxInfo)
            val res = GeminiClient.ask(
                apiKey, label, sentTurns, ctxInfo, allowClarify,
                cancelled = { sendCancelled || isFinishing || isDestroyed }
            )
            runOnUiThread {
                if (isFinishing || isDestroyed || token != requestToken) return@runOnUiThread
                isSending = false

                completeExpiredSessionIfNeeded()
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                    buildScreen()
                    return@runOnUiThread
                }

                res.onSuccess { verdict ->
                    conversationTurns.add(GeminiClient.Turn(true, reason))
                    chatMessages.add(ChatBubble(true, reason))
                    conversationTurns.add(GeminiClient.Turn(false, verdict.raw, verdict.rawPartsJson))
                    chatMessages.add(ChatBubble(false, verdict.reply, if (verdict.decision == "ASK") "" else decisionMeta))
                    draftReason = ""

                    when {
                        verdict.decision == "ASK" && allowClarify -> {
                            clarificationUsed = true
                            buildInputScreen()
                        }
                        verdict.decision == "YES" && verdict.minutes > 0 -> {
                            val checkInId = HistoryStore.newCheckInId(pkg)
                            val fullReason = conversationTurns.filter { it.fromUser }.joinToString(" / ") { it.text }
                            pendingPassCheckInId = checkInId
                            pendingPassReason = fullReason
                            pendingPassGranted = false
                            pendingPassOfferedAtMs = System.currentTimeMillis()
                            passMinutes = verdict.minutes
                            passReply = verdict.reply
                            passIsEmergency = false
                            buildPassScreen(verdict.minutes, verdict.reply, emergency = false)
                        }
                        else -> {
                            val baseHold = Prefs.baseHoldMinutes(this)
                            val rawHold = Prefs.recordDenialAndGetHoldMinutes(this, targetPkg)
                            val holdMin = when (Prefs.appFriction(this, targetPkg)) {
                                AppFriction.DEEP -> maxOf(rawHold, baseHold * 2).coerceAtMost(15)
                                AppFriction.UTILITY -> minOf(rawHold, 3)
                                AppFriction.STANDARD -> rawHold
                            }
                            val until = System.currentTimeMillis() + holdMin * 60_000L
                            setHoldUntil(targetPkg, until, escalated = holdMin > baseHold)
                            val fullReason = conversationTurns.filter { it.fromUser }.joinToString(" / ") { it.text }
                            Thread {
                                HistoryStore.recordCheckIn(
                                    appCtx,
                                    pkg = pkg,
                                    appLabel = label,
                                    decision = "NO",
                                    minutes = 0,
                                    reason = fullReason,
                                    reply = verdict.reply,
                                    emergency = false
                                )
                            }.start()
                            passReply = verdict.reply
                            buildHoldScreen(holdMin * 60_000L)
                        }
                    }
                }.onFailure { err ->
                    lastError = err.message ?: "Request failed. App stays locked."
                    buildInputScreen()
                }
            }
        }.start()
    }

    private fun launchUnlockedApp() {
        if (tearLaunched || isFinishing || isDestroyed) return
        // التصريح ممكن يكون خلص، أو جلسة تركيز بدأت وإحنا في نص التمزيق: مش بنفتح التطبيق ساعتها.
        if (Prefs.getExpiry(this, targetPkg) <= System.currentTimeMillis() || Prefs.isAnySessionLive(this) || Prefs.pendingBreakPlan(this) != null) {
            buildScreen()
            return
        }
        tearLaunched = true
        pendingTearLaunch = false
        GatekeeperService.instance?.grantLaunchGrace(targetPkg)
        val launch = packageManager.getLaunchIntentForPackage(targetPkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            try {
                startActivity(launch)
            } catch (_: Throwable) {
            }
        }
        finishAndRemoveTask()
    }

    private fun blockedCompanionsFor(pkg: String): List<String> {
        val lower = pkg.lowercase(Locale.US)
        val looksRevanced = lower.contains("revanced") || lower.contains("vanced") || lower == "app.rvx.android.youtube"
        if (!looksRevanced) return emptyList()
        val companions = listOf("app.revanced.android.gms", "com.mgoogle.android.gms", "app.rvx.android.gms", "com.google.android.youtube")
        val blocked = Prefs.getBlockedPackages(this)
        return companions.filter { it != pkg && blocked.contains(it) }.map { Ui.safeAppLabel(this, it) }
    }

    private fun buildLockHomeButton(dark: Boolean): LinearLayout {
        val bg = if (dark) Ui.CREAM else Ui.INK
        val fg = if (dark) Ui.INK else Ui.CREAM
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.rippleRect(
                this@BlockActivity,
                bg,
                28f,
                rippleColor = if (dark) Color.argb(30, 22, 24, 15) else Color.argb(42, 243, 239, 226)
            )
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@BlockActivity, 54))
            addView(Ui.singleLineEllipsize(TextView(this@BlockActivity).apply {
                text = "Back to Home"
                typeface = Ui.SANS_MEDIUM
                textSize = 15f
                setTextColor(fg)
            }))
            setOnClickListener {
                IconAnim.tapBounce(this)
                goHomeAndFinish()
            }
        }
    }

    private fun noteHoldDeflectionIfActive() {
        val holdUntil = getHoldUntil(targetPkg)
        if (targetPkg.isNotBlank() && holdUntil > System.currentTimeMillis()) {
            val sealEarned = ArchiveStore.recordCleanDeflection(this, targetPkg, holdUntil)
            if (sealEarned) {
                android.widget.Toast.makeText(
                    this,
                    "Iron Wall mark earned (5/5 holds)",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun goHomeAndFinish() {
        noteHoldDeflectionIfActive()
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_pkg"
        @Volatile
        private var isResumedForeground = false
        @Volatile
        private var foregroundPkg = ""
        @Volatile
        private var launchingPkg = ""
        @Volatile
        private var launchingUntilElapsed = 0L

        fun markLaunching(pkg: String) {
            if (pkg.isBlank()) return
            launchingPkg = pkg
            launchingUntilElapsed = SystemClock.elapsedRealtime() + 1_200L
        }

        fun isAnyForeground(): Boolean = isResumedForeground

        fun isForegroundOrLaunching(pkg: String): Boolean =
            (isResumedForeground && foregroundPkg == pkg) ||
                (launchingPkg == pkg && SystemClock.elapsedRealtime() < launchingUntilElapsed)

        private const val BREATH_SHORT_MS = 3_000L
        private const val BREATH_MID_MS = 7_000L
        private const val BREATH_LONG_MS = 12_000L
        private const val EMERGENCY_PASS_MIN = 3
        private const val STATE_PKG = "blk_pkg"
        private const val STATE_CHAT_FROM = "blk_chat_from"
        private const val STATE_CHAT_TEXT = "blk_chat_text"
        private const val STATE_CHAT_META = "blk_chat_meta"
        private const val STATE_TURN_FROM = "blk_turn_from"
        private const val STATE_TURN_TEXT = "blk_turn_text"
        private const val STATE_TURN_PARTS = "blk_turn_parts"
        private const val STATE_CLARIFY_USED = "blk_clarify"
        private const val STATE_DRAFT = "blk_draft"
        private const val STATE_ERROR = "blk_error"
        private const val UNTORN_PASS_TTL_MS = 5 * 60_000L
        private const val STATE_PASS_MIN = "blk_pass_min"
        private const val STATE_PASS_REPLY = "blk_pass_reply"
        private const val STATE_PASS_EMERG = "blk_pass_emerg"
        private const val STATE_PASS_CHECKIN_ID = "blk_pass_checkin_id"
        private const val STATE_PASS_REASON = "blk_pass_reason"
        private const val STATE_PASS_GRANTED = "blk_pass_granted"
        private const val STATE_PASS_OFFERED_AT = "blk_pass_offered_at"
        private const val STATE_BREATH_DONE = "blk_breath_done"
        private const val STATE_BREATH_END = "blk_breath_end"
        private const val STATE_BREATH_TOTAL = "blk_breath_total"
        private const val STATE_BREATH_PROMPT = "blk_breath_prompt"
    }
}
