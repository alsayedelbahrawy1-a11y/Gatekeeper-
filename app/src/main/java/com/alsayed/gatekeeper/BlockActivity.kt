package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/**
 * شاشة القفل. منطق 1.6 زي ما هو (Gemini + Prefs + GatekeeperService)، والتغيير الوحيد:
 * الـCheck In بقى محادثة — رسالتك في فقاعة، رد الحارس تحتها، وتقدر تكمل كلام،
 * والحارس بيشوف المحادثة كلها قبل ما يرد.
 *
 * ولو فيه جلسة تركيز شغالة، الشاشة بتعرض الوقت الباقي بدل المحادثة: مفيش نافذة فتح
 * في وسط الجلسة.
 */
class BlockActivity : Activity() {

    private val cBg = "#090D16"
    private val cCard = "#121826"
    private val cBorder = "#1F293D"
    private val cField = "#0D1421"
    private val cText = "#E8EEF9"
    private val cMuted = "#8A97AD"
    private val cDim = "#5C6880"
    private val cSky = "#38BDF8"
    private val cGreen = "#34D399"
    private val cRed = "#F87171"
    private val cAmber = "#FBBF24"

    private var targetPkg: String = ""
    private var appLabel: String = "التطبيق"

    private var chatHolder: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    private var messageInput: EditText? = null
    private var inputRow: LinearLayout? = null
    private var statusText: TextView? = null
    private var sendBtn: TextView? = null
    private var openAppBtn: TextView? = null
    private var spinner: ProgressBar? = null
    private var loadingRow: LinearLayout? = null

    private var isLoading = false
    private var sessionMode = false
    private var sessionClock: TextView? = null
    private var sessionBar: ProgressBar? = null

    private val history = mutableListOf<GeminiClient.Turn>()
    private val chatLog = mutableListOf<Pair<String, Boolean>>()
    private val handler = Handler(Looper.getMainLooper())

