package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
        sendBtnRef?.background = Ui.roundRect(if (hasText) Ui.SAGE else Color.parseColor("#353B31"), Ui.dpf(this, 24f))
        sendIconRef?.setState(IconKind.ARROW_UP, if (hasText) Ui.INK else Ui.DIM, false, 2.2f)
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
                if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || Prefs.isBreakActive(this) || leftMs <= 0L) {
                    if (leftMs <= 0L) clearHold(targetPkg)
                    buildScreen()
                } else {
                    handler.post(holdTick)
                }
            }
            Prefs.isSessionActive(this) ||
                Prefs.isSessionPaused(this) ||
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
        conversationTurns.clear()
        chatMessages.clear()
        clarificationUsed = false
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        appLabel = Ui.safeAppLabel(this, targetPkg)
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

        completeExpiredSessionIfNeeded()

        if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)) {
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
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 6))
                addView(HourglassMarkView(this@BlockActivity), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 14)).apply {
                    marginEnd = Ui.dp(this@BlockActivity, 7)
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
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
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
                setTextColor(Ui.INK)
                setLineSpacing(Ui.dpf(this@BlockActivity, 2f), 1.15f)
                background = Ui.roundRect(Ui.SAGE, Ui.dpf(this@BlockActivity, 18f))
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
                background = Ui.roundRect(Ui.ERROR_BG, Ui.dpf(this@BlockActivity, 18f), Ui.ERROR_LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11))
                maxWidth = (resources.displayMetrics.widthPixels * 0.84f).toInt()
                Ui.applySmartDirection(this, text)
            })
        }
    }

    private fun buildSessionLockScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = SessionBackdropDrawable()
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28))
        }

        root.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, 16)
        })

        root.addView(Ui.capsLabel(this, "Session Lock", Ui.SAGE))

        sessionSubtitleTv = Ui.noBreak(TextView(this).apply {
            text = if (Prefs.isSessionActive(this@BlockActivity)) "Focus session active" else "Session paused"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 14))
        })
        root.addView(sessionSubtitleTv)

        sessionTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 60f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            val left = if (Prefs.isSessionActive(this@BlockActivity)) Prefs.sessionLeftMs(this@BlockActivity) else Prefs.pausedLeftMs(this@BlockActivity)
            text = Ui.formatClock(left)
        }
        root.addView(sessionTimerTv)

        root.addView(TextView(this).apply {
            text = "$appLabel cannot be opened during a Focus session."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Color.parseColor("#C7D0BF"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 32))
        })

        root.addView(Ui.creamButton(this, "Back to Home") { goHomeAndFinish() })

        setContentView(root)
        Ui.applyStatusBarInset(root)
        handler.post(sessionTick)
    }

    private fun buildBreakLockScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = SessionBackdropDrawable()
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 28))
        }

        root.addView(ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, 16)
        })

        val minutes = Prefs.breakMinutes(this).coerceAtLeast(1)
        root.addView(Ui.capsLabel(this, if (Prefs.isLongBreak(this)) "Long break" else "Break", Ui.SAGE))

        root.addView(TextView(this).apply {
            text = "$minutes minute break"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 14))
        })

        breakTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 60f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            text = Ui.formatClock(Prefs.breakLeftMs(this@BlockActivity))
        }
        root.addView(breakTimerTv)

        root.addView(TextView(this).apply {
            text = "$appLabel stays locked during the break."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Color.parseColor("#C7D0BF"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 32))
        })

        root.addView(Ui.creamButton(this, "Back to Home") { goHomeAndFinish() })
        root.addView(Ui.ghostButton(this, "Skip break", Ui.MUTED) {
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
            background = AmbientBackgroundDrawable(Color.parseColor("#1B261A"), Ui.BG, 0.25f)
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
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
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

        // وقفة التنفس 5 ثوانٍ قبل تفعيل خانة الكتابة — فقط في أول فتح بدون حوار سابق.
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
            val track = FrameLayout(this).apply {
                background = Ui.roundRect(Color.parseColor("#242A21"), Ui.dpf(this@BlockActivity, 3f))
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
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }

        val sendIcon = VectorIconView(this, IconKind.ARROW_UP, Ui.DIM, strokeDp = 2.2f)
        val sendBtn = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#353B31"), Ui.dpf(this@BlockActivity, 24f))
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
                sendBtn.background = Ui.roundRect(if (hasText) Ui.SAGE else Color.parseColor("#353B31"), Ui.dpf(this@BlockActivity, 24f))
                sendIcon.setState(IconKind.ARROW_UP, if (hasText) Ui.INK else Ui.DIM, false, 2.2f)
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
            background = AmbientBackgroundDrawable(Color.parseColor("#1B261A"), Ui.BG, 0.25f)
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
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.CREAM, showPerforation = true, splitFraction = 0.72f)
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
                    Ui.capsLabel(this@BlockActivity, if (emergency) "Emergency Pass" else "Pass", Color.parseColor("#6E6856"), 10.5f),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                addView(TextView(this@BlockActivity).apply {
                    text = appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Color.parseColor("#6E6856"))
                    Ui.singleLineEllipsize(this)
                })
            })
            addView(Ui.noBreak(TextView(this@BlockActivity).apply {
                text = "$minutes min"
                typeface = Ui.SERIF
                textSize = 38f
                setTextColor(Ui.INK)
                setPadding(0, Ui.dp(this@BlockActivity, 4), 0, 0)
            }))
        }

        val pullCircle = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#E3DCC7"), Ui.dpf(this@BlockActivity, 21f), Color.parseColor("#C2BAA4"), Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            addView(VectorIconView(this@BlockActivity, IconKind.ARROW_RIGHT, Color.parseColor("#5F5A4B"), strokeDp = 2.0f), FrameLayout.LayoutParams(Ui.dp(this@BlockActivity, 17), Ui.dp(this@BlockActivity, 17), Gravity.CENTER))
        }

        val stubPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            addView(Ui.capsLabel(this@BlockActivity, "Pull", Color.parseColor("#5F5A4B"), 10.5f))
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
            background = AmbientBackgroundDrawable(Color.parseColor("#1B261A"), Ui.BG, 0.25f)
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
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.CREAM, showPerforation = false)
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 18))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@BlockActivity, 10)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        ticket.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@BlockActivity, "Hold", Color.parseColor("#B5544A"), 10.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@BlockActivity).apply {
                text = appLabel
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Color.parseColor("#6E6856"))
                setPadding(0, 0, Ui.dp(this@BlockActivity, 6), 0)
            })
            addView(VectorIconView(this@BlockActivity, IconKind.LOCK, Color.parseColor("#B5544A"), strokeDp = 2.1f), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 14)))
        })

        ticket.addView(Ui.noBreak(TextView(this).apply {
            text = "Not right now"
            typeface = Ui.SERIF
            textSize = 32f
            setTextColor(Ui.INK)
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }))

        val holdDesc = if (isHoldEscalated(targetPkg)) {
            "Extended hold after repeated refusals this hour. Closing & reopening won\u2019t reset the timer."
        } else {
            "Hold is saved per app. Closing & reopening won\u2019t reset the timer."
        }
        ticket.addView(TextView(this).apply {
            text = holdDesc
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Color.parseColor("#6E6856"))
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 12))
        })

        ticket.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#DDD6C2"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1)).apply {
                bottomMargin = Ui.dp(this@BlockActivity, 12)
            }
        })

        val timerTv = TextView(this).apply {
            text = Ui.formatClockShort(holdLeftMs)
            typeface = Ui.SERIF
            textSize = 28f
            setTextColor(Ui.INK)
        }
        holdTimerTv = timerTv

        val okBtn = Ui.noBreak(TextView(this).apply {
            text = "Done"
            typeface = Ui.SANS_MEDIUM
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.CREAM)
            background = Ui.roundRect(Ui.INK, Ui.dpf(this@BlockActivity, 20f))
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

        // مخرج طوارئ بـ UnblockChallenge: 3 دقايق فقط ومايصفرش عدّاد الرفضات.
        list.addView(
            Ui.ghostButton(this, "Urgent need? Emergency unlock ($EMERGENCY_PASS_MIN min)", Ui.DIM) {
                if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || Prefs.isBreakActive(this)) {
                    buildScreen()
                    return@ghostButton
                }
                UnblockChallenge.request(
                    this,
                    appLabel,
                    onPassed = {
                        completeExpiredSessionIfNeeded()
                        if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || Prefs.isBreakActive(this)) {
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
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }
        if (trackHold) {
            holdComposerHint = input
        }
        val send = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#353B31"), Ui.dpf(this@BlockActivity, 24f))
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
        val token = ++requestToken
        val appCtx = applicationContext
        val pkg = targetPkg
        val label = appLabel
        buildInputScreen()

        Thread {
            val appToday = HistoryStore.appTodayStats(appCtx, pkg)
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
                dailyGoalMinutes = Prefs.dailyGoalMinutes(appCtx).let { if (it <= 0) 120 else it }
            )
            val res = GeminiClient.ask(apiKey, label, sentTurns, ctxInfo, allowClarify)
            runOnUiThread {
                if (isFinishing || isDestroyed || token != requestToken) return@runOnUiThread
                isSending = false

                completeExpiredSessionIfNeeded()
                if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || Prefs.isBreakActive(this)) {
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
                            clearHold(targetPkg)
                            Prefs.clearDenials(this, targetPkg)
                            Prefs.setExpiry(this, targetPkg, verdict.minutes)
                            Prefs.notePass(this, verdict.minutes)
                            GatekeeperService.instance?.ensureTickerRunning()
                            val fullReason = conversationTurns.filter { it.fromUser }.joinToString(" / ") { it.text }
                            Thread {
                                HistoryStore.recordCheckIn(
                                    appCtx,
                                    pkg = pkg,
                                    appLabel = label,
                                    decision = "YES",
                                    minutes = verdict.minutes,
                                    reason = fullReason,
                                    reply = verdict.reply,
                                    emergency = false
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

    private fun goHomeAndFinish() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }

    companion object {
        /** المفتاح اللي الخدمة بتبعت بيه اسم التطبيق اللي اتحجب. */
        const val EXTRA_PACKAGE = "extra_pkg"
        private const val BREATH_DURATION_MS = 5_000L
        private const val EMERGENCY_PASS_MIN = 3
    }
}
