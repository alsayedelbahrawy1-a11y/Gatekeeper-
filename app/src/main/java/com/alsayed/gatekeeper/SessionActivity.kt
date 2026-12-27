package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/**
 * شاشة الجلسة: عدّاد تنازلي ضخم بخط سيريف، سطر صغير «فاضل · بتخلص 10:00 ص»،
 * عدد التطبيقات المقفولة، وزرار توقف + إنهاء بدري.
 * ولو مفيش جلسة، نفس الشاشة بتختار المدة وتبدأ.
 */
class SessionActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var picked = 25
    private var customText = ""
    private var clockView: TextView? = null
    private var progressTrack: LinearLayout? = null
    private var pauseButton: TextView? = null
    private var finished = false

    private val ticker = object : Runnable {
        override fun run() {
            if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                if (!finished) {
                    finished = true
                    val minutes = Prefs.getSessionMinutes(this@SessionActivity)
                    Prefs.endSession(this@SessionActivity)
                    Prefs.settleSession(this@SessionActivity)
                    Toast.makeText(
                        this@SessionActivity,
                        getString(R.string.ses_done, minutes),
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
                return
            }
            updateClock()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#101A16")
        window.navigationBarColor = Color.parseColor("#101A16")
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------- الحسابات ----------

    private fun clock(ms: Long): String {
        val total = if (ms < 0L) 0L else ms / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun endsAt(msLeft: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = System.currentTimeMillis() + msLeft
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val hour = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val suffix = if (hour24 < 12) "ص" else "م"
        return String.format("%d:%02d %s", hour, cal.get(Calendar.MINUTE), suffix)
    }

    private fun updateClock() {
        val left = Prefs.sessionLeftMs(this)
        clockView?.text = clock(left)
        val total = Prefs.getSessionMinutes(this) * 60_000L
        val track = progressTrack ?: return
        if (total > 0L) {
            val done = ((total - left).toFloat() / total.toFloat()).coerceIn(0f, 1f)
            Ui.setProgress(track, done)
        }
    }

    // ---------- الشاشة ----------

    private fun render() {
        handler.removeCallbacks(ticker)
        clockView = null
        progressTrack = null
        pauseButton = null

        val root = FrameLayout(this).apply {
            background = Ui.verticalGradient(this@SessionActivity, "#0F1714", "#243127", 0)
        }
        val column = Ui.column(this).apply {
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 34), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 26))
        }
        root.addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val running = Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)

        // رأس الشاشة
        val head = Ui.row(this)
        val titles = Ui.column(this)
        titles.addView(Ui.text(this, getString(R.string.ses_title), 26f, Ui.TEXT, serif = true))
        val kindText = if (running) {
            getString(R.string.ses_kind, Prefs.getSessionMinutes(this))
        } else {
            getString(R.string.ses_kind, picked)
        }
        titles.addView(
            Ui.text(this, kindText, 12f, Ui.MUTED),
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 4))
        )
        head.addView(titles, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val close = Ui.text(this, "✕", 16f, Ui.TEXT, medium = true, gravity = Gravity.CENTER).apply {
            background = Ui.round(this@SessionActivity, "#22FFFFFF", 999)
            isClickable = true
            setOnClickListener { finish() }
        }
        head.addView(close, LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)))
        column.addView(head)

        val spacerTop = View(this)
        column.addView(spacerTop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // العدّاد
        val clockValue = if (running) clock(Prefs.sessionLeftMs(this)) else clock(picked * 60_000L)
        clockView = Ui.text(this, clockValue, 62f, Ui.TEXT, serif = true, gravity = Gravity.CENTER).apply {
            letterSpacing = -0.02f
        }
        column.addView(clockView, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val subline = if (running) {
            if (Prefs.isSessionPaused(this)) {
                getString(R.string.ses_paused)
            } else {
                getString(R.string.ses_left, endsAt(Prefs.sessionLeftMs(this)))
            }
        } else {
            getString(R.string.ses_pick)
        }
        column.addView(
            Ui.text(this, subline, 13f, Ui.MUTED, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )

        val track = LinearLayout(this).apply { background = Ui.round(this@SessionActivity, "#33FFFFFF", 999) }
        progressTrack = track
        column.addView(
            track,
            LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 2)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@SessionActivity, 22)
            }
        )
        if (running) updateClock() else Ui.setProgress(track, 0f)

        val spacerBottom = View(this)
        column.addView(spacerBottom, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        if (running) buildRunningFooter(column) else buildPicker(column)

        setContentView(root)
        if (running && !Prefs.isSessionPaused(this)) handler.post(ticker)
    }

    private fun buildRunningFooter(column: LinearLayout) {
        val blockedCount = Prefs.getBlockedPackages(this).size
        val chipText = if (blockedCount > 0) {
            getString(R.string.ses_apps, blockedCount)
        } else {
            getString(R.string.ses_apps_none)
        }
        val chip = Ui.text(this, chipText, 12f, Ui.TEXT, medium = true, gravity = Gravity.CENTER).apply {
            background = Ui.round(this@SessionActivity, "#26FFFFFF", 999)
            setPadding(Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 9), Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 9))
        }
        column.addView(chip, Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 12)))

        val controls = Ui.row(this).apply {
            setPadding(0, Ui.dp(this@SessionActivity, 16), 0, 0)
        }

        val paused = Prefs.isSessionPaused(this)
        val toggle = Ui.text(
            this,
            if (paused) "▶" else "❚❚",
            16f,
            Ui.TEXT,
            medium = true,
            gravity = Gravity.CENTER
        ).apply {
            background = Ui.round(this@SessionActivity, "#26FFFFFF", 999)
            isClickable = true
            setOnClickListener {
                if (Prefs.isSessionPaused(this@SessionActivity)) {
                    Prefs.resumeSession(this@SessionActivity)
                } else {
                    Prefs.pauseSession(this@SessionActivity)
                }
                render()
            }
        }
        pauseButton = toggle
        controls.addView(toggle, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))

        val end = Ui.button(
            this,
            getString(R.string.ses_end_early),
            Ui.TEXT,
            "#33FFFFFF",
            999,
            15f
        ) { endEarly() }
        controls.addView(
            end,
            Ui.lp(0, Ui.dp(this, 52), 1f, start = Ui.dp(this, 12))
        )
        column.addView(controls, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun buildPicker(column: LinearLayout) {
        column.addView(
            Ui.text(this, getString(R.string.ses_pick), 13f, Ui.MUTED, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14))
        )

        val presets = Ui.row(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 12), 0, 0)
        }
        for (minutes in intArrayOf(25, 50, 90)) {
            val selected = customText.isBlank() && picked == minutes
            val chip = Ui.chip(
                this,
                getString(R.string.session_minutes_short, minutes),
                if (selected) Ui.INK else Ui.TEXT,
                if (selected) Ui.SAGE else "#26FFFFFF",
                if (selected) null else "#33FFFFFF"
            ) {
                picked = minutes
                customText = ""
                render()
            }
            presets.addView(
                chip,
                Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, start = Ui.dp(this, 5), end = Ui.dp(this, 5))
            )
        }
        column.addView(presets, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val custom = EditText(this).apply {
            hint = getString(R.string.ses_custom)
            setHintTextColor(Color.parseColor("#99FFFFFF"))
            setTextColor(Color.parseColor(Ui.TEXT))
            textSize = 14f
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(customText)
            background = Ui.round(this@SessionActivity, "#1FFFFFFF", 999)
            setPadding(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 13), Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 13))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    customText = s?.toString() ?: ""
                    val parsed = customText.toIntOrNull()
                    if (parsed != null && parsed in 1..600) {
                        picked = parsed
                        clockView?.text = clock(parsed * 60_000L)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        column.addView(custom, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 12)))

        val start = Ui.button(this, getString(R.string.ses_start), Ui.INK, Ui.CREAM, 999, 16f) { startNow() }
        column.addView(start, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56), top = Ui.dp(this, 14)))
    }

    private fun startNow() {
        if (picked < 1 || picked > 600) {
            Toast.makeText(this, getString(R.string.session_bad_minutes), Toast.LENGTH_SHORT).show()
            return
        }
        Prefs.startSession(this, picked)
        Toast.makeText(this, getString(R.string.session_started_toast, picked), Toast.LENGTH_SHORT).show()
        render()
    }

    private fun endEarly() {
        val left = Prefs.sessionLeftMs(this)
        val total = Prefs.getSessionMinutes(this)
        val spent = (total - (left / 60_000L).toInt()).coerceAtLeast(0)
        Prefs.setPendingMinutes(this, spent)
        Prefs.endSession(this)
        Prefs.settleSession(this)
        finished = true
        handler.removeCallbacks(ticker)
        Toast.makeText(this, getString(R.string.ses_end_toast, spent), Toast.LENGTH_LONG).show()
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        )
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        finish()
    }
}
