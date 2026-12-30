package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class BlockActivity : Activity() {

    private data class ChatBubble(val fromUser: Boolean, val text: String)

    private var targetPkg = ""
    private var appLabel = "App"
    private var requestToken = 0
    private var isSending = false
    private var passMinutes = 0
    private var passReply: String? = null
    private var passIsEmergency = false
    private var draftReason: String = ""
    private var lastError: String? = null
    private var skipFirstResume = false

    private var pendingVerdict: Prefs.PendingVerdict? = null
    private var stampAnimLock = false
    private var cachedHadithKey = ""
    private var cachedHadith: Hadith.HadithEntry? = null

    private val conversationTurns = ArrayList<GeminiClient.Turn>()
    private val chatMessages = ArrayList<ChatBubble>()
    private var clarificationUsed = false

    private var breathEndsAtMs = 0L
    private var breathDone = false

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
            SessionEndDispatch.alertIfDue(this)
            SessionAlarm.cancel(this)
            Prefs.completeSessionPendingBreak(this)
            return true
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
            val frac = (1f - (leftMs.toFloat() / BREATH_DURATION_MS.toFloat())).coerceIn(0f, 1f)
            breathFillRef?.let { bar ->
                val parentW = (bar.parent as? View)?.width ?: 0
                if (parentW > 0) {
                    val lp = bar.layoutParams
                    lp.width = (parentW * frac).toInt().coerceAtLeast(Ui.dp(this@BlockActivity, 4))
                    bar.layoutParams = lp
                }
            }
            handler.postDelayed(this, 100L)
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
                SessionAlarm.cancel(this@BlockActivity)
                Prefs.completeSessionPendingBreak(this@BlockActivity)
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
                Prefs.endBreak(this@BlockActivity)
                buildScreen()
                return
            }
            breakTimerTv?.text = Ui.formatClock(left)
            handler.postDelayed(this, left.coerceIn(50L, 1000L))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        resetAndRead(intent)
        buildScreen()
        skipFirstResume = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resetAndRead(intent)
        buildScreen()
        skipFirstResume = true
    }

    override fun onResume() {
        super.onResume()
        if (skipFirstResume) {
            skipFirstResume = false
            return
        }
        handler.removeCallbacks(holdTick)
        handler.removeCallbacks(sessionTick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(breathTick)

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
                getHoldUntil(targetPkg) > System.currentTimeMillis() -> buildScreen()
            !breathDone && breathEndsAtMs > 0L && inputRef != null -> handler.post(breathTick)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(holdTick)
        handler.removeCallbacks(sessionTick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(breathTick)
        super.onPause()
    }

    override fun onDestroy() {
        requestToken++
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHomeAndFinish()
    }

    private fun resetAndRead(intent: Intent?) {
        requestToken++
        handler.removeCallbacksAndMessages(null)
        isSending = false
        passMinutes = 0
        passReply = null
        passIsEmergency = false
        draftReason = ""
        lastError = null
        stampAnimLock = false
        cachedHadithKey = ""
        cachedHadith = null
        conversationTurns.clear()
        chatMessages.clear()
        clarificationUsed = false
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        appLabel = Ui.safeAppLabel(this, targetPkg)
        pendingVerdict = if (targetPkg.isNotBlank() && !Prefs.isUnlocked(this, targetPkg)) {
            Prefs.getPendingVerdict(this, targetPkg)
        } else {
            null
        }
        if (Prefs.isBreathPauseEnabled(this)) {
            breathDone = false
            breathEndsAtMs = System.currentTimeMillis() + BREATH_DURATION_MS
        } else {
            breathDone = true
            breathEndsAtMs = 0L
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
        inputRef = null
        sendBtnRef = null
        sendIconRef = null
        stampAnimLock = false

        completeExpiredSessionIfNeeded()

        if (Prefs.isAnySessionLive(this)) {
            buildSessionLockScreen()
            return
        }

        if (Prefs.isBreakActive(this)) {
            buildBreakLockScreen()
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
            buildPassScreen(passMinutes, passReply!!, passIsEmergency)
            return
        }

        val pending = pendingVerdict
        if (pending != null && !Prefs.isUnlocked(this, targetPkg)) {
            buildVerdictStampScreen(pending)
            return
        }

        buildInputScreen()
    }

    private fun buildTopBar(): FrameLayout {
        val topBar = FrameLayout(this).apply {
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 8))
        }

        topBar.addView(
            Ui.circleIconButton(this, IconKind.CLOSE, sizeDp = 40, iconDp = 17) { goHomeAndFinish() },
            FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.START or Gravity.CENTER_VERTICAL)
        )

        val pillCenter = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(LinearLayout(this@BlockActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 6))
                addView(MeridianMarkView(this@BlockActivity), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 22)).apply {
                    marginEnd = Ui.dp(this@BlockActivity, 8)
                })
                addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                    text = "Gatekeeper \u00B7 Check In"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.TEXT)
                }))
            })
            addView(Ui.singleLineEllipsize(TextView(this@BlockActivity).apply {
                text = "$appLabel \u00B7 Blocked"
                typeface = Ui.SANS
                textSize = 11f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@BlockActivity, 4), 0, 0)
            }))
        }
        topBar.addView(pillCenter, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return topBar
    }

    private fun buildAppMiniHeader(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 12))
            addView(ImageView(this@BlockActivity).apply {
                setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 26)).apply {
                marginEnd = Ui.dp(this@BlockActivity, 9)
            })
            addView(Ui.capsLabel(this@BlockActivity, "Awareness", Ui.DIM, 10.5f))
        }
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
            typeface = Ui.SERIF
            textSize = 15f
            setTextColor(Ui.TEXT)
            setLineSpacing(Ui.dpf(this@BlockActivity, 4f), 1.25f)
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.END
        })

        val src = Hadith.sourceLine(entry)
        if (src.isNotBlank()) {
            inner.addView(Ui.divider(this, 9))
            inner.addView(TextView(this).apply {
                text = src
                typeface = Ui.SANS
                textSize = 11.5f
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

        list.addView(buildAppMiniHeader())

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
            typeface = android.graphics.Typeface.MONOSPACE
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
            return Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(fg)
                background = Ui.roundRect(bg, Ui.dpf(this@BlockActivity, 14f), border, hairlinePx())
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
                    val appCtx = applicationContext
                    val id = verdict.checkInId
                    Thread {
                        HistoryStore.updateCheckInOutcome(appCtx, id, outcome)
                    }.start()

                    handler.postDelayed({
                        if (isFinishing || isDestroyed) return@postDelayed
                        pendingVerdict = null
                        stampAnimLock = false
                        if (Prefs.isBreathPauseEnabled(this@BlockActivity)) {
                            breathDone = false
                            breathEndsAtMs = System.currentTimeMillis() + BREATH_DURATION_MS
                        } else {
                            breathDone = true
                            breathEndsAtMs = 0L
                        }
                        buildScreen()
                    }, 560L)
                }
            })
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
        Ui.applyStatusBarInset(outer)
    }

    private fun gatekeeperBubble(text: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@BlockActivity, 5), 0, Ui.dp(this@BlockActivity, 5))
            addView(TextView(this@BlockActivity).apply {
                this.text = text
                typeface = Ui.SANS
                textSize = 14.5f
                setTextColor(Ui.TEXT)
                setLineSpacing(Ui.dpf(this@BlockActivity, 3f), 1.18f)
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, hairlinePx())
                setPadding(Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 11))
                maxWidth = (resources.displayMetrics.widthPixels * 0.84f).toInt()
                Ui.applySmartDirection(this, text)
            })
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
                maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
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
                maxWidth = (resources.displayMetrics.widthPixels * 0.84f).toInt()
                Ui.applySmartDirection(this, text)
            })
        }
    }

    private fun buildSessionLockScreen() {
        val dark = lockScreenIsDark()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = if (dark) {
                SessionBackdropDrawable()
            } else {
                AmbientBackgroundDrawable(Color.parseColor("#DBE5D0"), Color.parseColor("#E9EEE2"), 0.36f)
            }
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28))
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

        root.addView(
            MeridianMarkView(this, markState, 0.72f, colorMode = markMode),
            LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            }
        )

        root.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, 14)
        })

        root.addView(Ui.capsLabel(this, "Session Lock", sageCol))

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
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 14))
        })
        root.addView(sessionSubtitleTv)

        sessionTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 60f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            val left = if (Prefs.isSessionActive(this@BlockActivity)) Prefs.sessionLeftMs(this@BlockActivity) else Prefs.pausedLeftMs(this@BlockActivity)
            text = if (flowLive) Ui.formatClock(Prefs.flowElapsedMs(this@BlockActivity)) else Ui.formatClock(left)
        }
        root.addView(sessionTimerTv)

        root.addView(TextView(this).apply {
            text = if (flowLive) {
                "$appLabel cannot be opened during a Flow session."
            } else {
                "$appLabel cannot be opened during a Focus session."
            }
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(subCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 32))
        })

        root.addView(buildLockHomeButton(dark))

        setContentView(root)
        Ui.applyStatusBarInset(root)
        handler.post(sessionTick)
    }

    private fun buildBreakLockScreen() {
        val dark = lockScreenIsDark()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = if (dark) {
                SessionBackdropDrawable()
            } else {
                AmbientBackgroundDrawable(Color.parseColor("#DBE5D0"), Color.parseColor("#E9EEE2"), 0.36f)
            }
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28))
        }

        val titleCol = if (dark) Ui.CREAM else Color.parseColor("#16180F")
        val subCol = if (dark) Color.parseColor("#C7D0BF") else Color.parseColor("#52584B")
        val sageCol = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        val markMode = if (dark) MeridianColorMode.DARK else MeridianColorMode.LIGHT

        root.addView(
            MeridianMarkView(this, MeridianState.BREAK, 0.72f, colorMode = markMode),
            LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            }
        )

        root.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, 14)
        })

        val minutes = Prefs.breakMinutes(this).coerceAtLeast(1)
        root.addView(Ui.capsLabel(this, if (Prefs.isLongBreak(this)) "Long break" else "Break", sageCol))

        root.addView(TextView(this).apply {
            text = "$minutes minute break"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 14))
        })

        breakTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 60f
            setTextColor(titleCol)
            gravity = Gravity.CENTER
            text = Ui.formatClock(Prefs.breakLeftMs(this@BlockActivity))
        }
        root.addView(breakTimerTv)

        root.addView(TextView(this).apply {
            text = "$appLabel stays locked during the break."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(subCol)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 32))
        })

        root.addView(buildLockHomeButton(dark))
        root.addView(Ui.ghostButton(this, "Skip break", subCol) {
            Prefs.endBreak(this@BlockActivity)
            buildScreen()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@BlockActivity, 6)
        })

        setContentView(root)
        Ui.applyStatusBarInset(root)
        handler.post(breakTick)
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

        list.addView(buildAppMiniHeader())
        list.addView(gatekeeperBubble("What are you opening $appLabel for?"))

        for (bubble in chatMessages) {
            list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text))
        }
        if (isSending && draftReason.isNotBlank()) {
            list.addView(userBubble(draftReason))
        }
        lastError?.let {
            if (draftReason.isNotBlank()) list.addView(userBubble(draftReason))
            list.addView(errorBubble(it))
        }

        if (isSending) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START
                setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
                addView(LinearLayout(this@BlockActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, hairlinePx())
                    setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
                    addView(ProgressBar(this@BlockActivity).apply { isIndeterminate = true }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18)).apply { marginEnd = Ui.dp(this@BlockActivity, 9) })
                    addView(TextView(this@BlockActivity).apply {
                        text = "Reviewing with Gatekeeper..."
                        typeface = Ui.SANS
                        textSize = 13.5f
                        setTextColor(Ui.MUTED)
                    })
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
            val labelTv = Ui.noBreak(TextView(this).apply {
                text = "Take a breath \u00B7 5s"
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                setTextColor(Ui.SAGE)
            })
            val trackBgCol = if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21")
            val track = FrameLayout(this).apply {
                background = Ui.roundRect(trackBgCol, Ui.dpf(this@BlockActivity, 3f))
            }
            val fill = View(this).apply {
                background = Ui.roundRect(Ui.SAGE, Ui.dpf(this@BlockActivity, 3f))
            }
            track.addView(fill, FrameLayout.LayoutParams(0, Ui.dp(this, 5)))
            breathCard.addView(labelTv)
            breathCard.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 5)).apply {
                topMargin = Ui.dp(this@BlockActivity, 10)
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            })
            breathCard.addView(Ui.creamButton(this, "Go back") { goHomeAndFinish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)))

            breathBannerRef = breathCard
            breathLabelRef = labelTv
            breathFillRef = fill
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
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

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

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !isSending && breathDone && !s.isNullOrBlank()
                sendBtn.background = Ui.roundRect(if (hasText) Ui.SAGE else disabledSendBg(), Ui.dpf(this@BlockActivity, 24f))
                sendIcon.setState(IconKind.ARROW_UP, if (hasText) (if (Ui.isLight) Ui.CREAM else Ui.INK) else Ui.DIM, false, 2.2f)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        applyComposerEnabledState()

        composer.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 10) })
        composer.addView(sendBtn, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        outer.addView(composer)

        setContentView(outer)
        Ui.applyStatusBarInset(outer)
        Ui.applyImeBottomPadding(composer)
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

        list.addView(buildAppMiniHeader())
        if (!emergency) {
            list.addView(gatekeeperBubble("What are you opening $appLabel for?"))
            for (bubble in chatMessages) {
                list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text))
            }
        } else {
            list.addView(gatekeeperBubble(reply))
        }

        val ticket = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.TICKET_BG, showPerforation = true, splitFraction = 0.72f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@BlockActivity, 126)).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val mainPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16))
            addView(LinearLayout(this@BlockActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    Ui.capsLabel(this@BlockActivity, if (emergency) "Emergency Pass" else "Pass", Ui.TICKET_MUTED, 10.5f),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                addView(TextView(this@BlockActivity).apply {
                    text = appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.TICKET_MUTED)
                    Ui.singleLineEllipsize(this)
                })
            })
            addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                text = "$minutes min"
                typeface = Ui.SERIF
                textSize = 38f
                setTextColor(Ui.TICKET_FG)
                setPadding(0, Ui.dp(this@BlockActivity, 4), 0, 0)
            }))
        }

        val pullBg = if (Ui.isLight) Color.parseColor("#2A3025") else Color.parseColor("#E3DCC7")
        val pullCircle = FrameLayout(this).apply {
            background = Ui.roundRect(pullBg, Ui.dpf(this@BlockActivity, 21f), Ui.TICKET_DIV, hairlinePx())
            addView(VectorIconView(this@BlockActivity, IconKind.ARROW_RIGHT, Ui.TICKET_FG, strokeDp = 2.0f), FrameLayout.LayoutParams(Ui.dp(this@BlockActivity, 17), Ui.dp(this@BlockActivity, 17), Gravity.CENTER))
        }

        val stubPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            addView(Ui.capsLabel(this@BlockActivity, "Pull", Ui.TICKET_MUTED, 10.5f))
            addView(pullCircle, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 42), Ui.dp(this@BlockActivity, 42)).apply {
                topMargin = Ui.dp(this@BlockActivity, 8)
            })
            setOnClickListener {
                IconAnim.tapBounce(pullCircle)
                launchUnlockedApp()
            }
        }

        var downX = 0f
        stubPart.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; false }
                MotionEvent.ACTION_UP -> {
                    if (abs(event.x - downX) > Ui.dp(this, 18)) {
                        IconAnim.tapBounce(pullCircle)
                        launchUnlockedApp()
                        true
                    } else v.performClick()
                }
                else -> false
            }
        }

        ticket.addView(mainPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.72f))
        ticket.addView(stubPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.28f))
        list.addView(ticket)

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(buildDisabledComposer("Check-in complete \u00B7 Pull pass to open"))

        setContentView(outer)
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

        list.addView(buildAppMiniHeader())
        if (chatMessages.isNotEmpty()) {
            for (bubble in chatMessages) {
                list.addView(if (bubble.fromUser) userBubble(bubble.text) else gatekeeperBubble(bubble.text))
            }
        } else {
            passReply?.let { list.addView(gatekeeperBubble(it)) }
        }

        val ticket = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.TICKET_BG, showPerforation = false)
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
                LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 42), Ui.dp(this@BlockActivity, 42)).apply {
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

        val timerTv = TextView(this).apply {
            text = Ui.formatClockShort(holdLeftMs)
            typeface = Ui.SERIF
            textSize = 28f
            setTextColor(Ui.TICKET_FG)
        }
        holdTimerTv = timerTv

        val okBtn = Ui.noBreak(TextView(this).apply {
            text = "Done"
            typeface = Ui.SANS_MEDIUM
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.TICKET_BTN_FG)
            background = Ui.roundRect(Ui.TICKET_BTN_BG, Ui.dpf(this@BlockActivity, 20f))
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 10))
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                goHomeAndFinish()
            }
        })

        ticket.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(timerTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(okBtn)
        })

        list.addView(ticket)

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
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this)) {
                    buildScreen()
                    return@ghostButton
                }
                UnblockChallenge.request(
                    this,
                    appLabel,
                    onPassed = {
                        completeExpiredSessionIfNeeded()
                        if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this)) {
                            buildScreen()
                            return@request
                        }
                        clearHold(targetPkg)
                        Prefs.setExpiry(this, targetPkg, EMERGENCY_PASS_MIN)
                        Prefs.notePass(this, EMERGENCY_PASS_MIN)
                        GatekeeperService.instance?.ensureTickerRunning()
                        val appCtx = applicationContext
                        val pkg = targetPkg
                        val label = appLabel
                        Thread {
                            HistoryStore.recordCheckIn(
                                appCtx,
                                pkg = pkg,
                                appLabel = label,
                                decision = "YES",
                                minutes = EMERGENCY_PASS_MIN,
                                reason = "Emergency unlock (manual code)",
                                reply = "$EMERGENCY_PASS_MIN-minute emergency pass granted.",
                                emergency = true
                            )
                        }.start()
                        passMinutes = EMERGENCY_PASS_MIN
                        passReply = "Emergency unlock approved for $EMERGENCY_PASS_MIN minutes."
                        passIsEmergency = true
                        buildPassScreen(EMERGENCY_PASS_MIN, passReply!!, emergency = true)
                    }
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
        draftReason = reason
        lastError = null
        val apiKey = Prefs.getApiKey(this)
        val allowClarify = !clarificationUsed
        val sentTurns = ArrayList(conversationTurns).apply {
            add(GeminiClient.Turn(true, reason))
        }
        val firstReason = sentTurns.firstOrNull { it.fromUser }?.text ?: reason
        val token = ++requestToken
        val appCtx = applicationContext
        val pkg = targetPkg
        val label = appLabel
        buildInputScreen()

        Thread {
            val appToday = HistoryStore.appTodayStats(appCtx, pkg)
            val memory = HistoryStore.appMemoryStats(appCtx, pkg, firstReason)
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
                isLateNight = isLateNightNow()
            )
            val res = GeminiClient.ask(apiKey, label, sentTurns, ctxInfo, allowClarify)
            runOnUiThread {
                if (isFinishing || isDestroyed || token != requestToken) return@runOnUiThread
                isSending = false

                completeExpiredSessionIfNeeded()
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this)) {
                    buildScreen()
                    return@runOnUiThread
                }

                res.onSuccess { verdict ->
                    conversationTurns.add(GeminiClient.Turn(true, reason))
                    chatMessages.add(ChatBubble(true, reason))
                    conversationTurns.add(GeminiClient.Turn(false, verdict.raw))
                    chatMessages.add(ChatBubble(false, verdict.reply))
                    draftReason = ""

                    when {
                        verdict.decision == "ASK" && allowClarify -> {
                            clarificationUsed = true
                            buildInputScreen()
                        }
                        verdict.decision == "YES" && verdict.minutes > 0 -> {
                            val checkInId = HistoryStore.newCheckInId(pkg)
                            val grantedAt = System.currentTimeMillis()
                            val fullReason = conversationTurns.filter { it.fromUser }.joinToString(" / ") { it.text }
                            clearHold(targetPkg)
                            Prefs.clearDenials(this, targetPkg)
                            Prefs.setExpiry(this, targetPkg, verdict.minutes)
                            Prefs.setPendingVerdict(this, targetPkg, checkInId, grantedAt, verdict.minutes, fullReason)
                            Prefs.notePass(this, verdict.minutes)
                            GatekeeperService.instance?.ensureTickerRunning()
                            Thread {
                                HistoryStore.recordCheckIn(
                                    appCtx,
                                    pkg = pkg,
                                    appLabel = label,
                                    decision = "YES",
                                    minutes = verdict.minutes,
                                    reason = fullReason,
                                    reply = verdict.reply,
                                    emergency = false,
                                    id = checkInId
                                )
                            }.start()
                            passMinutes = verdict.minutes
                            passReply = verdict.reply
                            passIsEmergency = false
                            buildPassScreen(verdict.minutes, verdict.reply, emergency = false)
                        }
                        else -> {
                            val baseHold = Prefs.baseHoldMinutes(this)
                            val holdMin = Prefs.recordDenialAndGetHoldMinutes(this, targetPkg)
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
        val launch = packageManager.getLaunchIntentForPackage(targetPkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        }
        finish()
    }

    private fun buildLockHomeButton(dark: Boolean): LinearLayout {
        val bg = if (dark) Ui.CREAM else Ui.INK
        val fg = if (dark) Ui.INK else Ui.CREAM
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(bg, Ui.dpf(this@BlockActivity, 28f))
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

    private fun goHomeAndFinish() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_pkg"
        private const val BREATH_DURATION_MS = 5_000L
        private const val EMERGENCY_PASS_MIN = 3
    }
}
