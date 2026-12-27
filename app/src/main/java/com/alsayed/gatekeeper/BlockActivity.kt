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
    private var appLabel = "التطبيق"
    private var requestToken = 0
    private var isSending = false
    private var reasonSent = false
    private var holdRemainingSec = 0
    private var passMinutes = 0
    private var passShown = false

    private val handler = Handler(Looper.getMainLooper())
    private var holdTimerTv: TextView? = null
    private var sessionTimerTv: TextView? = null
    private var sessionSubtitleTv: TextView? = null
    private var chatScroll: ScrollView? = null
    private var chatContainer: LinearLayout? = null
    private var composerInput: EditText? = null
    private var sendBtn: TextView? = null
    private var composerBar: LinearLayout? = null
    private var loadingBubble: View? = null

    private val holdTick = object : Runnable {
        override fun run() {
            if (holdRemainingSec > 0) {
                holdRemainingSec--
                holdTimerTv?.text = Ui.formatClockShort(holdRemainingSec * 1000L)
                if (holdRemainingSec > 0) {
                    handler.postDelayed(this, 1000L)
                    return
                }
            }
            // العدّاد خلص: امسح الموعد المحفوظ وافتح استئذان جديد بسبب جديد.
            clearHold(targetPkg)
            reasonSent = false
            buildScreen()
        }
    }

    private val sessionTick = object : Runnable {
        override fun run() {
            val active = Prefs.isSessionActive(this@BlockActivity)
            val paused = Prefs.isSessionPaused(this@BlockActivity)
            if (!active && !paused) {
                Prefs.endSession(this@BlockActivity)
                Prefs.settleSession(this@BlockActivity)
                buildScreen()
                return
            }
            val left = if (active) Prefs.sessionLeftMs(this@BlockActivity) else Prefs.pausedLeftMs(this@BlockActivity)
            if (active && left <= 0L) {
                Prefs.endSession(this@BlockActivity)
                Prefs.settleSession(this@BlockActivity)
                buildScreen()
                return
            }
            sessionTimerTv?.text = Ui.formatClock(left)
            sessionSubtitleTv?.text = if (active) "جلسة تركيز شغالة حالياً" else "الجلسة متوقفة مؤقتاً"
            if (active) {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        resetAndRead(intent)
        buildScreen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resetAndRead(intent)
        buildScreen()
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

    // الحجز (HOLD) بيتحفظ لكل تطبيق في ملف SharedPreferences خاص بالواجهة،
    // عشان لو قفل الشاشة وفتح التطبيق تاني يلاقي نفس العدّاد شغال.
    private fun holdPrefs() = getSharedPreferences("gatekeeper_ui_holds", Context.MODE_PRIVATE)

    private fun holdUntil(pkg: String): Long =
        if (pkg.isEmpty()) 0L else holdPrefs().getLong("hold_until_" + pkg, 0L)

    private fun setHoldUntil(pkg: String, until: Long) {
        if (pkg.isEmpty()) return
        holdPrefs().edit().putLong("hold_until_" + pkg, until).apply()
    }

    private fun clearHold(pkg: String) {
        if (pkg.isEmpty()) return
        holdPrefs().edit().remove("hold_until_" + pkg).apply()
    }

    private fun resetAndRead(intent: Intent?) {
        requestToken++
        handler.removeCallbacksAndMessages(null)
        isSending = false
        reasonSent = false
        holdRemainingSec = 0
        passMinutes = 0
        passShown = false
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        appLabel = Ui.safeAppLabel(this, targetPkg)

        val holdLeftMs = holdUntil(targetPkg) - System.currentTimeMillis()
        if (holdLeftMs > 0L) {
            holdRemainingSec = ((holdLeftMs + 999L) / 1000L).toInt()
        } else {
            holdRemainingSec = 0
            if (holdUntil(targetPkg) != 0L) clearHold(targetPkg)
        }
    }

    private fun buildScreen() {
        handler.removeCallbacksAndMessages(null)
        holdTimerTv = null
        sessionTimerTv = null
        sessionSubtitleTv = null
        composerBar = null

        if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)) {
            buildSessionLockScreen()
        } else {
            buildCheckInScreen()
        }
    }

    private fun buildSessionLockScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = SessionBackdropDrawable()
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 32), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 32))
        }

        val icon = ImageView(this).apply {
            setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)).apply {
            bottomMargin = Ui.dp(this@BlockActivity, 16)
        })

        root.addView(Ui.capsLabel(this, "SESSION LOCK", Ui.SAGE))

        sessionSubtitleTv = TextView(this).apply {
            text = if (Prefs.isSessionActive(this@BlockActivity)) "جلسة تركيز شغالة حالياً" else "الجلسة متوقفة مؤقتاً"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 14))
        }
        root.addView(sessionSubtitleTv)

        sessionTimerTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 58f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            val left = if (Prefs.isSessionActive(this@BlockActivity)) {
                Prefs.sessionLeftMs(this@BlockActivity)
            } else {
                Prefs.pausedLeftMs(this@BlockActivity)
            }
            text = Ui.formatClock(left)
        }
        root.addView(sessionTimerTv)

        root.addView(TextView(this).apply {
            text = "مفيش استئذان لـ $appLabel في وسط جلسة التركيز."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Color.parseColor("#C7D0BF"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 32))
        })

        root.addView(Ui.creamButton(this, "رجوع للشاشة الرئيسية") {
            goHomeAndFinish()
        })

        setContentView(root)
        handler.post(sessionTick)
    }

    private fun buildCheckInScreen() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = AmbientBackgroundDrawable(Color.parseColor("#1D281D"), Ui.BG, 0.25f)
        }

        val topBar = FrameLayout(this).apply {
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10))
        }

        val closeBtn = TextView(this).apply {
            text = "×"
            typeface = Ui.SANS_MEDIUM
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 20f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            isClickable = true
            setOnClickListener { goHomeAndFinish() }
        }
        topBar.addView(closeBtn, FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.START or Gravity.CENTER_VERTICAL))

        val pillCenter = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(LinearLayout(this@BlockActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 18f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 6), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 6))
                addView(BrandMarkView(this@BlockActivity), LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 15), Ui.dp(this@BlockActivity, 15)).apply {
                    marginEnd = Ui.dp(this@BlockActivity, 6)
                })
                addView(TextView(this@BlockActivity).apply {
                    text = "الحارس · استئذان"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.TEXT)
                })
            })
            addView(TextView(this@BlockActivity).apply {
                text = "$appLabel · وقتك خلص"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@BlockActivity, 5), 0, 0)
            })
        }
        topBar.addView(pillCenter, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        outer.addView(topBar)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        chatScroll = scroll

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }
        chatContainer = list

        val appHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 14))
            addView(ImageView(this@BlockActivity).apply {
                setImageDrawable(Ui.safeAppIcon(this@BlockActivity, targetPkg))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 28), Ui.dp(this@BlockActivity, 28)).apply {
                marginEnd = Ui.dp(this@BlockActivity, 10)
            })
            addView(Ui.capsLabel(this@BlockActivity, "SAVE YOUR LIFE", Ui.DIM, 10f))
        }
        list.addView(appHeader)

        addGatekeeperBubble("إنت عايز تفتح $appLabel ليه بالظبط؟")

        scroll.addView(list)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 18))
        }

        val input = EditText(this).apply {
            hint = "رد على الحارس..."
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 15f
            maxLines = 3
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 24f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 12))
        }
        composerInput = input

        val send = TextView(this).apply {
            text = "↑"
            typeface = Ui.SANS_MEDIUM
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Ui.INK)
            background = Ui.roundRect(Color.parseColor("#474E41"), Ui.dpf(this@BlockActivity, 24f))
            isClickable = true
            isFocusable = true
            setOnClickListener { sendMessage() }
        }
        sendBtn = send

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshSendButtonStyle()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        bar.addView(
            input,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@BlockActivity, 10)
            }
        )
        bar.addView(send, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        outer.addView(bar)
        composerBar = bar

        // لو فيه HOLD لسه شغال للتطبيق ده: نفس العدّاد، ومن غير خانة سبب.
        if (holdRemainingSec > 0) {
            addHoldTicket(resume = true)
        }

        setContentView(outer)
    }

    private fun refreshSendButtonStyle() {
        val send = sendBtn ?: return
        val enabled = !isSending && !reasonSent && holdRemainingSec <= 0 && !passShown && !composerInput?.text.isNullOrBlank()
        send.background = Ui.roundRect(if (enabled) Ui.SAGE else Color.parseColor("#353B31"), Ui.dpf(this, 24f))
        send.setTextColor(if (enabled) Ui.INK else Ui.DIM)
    }

    private fun setComposerEnabled(enabled: Boolean) {
        composerInput?.isEnabled = enabled
        composerInput?.alpha = if (enabled) 1f else 0.45f
        sendBtn?.isEnabled = enabled
        refreshSendButtonStyle()
    }

    private fun scrollToBottom() {
        chatScroll?.post {
            chatScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun addUserBubble(text: String) {
        val container = chatContainer ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }
        val bubble = TextView(this).apply {
            this.text = text
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            setTextColor(Ui.INK)
            background = Ui.roundRect(Ui.SAGE, Ui.dpf(this@BlockActivity, 20f))
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 11))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        }
        row.addView(bubble)
        container.addView(row)
        scrollToBottom()
    }

    private fun addGatekeeperBubble(text: String) {
        val container = chatContainer ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }
        val bubble = TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 15f
            setTextColor(Ui.TEXT)
            setLineSpacing(Ui.dpf(this@BlockActivity, 3f), 1.15f)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 20f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 11))
            maxWidth = (resources.displayMetrics.widthPixels * 0.80f).toInt()
        }
        row.addView(bubble)
        container.addView(row)
        scrollToBottom()
    }

    private fun addErrorBubble(text: String) {
        val container = chatContainer ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }
        val bubble = TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Ui.RED)
            setLineSpacing(Ui.dpf(this@BlockActivity, 3f), 1.15f)
            background = Ui.roundRect(Ui.ERROR_BG, Ui.dpf(this@BlockActivity, 18f), Ui.ERROR_LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 11))
            maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        }
        row.addView(bubble)
        container.addView(row)
        scrollToBottom()
    }

    private fun showLoadingBubble() {
        val container = chatContainer ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 6))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@BlockActivity, 20f), Ui.LINE, Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
            addView(ProgressBar(this@BlockActivity).apply {
                isIndeterminate = true
            }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18)).apply {
                marginEnd = Ui.dp(this@BlockActivity, 8)
            })
            addView(TextView(this@BlockActivity).apply {
                text = "الحارس بيراجع كلامك..."
                typeface = Ui.SANS
                textSize = 13.5f
                setTextColor(Ui.MUTED)
            })
        }
        row.addView(box)
        loadingBubble = row
        container.addView(row)
        scrollToBottom()
    }

    private fun removeLoadingBubble() {
        loadingBubble?.let { chatContainer?.removeView(it) }
        loadingBubble = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addPassTicket(minutes: Int) {
        val container = chatContainer ?: return
        passShown = true
        passMinutes = minutes
        setComposerEnabled(false)

        val ticket = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.CREAM, showPerforation = true, splitFraction = 0.72f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this@BlockActivity, 126)
            ).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val mainPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BlockActivity, 22), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16))
        }

        val topMeta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@BlockActivity, "PASS", Color.parseColor("#6E6856"), 10.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@BlockActivity).apply {
                text = appLabel
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Color.parseColor("#6E6856"))
                Ui.singleLineEllipsize(this)
            })
        }

        val minutesTv = TextView(this).apply {
            text = "$minutes min"
            typeface = Ui.SERIF
            textSize = 36f
            setTextColor(Ui.INK)
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, 0)
        }

        mainPart.addView(topMeta)
        mainPart.addView(minutesTv)

        val stubPart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { launchUnlockedApp() }
            addView(Ui.capsLabel(this@BlockActivity, "افتح", Color.parseColor("#5F5A4B"), 11f).apply {
                letterSpacing = 0.08f
                gravity = Gravity.CENTER
            })
            addView(TextView(this@BlockActivity).apply {
                text = "→"
                typeface = Ui.SANS_MEDIUM
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#5F5A4B"))
                background = Ui.roundRect(Color.parseColor("#E3DCC7"), Ui.dpf(this@BlockActivity, 20f), Color.parseColor("#C2BAA4"), Ui.dp(this@BlockActivity, 1).coerceAtLeast(1))
            }, LinearLayout.LayoutParams(Ui.dp(this@BlockActivity, 40), Ui.dp(this@BlockActivity, 40)).apply {
                topMargin = Ui.dp(this@BlockActivity, 8)
            })
        }

        var downX = 0f
        stubPart.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    false
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(event.x - downX) > Ui.dp(this, 18)) {
                        launchUnlockedApp()
                        true
                    } else {
                        v.performClick()
                    }
                }
                else -> false
            }
        }

        ticket.addView(mainPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.72f))
        ticket.addView(stubPart, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.28f))
        container.addView(ticket)
        scrollToBottom()
    }

    private fun addHoldTicket(resume: Boolean = false) {
        val container = chatContainer ?: return
        if (!resume) {
            holdRemainingSec = 5 * 60
            setHoldUntil(targetPkg, System.currentTimeMillis() + holdRemainingSec * 1000L)
        }
        setComposerEnabled(false)
        composerBar?.visibility = View.GONE

        val ticket = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = TicketBackgroundDrawable(this@BlockActivity, Ui.CREAM, showPerforation = false)
            setPadding(Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 20), Ui.dp(this@BlockActivity, 16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@BlockActivity, 14)
                bottomMargin = Ui.dp(this@BlockActivity, 8)
            }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(Ui.capsLabel(this@BlockActivity, "HOLD", Color.parseColor("#B5544A"), 10.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@BlockActivity).apply {
                text = "$appLabel 🔒"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Color.parseColor("#6E6856"))
            })
        }

        val bigHold = TextView(this).apply {
            text = "مش دلوقتي"
            typeface = Ui.SERIF
            textSize = 31f
            setTextColor(Ui.INK)
            setPadding(0, Ui.dp(this@BlockActivity, 6), 0, Ui.dp(this@BlockActivity, 12))
        }

        val sep = View(this).apply {
            setBackgroundColor(Color.parseColor("#DDD6C2"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this@BlockActivity, 1).coerceAtLeast(1)
            ).apply { bottomMargin = Ui.dp(this@BlockActivity, 12) }
        }

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val timerTv = TextView(this).apply {
            text = Ui.formatClockShort(holdRemainingSec * 1000L)
            typeface = Ui.SERIF
            textSize = 26f
            setTextColor(Ui.INK)
            textDirection = View.TEXT_DIRECTION_LTR
        }
        holdTimerTv = timerTv

        val okBtn = TextView(this).apply {
            text = "تمام"
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Ui.CREAM)
            background = Ui.roundRect(Ui.INK, Ui.dpf(this@BlockActivity, 20f))
            setPadding(Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 10))
            isClickable = true
            setOnClickListener { goHomeAndFinish() }
        }

        bottomRow.addView(timerTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottomRow.addView(okBtn)

        ticket.addView(topRow)
        ticket.addView(bigHold)
        ticket.addView(sep)
        ticket.addView(bottomRow)
        container.addView(ticket)
        scrollToBottom()

        handler.removeCallbacks(holdTick)
        handler.postDelayed(holdTick, 1000L)
    }

    // سبب واحد، إرسال واحد، ورد واحد من الحارس. مفيش محادثة ولا رسالة تانية.
    private fun sendMessage() {
        if (isSending || reasonSent || holdRemainingSec > 0 || passShown) return
        val input = composerInput ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return

        input.setText("")
        addUserBubble(text)
        val apiKey = Prefs.getApiKey(this)
        val token = ++requestToken

        reasonSent = true
        isSending = true
        setComposerEnabled(false)
        showLoadingBubble()

        Thread {
            val res = GeminiClient.ask(apiKey, appLabel, text)
            runOnUiThread {
                if (isFinishing || isDestroyed || token != requestToken) return@runOnUiThread
                isSending = false
                removeLoadingBubble()

                res.onSuccess { verdict ->
                    composerBar?.visibility = View.GONE
                    addGatekeeperBubble(verdict.reply)

                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        Prefs.notePass(this, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()
                        addPassTicket(verdict.minutes)
                    } else {
                        addHoldTicket()
                    }
                }.onFailure { err ->
                    // مفيش رد من الحارس: التطبيق لسه مقفول، وممكن يبعت السبب تاني.
                    reasonSent = false
                    addErrorBubble(err.message ?: "حصل خطأ في الاتصال. التطبيق لسه مقفول.")
                    setComposerEnabled(true)
                }
            }
        }.start()
    }

    private fun launchUnlockedApp() {
        if (!passShown || passMinutes <= 0) return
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
        // GatekeeperService بيفتح الشاشة دي بالمفتاح ده — نفس اسم 1.8.
        const val EXTRA_PACKAGE = "extra_pkg"
    }
}
