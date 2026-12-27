package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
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
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * شاشة الـCheck In على شكل كارت PASS / HOLD:
 * سؤال الحارس في كارت داكن فوق، ردّك في فقاعة ساج، وتحتهم كارت القرار:
 * PASS بالدقايق المسموحة وزرار سحب يفتح التطبيق، أو HOLD بعدّاد و«مش دلوقتي».
 * المحادثة كلها (history) بتتبعت للحارس زي 1.7، ومنطق القرار نفسه ما اتغيّرش.
 */
class BlockActivity : Activity() {

    private var targetPkg: String = ""
    private var appLabel: String = "التطبيق"

    private var chatHolder: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    private var messageInput: EditText? = null
    private var sendButton: TextView? = null
    private var verdictHolder: LinearLayout? = null
    private var statusText: TextView? = null

    private var isLoading = false
    private var sessionMode = false
    private var sessionClock: TextView? = null
    private var sessionTrack: LinearLayout? = null

    private val history = mutableListOf<GeminiClient.Turn>()
    private val chatLog = mutableListOf<Pair<String, Boolean>>()

    private var verdictKind: String = ""          // PASS / HOLD
    private var verdictMinutes: Int = 0
    private var holdDeadline: Long = 0L
    private var holdLeft: Long = 0L
    private var holdCard: LinearLayout? = null
    private var holdClock: TextView? = null

    private val handler = Handler(Looper.getMainLooper())

    private val secondTicker = object : Runnable {
        override fun run() {
            if (sessionMode) {
                tickSession()
                handler.postDelayed(this, 1000L)
                return
            }
            if (holdDeadline > 0L) {
                val left = holdDeadline - System.currentTimeMillis()
                holdLeft = if (left < 0L) 0L else left
                holdClock?.text = clock(holdLeft)
                if (holdLeft <= 0L) {
                    holdDeadline = 0L
                    messageInput?.isEnabled = true
                    sendButton?.isEnabled = true
                    sendButton?.alpha = 1f
                    handler.removeCallbacks(this)
                } else {
                    handler.postDelayed(this, 1000L)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor(Ui.BG)
        window.navigationBarColor = Color.parseColor(Ui.BG)
        readTarget(intent)
        buildUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTarget(intent)
        history.clear()
        chatLog.clear()
        verdictKind = ""
        holdDeadline = 0L
        holdLeft = 0L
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
            targetPkg.ifBlank { getString(R.string.check_app_fallback) }
        }
    }

    private fun clock(ms: Long): String {
        val total = if (ms < 0L) 0L else ms / 1000L
        return String.format("%d:%02d", total / 60L, total % 60L)
    }

    // ---------- البناء ----------

    private fun buildUi() {
        handler.removeCallbacks(secondTicker)
        sessionClock = null
        sessionTrack = null
        chatHolder = null
        chatScroll = null
        messageInput = null
        sendButton = null
        verdictHolder = null
        statusText = null
        holdCard = null
        holdClock = null
        sessionMode = Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.parseColor(Ui.BG))
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }

        root.addView(buildHead())

        val content = Ui.column(this)
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(content)
        }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        if (sessionMode) {
            buildSession(content)
        } else {
            buildCheckIn(content)
        }

        setContentView(root)