    private val sessionTicker = object : Runnable {
        override fun run() {
            if (!sessionMode) return
            val left = Prefs.getSessionEnd(this@BlockActivity) - System.currentTimeMillis()
            if (left <= 0L) {
                // الجلسة خلصت والشاشة لسه مفتوحة: نرجع لوضع المحادثة العادي.
                sessionMode = false
                buildUi()
                return
            }
            sessionClock?.text = clock(left)
            val total = Prefs.getSessionMinutes(this@BlockActivity) * 60_000L
            if (total > 0L) {
                val elapsed = total - left
                sessionBar?.progress = (elapsed * 100L / total).toInt().coerceIn(0, 100)
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readTarget(intent)
        buildUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTarget(intent)
        history.clear()
        chatLog.clear()
        buildUi()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun readTarget(intent: Intent?) {
        targetPkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        appLabel = try {
            val info = packageManager.getApplicationInfo(targetPkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            targetPkg.ifBlank { "التطبيق" }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun color(hex: String): Int = Color.parseColor(hex)

    private fun box(fill: String, radiusDp: Int, stroke: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color(fill))
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), color(stroke))
        }
    }

    private fun clock(ms: Long): String {
        val total = if (ms < 0L) 0L else ms / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    private fun actionButton(
        text: String,
        fg: String,
        fill: String,
        border: String?,
        size: Float = 15f,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color(fg))
            textSize = size
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = box(fill, 14, border)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    private fun buildUi() {
        handler.removeCallbacks(sessionTicker)
        sessionClock = null
        sessionBar = null
        chatHolder = null
        chatScroll = null
        messageInput = null
        inputRow = null
        statusText = null
        sendBtn = null
        openAppBtn = null
        spinner = null
        loadingRow = null
        sessionMode = Prefs.isSessionActive(this)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(color(cBg))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(26), dp(18), dp(26))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_HORIZONTAL
            background = box(cCard, 24, cBorder)
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }

        val badge = TextView(this).apply {
            text = getString(if (sessionMode) R.string.block_session_badge else R.string.block_badge)
            setTextColor(color(if (sessionMode) cGreen else cSky))
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = if (sessionMode) {
                box("#0E2A22", 999, "#1E5C46")
            } else {
                box("#0E2233", 999, "#1B4A63")
            }
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }

        val badgeWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, 0, dp(14))
        }
        badgeWrap.addView(badge)

        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color("#16203A"))
                setStroke(dp(1), color("#24405F"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88))
        }

        val iconView = ImageView(this).apply {
            try {
                setImageDrawable(packageManager.getApplicationIcon(targetPkg))
            } catch (_: Exception) {
            }
            setPadding(dp(20), dp(20), dp(20), dp(20))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(iconView)

        val iconWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        iconWrap.addView(frame)

        val title = TextView(this).apply {
            text = getString(R.string.block_title, appLabel)
            setTextColor(color(cText))
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }

        val subtitle = TextView(this).apply {
            text = getString(
                if (sessionMode) R.string.block_session_subtitle else R.string.block_subtitle
            )
            setTextColor(color(cMuted))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(14))
        }

        val fullParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        val gap = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }

        card.addView(badgeWrap, fullParams)
        card.addView(iconWrap, fullParams)
        card.addView(title, fullParams)
        card.addView(subtitle, fullParams)

        if (sessionMode) {
            addSessionBlock(card, fullParams)
        } else {
            addChatBlock(card, fullParams)
        }

        val closeBtn = actionButton(
            getString(if (sessionMode) R.string.block_session_back else R.string.block_close),
            cMuted,
            "#161C2A",
            cBorder,
            13.5f
        ) {
            goHomeAndFinish()
        }
        card.addView(closeBtn, gap)

        root.addView(card, fullParams)
        scroll.addView(root)
        setContentView(scroll)

        if (sessionMode) {
            val left = Prefs.getSessionEnd(this) - System.currentTimeMillis()
            sessionClock?.text = clock(left)
            handler.post(sessionTicker)
        }
    }

    // ---------- وضع جلسة التركيز ----------

    private fun addSessionBlock(card: LinearLayout, fullParams: LinearLayout.LayoutParams) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(color("#0B2B2A"), color("#0B1220"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), color("#1E5C46"))
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val label = TextView(this).apply {
            text = getString(R.string.session_running)
            setTextColor(color(cGreen))
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val countdown = TextView(this).apply {
            text = clock(Prefs.getSessionEnd(this@BlockActivity) - System.currentTimeMillis())
            setTextColor(color(cText))
            textSize = 40f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        }
        sessionClock = countdown

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(color(cGreen))
            progressBackgroundTintList = ColorStateList.valueOf(color("#1B2B3A"))
        }
        sessionBar = bar

        val note = TextView(this).apply {
            text = getString(R.string.block_session_note)
            setTextColor(color(cMuted))
            textSize = 12f
            gravity = Gravity.CENTER
        }

        panel.addView(label, fullParams)
        panel.addView(countdown, fullParams)
        panel.addView(
            bar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(6)
            ).apply { topMargin = dp(6); bottomMargin = dp(10) }
        )
        panel.addView(note, fullParams)

        card.addView(panel, fullParams)
    }

    // ---------- وضع المحادثة (Check In) ----------

    private fun addChatBlock(card: LinearLayout, fullParams: LinearLayout.LayoutParams) {
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(2), 0, dp(2))
        }
        chatHolder = holder

        val scroller = ScrollView(this).apply {
            isFillViewport = false
            setBackgroundColor(Color.TRANSPARENT)
            addView(holder)
        }
        chatScroll = scroller
        card.addView(
            scroller,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(250)
            )
        )

        val spin = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(color(cSky))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
        }
        spinner = spin

        val waitingText = TextView(this).apply {
            text = getString(R.string.block_waiting)
            setTextColor(color(cSky))
            textSize = 12.5f
            setPadding(dp(8), 0, 0, 0)
        }

        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, 0)
            visibility = View.GONE
            addView(spin)
            addView(waitingText)
        }
        loadingRow = loading
        card.addView(loading, fullParams)

        val status = TextView(this).apply {
            textSize = 12.5f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), 0)
            visibility = View.GONE
        }
        statusText = status
        card.addView(status, fullParams)

        val openBtn = actionButton(
            getString(R.string.block_open_app, appLabel),
            "#04170F",
            cGreen,
            "#1E5C46"
        ) {
            openTargetApp()
        }
        openBtn.visibility = View.GONE
        openAppBtn = openBtn
        card.addView(openBtn, fullParams)

        val input = EditText(this).apply {
            hint = getString(R.string.block_chat_hint)
            setHintTextColor(color(cDim))
            setTextColor(color(cText))
            textSize = 14f
            minLines = 1
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            background = box(cField, 14, cBorder)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }
        messageInput = input

        val send = actionButton(
            getString(R.string.block_send_short),
            "#04121F",
            cSky,
            null,
            14f
        ) {
            sendMessage()
        }
        send.setPadding(dp(18), dp(12), dp(18), dp(12))
        sendBtn = send

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(
                input,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )
            addView(
                send,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            )
        }
        inputRow = row
        card.addView(row, gapParams())

        // لو الشاشة اتبنت تاني بعد جلسة أو بعد رد سابق، بنرجّع المحادثة اللي فاتت.
        if (chatLog.isEmpty()) {
            addBubble(getString(R.string.block_chat_open), false, false)
        } else {
            for (entry in chatLog) {
                addBubble(entry.first, entry.second, false)
            }
        }
    }

    private fun gapParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
    }

    private fun addBubble(text: String, fromUser: Boolean, remember: Boolean = true) {
        val holder = chatHolder ?: return
        if (remember) chatLog.add(text to fromUser)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(4), 0, dp(4))
        }

        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(color(cText))
            textSize = 13.5f
            setLineSpacing(dp(2).toFloat(), 1f)
            background = if (fromUser) {
                box("#14324A", 16, "#1F4A66")
            } else {
                box("#161E2E", 16, cBorder)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        }

        row.addView(bubble)
        holder.addView(row)
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addErrorBubble(text: String) {
        val holder = chatHolder ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(4), 0, dp(4))
        }
        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(color(cRed))
            textSize = 13f
            background = box("#2A1416", 16, "#7F1D1D")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        }
        row.addView(bubble)
        holder.addView(row)
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun setLoading(loading: Boolean) {
        isLoading = loading
        spinner?.visibility = if (loading) View.VISIBLE else View.GONE
        loadingRow?.visibility = if (loading) View.VISIBLE else View.GONE
        messageInput?.isEnabled = !loading
        sendBtn?.isEnabled = !loading
        sendBtn?.isClickable = !loading
        sendBtn?.alpha = if (loading) 0.45f else 1f
        sendBtn?.text = getString(if (loading) R.string.block_sending else R.string.block_send_short)
    }

    private fun sendMessage() {
        if (isLoading || sessionMode) return
        val input = messageInput ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) {
            statusText?.visibility = View.VISIBLE
            statusText?.setTextColor(color(cAmber))
            statusText?.text = getString(R.string.block_need_reason)
            return
        }

        input.setText("")
        statusText?.visibility = View.GONE
        addBubble(text, true)
        history.add(GeminiClient.Turn(true, text))

        val apiKey = Prefs.getApiKey(this)
        val snapshot = ArrayList(history)
        setLoading(true)

        Thread {
            val result = GeminiClient.ask(apiKey, appLabel, snapshot)
            runOnUiThread {
                setLoading(false)
                result.onSuccess { verdict ->
                    // بنحفظ الرد الخام (DECISION/MINUTES/REPLY) عشان الحارس يشوف صيغته
                    // في الرسالة الجاية، وبنعرض للمستخدم سطر REPLY بس.
                    history.add(GeminiClient.Turn(false, verdict.raw))
                    addBubble(verdict.reply, false)

                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()
                        messageInput?.visibility = View.GONE
                        inputRow?.visibility = View.GONE
                        addBubble(
                            getString(R.string.block_approved, verdict.minutes),
                            false
                        )
                        openAppBtn?.visibility = View.VISIBLE
                    } else {
                        messageInput?.requestFocus()
                    }
                }.onFailure { err ->
                    addErrorBubble(
                        getString(R.string.block_error) + "\n" +
                            (err.message ?: getString(R.string.block_error))
                    )
                }
            }
        }.start()
    }

    private fun openTargetApp() {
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHomeAndFinish()
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_pkg"
    }
}
