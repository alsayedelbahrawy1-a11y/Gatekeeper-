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
import kotlin.math.abs

class BlockActivity : Activity() {

    private var targetPkg = ""
    private var appLabel = "App"
    private var requestToken = 0
    private var isSending = false
    private var passMinutes = 0
    private var passReply: String? = null
    private var submittedReason: String? = null
    private var lastError: String? = null
    private var skipFirstResume = false

    private val handler = Handler(Looper.getMainLooper())
    private var holdTimerTv: TextView? = null
    private var holdComposerHint: EditText? = null
    private var sessionTimerTv: TextView? = null
    private var sessionSubtitleTv: TextView? = null
    private var breakTimerTv: TextView? = null

    private fun uiPrefs() = getSharedPreferences("gatekeeper_ui_prefs", Context.MODE_PRIVATE)

    private fun holdKey(pkg: String): String = "hold_until_$pkg"

    private fun getHoldUntil(pkg: String): Long = uiPrefs().getLong(holdKey(pkg), 0L)

    private fun setHoldUntil(pkg: String, untilMs: Long) {
        uiPrefs().edit().putLong(holdKey(pkg), untilMs).apply()
    }

    private fun clearHold(pkg: String) {
        uiPrefs().edit().remove(holdKey(pkg)).apply()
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
        }
    }

    override fun onPause() {
        handler.removeCallbacks(holdTick)
        handler.removeCallbacks(sessionTick)
        handler.removeCallbacks(breakTick)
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
        submittedReason = null
        lastError = null
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        appLabel = Ui.safeAppLabel(this, targetPkg)
    }

    private fun buildScreen() {
        handler.removeCallbacksAndMessages(null)
        holdTimerTv = null
        holdComposerHint = null
        sessionTimerTv = null
        sessionSubtitleTv = null
        breakTimerTv = null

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
            buildPassScreen(passMinutes, passReply!!)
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

    /** وقت الاستراحة: التطبيقات المقيدة بتفضل مقفولة لحد ما الاستراحة تخلص. */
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
        submittedReason?.let { list.addView(userBubble(it)) }
        lastError?.let { list.addView(errorBubble(it)) }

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

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 20))
        }

        val retryText = if (lastError != null && !isSending) submittedReason.orEmpty() else ""
        val input = EditText(this).apply {
            hint = "Write your reason..."
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14.5f
            maxLines = 3
            isEnabled = !isSending
            alpha = if (isSending) 0.45f else 1f
            if (retryText.isNotEmpty()) {
                setText(retryText)
                setSelection(text.length)
            }
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }

        val hasInitialText = !isSending && retryText.isNotBlank()
        val sendIcon = VectorIconView(
            this,
            IconKind.ARROW_UP,
            if (hasInitialText) Ui.INK else Ui.DIM,
            strokeDp = 2.2f
        )
        val sendBtn = FrameLayout(this).apply {
            background = Ui.roundRect(
                if (hasInitialText) Ui.SAGE else Color.parseColor("#353B31"),
                Ui.dpf(this@BlockActivity, 24f)
            )
            isClickable = true
            isFocusable = true
            isEnabled = !isSending
            addView(sendIcon, FrameLayout.LayoutParams(Ui.dp(this@BlockActivity, 19), Ui.dp(this@BlockActivity, 19), Gravity.CENTER))
            setOnClickListener {
                val reason = input.text.toString().trim()
                if (isSending || reason.isEmpty()) return@setOnClickListener
                IconAnim.tapBounce(this)
                submitReason(reason)
            }
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !isSending && !s.isNullOrBlank()
                sendBtn.background = Ui.roundRect(if (hasText) Ui.SAGE else Color.parseColor("#353B31"), Ui.dpf(this@BlockActivity, 24f))
                sendIcon.setState(IconKind.ARROW_UP, if (hasText) Ui.INK else Ui.DIM, false, 2.2f)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        composer.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@BlockActivity, 10) })
        composer.addView(sendBtn, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        outer.addView(composer)

        setContentView(outer)
        Ui.applyStatusBarInset(outer)
        // الـcomposer هو اللي شايل خانة السبب: بيتحرك لفوق مع الكيبورد بدل ما يتغطى.
        Ui.applyImeBottomPadding(composer)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildPassScreen(minutes: Int, reply: String) {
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
        submittedReason?.let { list.addView(userBubble(it)) }
        list.addView(gatekeeperBubble(reply))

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
                addView(Ui.capsLabel(this@BlockActivity, "Pass", Color.parseColor("#6E6856"), 10.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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
        outer.addView(buildDisabledComposer("Single check-in \u00B7 Pull pass to open"))

        setContentView(outer)
        Ui.applyStatusBarInset(outer)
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
        submittedReason?.let { list.addView(userBubble(it)) }
        passReply?.let { list.addView(gatekeeperBubble(it)) }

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

        ticket.addView(TextView(this).apply {
            text = "Hold is saved per app. Closing & reopening won\u2019t reset the timer."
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
        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(buildDisabledComposer("Hold active \u00B7 try again in ${Ui.formatClockShort(holdLeftMs)}", trackHold = true))

        setContentView(outer)
        Ui.applyStatusBarInset(outer)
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
        submittedReason = reason
        lastError = null
        val apiKey = Prefs.getApiKey(this)
        val token = ++requestToken
        buildInputScreen()

        Thread {
            val res = GeminiClient.ask(apiKey, appLabel, reason)
            runOnUiThread {
                if (isFinishing || isDestroyed || token != requestToken) return@runOnUiThread
                isSending = false

                completeExpiredSessionIfNeeded()
                if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || Prefs.isBreakActive(this)) {
                    buildScreen()
                    return@runOnUiThread
                }

                res.onSuccess { verdict ->
                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        clearHold(targetPkg)
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        Prefs.notePass(this, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()
                        passMinutes = verdict.minutes
                        passReply = verdict.reply
                        buildPassScreen(verdict.minutes, verdict.reply)
                    } else {
                        val until = System.currentTimeMillis() + 5 * 60_000L
                        setHoldUntil(targetPkg, until)
                        passReply = verdict.reply
                        buildHoldScreen(5 * 60_000L)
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
        /** المفتاح اللي الخدمة بتبعت بيه اسم التطبيق اللي اتحجب (نفس الاسم زي 1.9). */
        const val EXTRA_PACKAGE = "extra_pkg"
    }
}