        if (sessionMode) {
            tickSession()
            handler.post(secondTicker)
        } else if (holdDeadline > 0L) {
            handler.post(secondTicker)
        }
    }

    private fun buildHead(): LinearLayout {
        val head = Ui.row(this).apply {
            setPadding(0, 0, 0, Ui.dp(this@BlockActivity, 16))
        }

        val close = Ui.text(this, "✕", 15f, Ui.MUTED, medium = true, gravity = Gravity.CENTER).apply {
            background = Ui.round(this@BlockActivity, Ui.SURFACE_2, 999)
            isClickable = true
            setOnClickListener { goHomeAndFinish() }
        }
        head.addView(close, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))

        val titles = Ui.column(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 10), 0)
        }
        val pill = Ui.text(
            this,
            if (sessionMode) getString(R.string.block_session_badge) else getString(R.string.check_pill),
            11.5f,
            Ui.TEXT,
            medium = true,
            gravity = Gravity.CENTER
        ).apply {
            background = Ui.round(this@BlockActivity, Ui.SURFACE_2, 999, Ui.LINE)
            setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 7), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 7))
        }
        titles.addView(pill)
        titles.addView(
            Ui.text(this, getString(R.string.check_sub, appLabel), 10.5f, Ui.DIM, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )
        head.addView(titles, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 1)))
        return head
    }

    // ---------- وضع الجلسة ----------

    private fun buildSession(content: LinearLayout) {
        val card = Ui.card(this, Ui.SURFACE, 24, Ui.LINE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 26), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 26))
        }
        card.addView(
            Ui.text(this, getString(R.string.session_running), 12f, Ui.SAGE, medium = true, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        val value = Ui.text(this, clock(Prefs.sessionLeftMs(this)), 52f, Ui.TEXT, serif = true, gravity = Gravity.CENTER)
        sessionClock = value
        card.addView(value, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8)))

        val track = LinearLayout(this).apply { background = Ui.round(this@BlockActivity, Ui.LINE, 999) }
        sessionTrack = track
        card.addView(
            track,
            LinearLayout.LayoutParams(Ui.dp(this, 140), Ui.dp(this, 2)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@BlockActivity, 14)
            }
        )

        card.addView(
            Ui.text(this, getString(R.string.block_session_subtitle), 13f, Ui.MUTED, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 16))
        )
        card.addView(
            Ui.text(this, getString(R.string.block_session_note), 11.5f, Ui.DIM, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8))
        )

        content.addView(card, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8)))
        content.addView(
            Ui.button(this, getString(R.string.block_session_back), Ui.INK, Ui.CREAM, 999, 15f) { goHomeAndFinish() },
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), top = Ui.dp(this, 16))
        )
    }

    private fun tickSession() {
        val left = Prefs.sessionLeftMs(this)
        if (left <= 0L && !Prefs.isSessionPaused(this)) {
            Prefs.endSession(this)
            Prefs.settleSession(this)
            handler.removeCallbacks(secondTicker)
            sessionMode = false
            buildUi()
            return
        }
        sessionClock?.text = clock(left)
        val total = Prefs.getSessionMinutes(this) * 60_000L
        val track = sessionTrack
        if (track != null && total > 0L) {
            Ui.setProgress(track, ((total - left).toFloat() / total.toFloat()).coerceIn(0f, 1f))
        }
    }

    // ---------- الـCheck In ----------

    private fun buildCheckIn(content: LinearLayout) {
        val question = Ui.card(this, Ui.SURFACE_2, 22, Ui.LINE).apply {
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 18))
        }
        question.addView(
            Ui.text(this, getString(R.string.check_question, appLabel), 20f, Ui.TEXT, serif = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        content.addView(question, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        chatHolder = Ui.column(this).apply { setPadding(0, Ui.dp(this@BlockActivity, 10), 0, Ui.dp(this@BlockActivity, 4)) }
        chatScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(chatHolder)
        }
        content.addView(chatScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 190)))

        if (chatLog.isEmpty()) {
            addBubble(getString(R.string.block_chat_open), false, remember = false)
        } else {
            for (entry in chatLog) addBubble(entry.first, entry.second, remember = false)
        }

        verdictHolder = Ui.column(this)
        content.addView(verdictHolder, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6)))
        if (verdictKind.isNotEmpty()) drawVerdict()

        statusText = Ui.text(this, "", 11.5f, Ui.AMBER, gravity = Gravity.CENTER).apply {
            visibility = View.GONE
        }
        content.addView(statusText, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6)))

        // صف الرد
        val input = EditText(this).apply {
            hint = getString(R.string.check_reply_hint)
            setHintTextColor(Color.parseColor(Ui.DIM))
            setTextColor(Color.parseColor(Ui.TEXT))
            textSize = 14f
            minLines = 1
            maxLines = 3
            background = Ui.round(this@BlockActivity, Ui.SURFACE, 999, Ui.LINE)
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 13), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 13))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }
        messageInput = input

        val send = Ui.text(this, "↑", 17f, Ui.INK, medium = true, gravity = Gravity.CENTER).apply {
            background = Ui.round(this@BlockActivity, Ui.SAGE, 999)
            isClickable = true
            setOnClickListener { sendMessage() }
        }
        sendButton = send

        val row = Ui.row(this).apply {
            setPadding(0, Ui.dp(this@BlockActivity, 10), 0, 0)
        }
        row.addView(input, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(send, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)).apply {
            marginStart = Ui.dp(this@BlockActivity, 8)
        })
        content.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        if (holdDeadline > 0L && holdLeft > 0L) setInputEnabled(false)
    }

    private fun addBubble(text: String, fromUser: Boolean, remember: Boolean = true) {
        val holder = chatHolder ?: return
        if (remember) chatLog.add(text to fromUser)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, Ui.dp(this@BlockActivity, 4), 0, Ui.dp(this@BlockActivity, 4))
        }
        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor(if (fromUser) Ui.INK else Ui.TEXT))
            textSize = 13.5f
            typeface = Ui.sans()
            setLineSpacing(Ui.dp(this@BlockActivity, 2).toFloat(), 1f)
            background = Ui.round(
                this@BlockActivity,
                if (fromUser) Ui.SAGE else Ui.SURFACE_2,
                18,
                if (fromUser) null else Ui.LINE
            )
            setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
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
            setPadding(0, Ui.dp(this@BlockActivity, 4), 0, Ui.dp(this@BlockActivity, 4))
        }
        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor(Ui.RED))
            textSize = 12.5f
            typeface = Ui.sans()
            background = Ui.round(this@BlockActivity, "#2A1714", 18, "#5A2A22")
            setPadding(Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10), Ui.dp(this@BlockActivity, 14), Ui.dp(this@BlockActivity, 10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        }
        row.addView(bubble)
        holder.addView(row)
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- كارت القرار ----------

    private fun drawVerdict() {
        val holder = verdictHolder ?: return
        holder.removeAllViews()
        holdCard = null
        holdClock = null
        if (verdictKind == "PASS") holder.addView(buildPassCard()) else holder.addView(buildHoldCard())
    }

    private fun buildPassCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Ui.round(this@BlockActivity, Ui.CREAM, 22)
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16))
        }

        val left = Ui.column(this)
        val topRow = Ui.row(this)
        topRow.addView(Ui.caps(this, getString(R.string.pass_caps), "#6F7157", 10.5f), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(Ui.text(this, appLabel, 11f, "#8A8B72"))
        left.addView(topRow, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        left.addView(
            Ui.text(this, getString(R.string.pass_minutes, verdictMinutes), 34f, Ui.INK, serif = true),
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )
        card.addView(left, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#D8D2BE"))
        }
        card.addView(divider, LinearLayout.LayoutParams(Ui.dp(this, 1), Ui.dp(this, 62)).apply {
            marginStart = Ui.dp(this@BlockActivity, 12)
            marginEnd = Ui.dp(this@BlockActivity, 12)
        })

        val pull = Ui.column(this).apply { gravity = Gravity.CENTER }
        pull.addView(Ui.caps(this, getString(R.string.pass_pull), "#6F7157", 9.5f))
        val arrow = Ui.text(this, "→", 16f, Ui.INK, medium = true, gravity = Gravity.CENTER).apply {
            background = Ui.round(this@BlockActivity, Ui.CREAM_2, 999, "#CFC8B2")
            isClickable = true
            setOnClickListener { openTargetApp() }
        }
        pull.addView(arrow, LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)).apply {
            topMargin = Ui.dp(this@BlockActivity, 6)
        })
        card.addView(pull, LinearLayout.LayoutParams(Ui.dp(this, 56), LinearLayout.LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun buildHoldCard(): LinearLayout {
        val card = Ui.column(this).apply {
            background = Ui.round(this@BlockActivity, Ui.CREAM, 22)
            setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16), Ui.dp(this@BlockActivity, 16))
        }
        val topRow = Ui.row(this)
        topRow.addView(Ui.caps(this, getString(R.string.hold_caps), "#B4614F", 10.5f), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(Ui.text(this, appLabel + "  🔒", 11f, "#8A8B72"))
        card.addView(topRow, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        card.addView(
            Ui.text(this, getString(R.string.hold_title), 28f, Ui.INK, serif = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 4))
        )

        val row = Ui.row(this).apply { setPadding(0, Ui.dp(this@BlockActivity, 10), 0, 0) }
        val clockView = Ui.text(this, clock(holdLeft), 22f, Ui.INK, serif = true)
        holdClock = clockView
        row.addView(clockView, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            Ui.text(this, getString(R.string.hold_done), 12.5f, Ui.CREAM, medium = true, gravity = Gravity.CENTER).apply {
                background = Ui.round(this@BlockActivity, Ui.INK, 999)
                setPadding(Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 9), Ui.dp(this@BlockActivity, 18), Ui.dp(this@BlockActivity, 9))
                isClickable = true
                setOnClickListener { goHomeAndFinish() }
            }
        )
        card.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        card.addView(
            Ui.text(this, getString(R.string.hold_note), 10.5f, "#8A8B72"),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8))
        )
        holdCard = card
        return card
    }

    private fun setInputEnabled(enabled: Boolean) {
        messageInput?.isEnabled = enabled
        sendButton?.isEnabled = enabled
        sendButton?.alpha = if (enabled) 1f else 0.45f
    }

    // ---------- الإرسال ----------

    private fun sendMessage() {
        if (isLoading || sessionMode) return
        if (holdDeadline > 0L && holdLeft > 0L) {
            statusText?.visibility = View.VISIBLE
            statusText?.text = getString(R.string.hold_note)
            return
        }
        val input = messageInput ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) {
            statusText?.visibility = View.VISIBLE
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
                    history.add(GeminiClient.Turn(false, verdict.raw))
                    addBubble(verdict.reply, false)

                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        Prefs.notePass(this, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()
                        verdictKind = "PASS"
                        verdictMinutes = verdict.minutes
                        holdDeadline = 0L
                        holdLeft = 0L
                        drawVerdict()
                        setInputEnabled(true)
                    } else {
                        verdictKind = "HOLD"
                        holdLeft = HOLD_WINDOW_MS
                        holdDeadline = System.currentTimeMillis() + HOLD_WINDOW_MS
                        drawVerdict()
                        setInputEnabled(false)
                        handler.removeCallbacks(secondTicker)
                        handler.post(secondTicker)
                    }
                }.onFailure { err ->
                    addErrorBubble(
                        getString(R.string.check_error) + "\n" +
                            (err.message ?: "")
                    )
                }
            }
        }.start()
    }

    private fun setLoading(loading: Boolean) {
        isLoading = loading
        setInputEnabled(!loading)
        statusText?.visibility = if (loading) View.VISIBLE else View.GONE
        statusText?.setTextColor(Color.parseColor(Ui.MUTED))
        statusText?.text = getString(R.string.check_thinking)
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
        private const val HOLD_WINDOW_MS = 5 * 60 * 1000L
    }
}
