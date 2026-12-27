package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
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
 * شاشة القفل: نفس منطق 1.5 بالظبط (Gemini + Prefs + GatekeeperService)،
 * بس بتصميم جديد — أيقونة التطبيق في دايرة، شارة صغيرة، سبينر أثناء الانتظار،
 * وكروت موافقة/رفض بتنسيق حديث.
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
    private lateinit var reasonInput: EditText
    private lateinit var statusText: TextView
    private lateinit var submitBtn: TextView
    private lateinit var closeBtn: TextView
    private lateinit var openAppBtn: TextView
    private lateinit var spinner: ProgressBar
    private lateinit var loadingRow: LinearLayout
    private lateinit var verdictHolder: LinearLayout
    private var isLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readTarget(intent)
        buildUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTarget(intent)
        buildUi()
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
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(color(cBg))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(22), dp(30), dp(22), dp(30))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_HORIZONTAL
            background = box(cCard, 24, cBorder)
            setPadding(dp(20), dp(22), dp(20), dp(22))
        }

        // شارة صغيرة فوق الأيقونة
        val badge = TextView(this).apply {
            text = getString(R.string.block_badge)
            setTextColor(color(cSky))
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = box("#0E2233", 999, "#1B4A63")
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }

        val badgeWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, 0, dp(14))
        }
        badgeWrap.addView(badge)

        // أيقونة التطبيق المقيد جوه دايرة
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color("#16203A"))
                setStroke(dp(1), color("#24405F"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
        }

        val iconView = ImageView(this).apply {
            try {
                setImageDrawable(packageManager.getApplicationIcon(targetPkg))
            } catch (_: Exception) {
            }
            setPadding(dp(21), dp(21), dp(21), dp(21))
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
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        }

        val subtitle = TextView(this).apply {
            text = getString(R.string.block_subtitle)
            setTextColor(color(cMuted))
            textSize = 13.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(16))
        }

        reasonInput = EditText(this).apply {
            hint = getString(R.string.block_hint)
            setHintTextColor(color(cDim))
            setTextColor(color(cText))
            textSize = 14.5f
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = box(cField, 14, cBorder)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }

        statusText = TextView(this).apply {
            textSize = 13.5f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(12), dp(6), 0)
            visibility = View.GONE
        }

        spinner = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(color(cSky))
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            visibility = View.GONE
        }

        loadingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(14), 0, 0)
            visibility = View.GONE
        }

        val waitingText = TextView(this).apply {
            text = getString(R.string.block_waiting)
            setTextColor(color(cSky))
            textSize = 13f
            setPadding(dp(8), 0, 0, 0)
        }
        loadingRow.addView(spinner)
        loadingRow.addView(waitingText)

        verdictHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            visibility = View.GONE
        }

        submitBtn = actionButton(getString(R.string.block_send), "#04121F", cSky, null) {
            submitReason()
        }

        openAppBtn = actionButton(getString(R.string.block_open_app, appLabel), "#04170F", cGreen, "#1E5C46") {
            openTargetApp()
        }
        openAppBtn.visibility = View.GONE

        closeBtn = actionButton(getString(R.string.block_close), cMuted, "#161C2A", cBorder, 13.5f) {
            goHomeAndFinish()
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
        card.addView(reasonInput, fullParams)
        card.addView(loadingRow, fullParams)
        card.addView(statusText, fullParams)
        card.addView(verdictHolder, fullParams)
        card.addView(submitBtn, gap)
        card.addView(openAppBtn, gap)
        card.addView(closeBtn, gap)

        root.addView(card, fullParams)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun showVerdictCard(titleText: String, bodyText: String, accent: String, fill: String) {
        verdictHolder.removeAllViews()
        verdictHolder.visibility = View.VISIBLE

        val boxView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box(fill, 16, accent)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val head = TextView(this).apply {
            text = titleText
            setTextColor(color(accent))
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
        }

        val body = TextView(this).apply {
            text = bodyText
            setTextColor(color(cText))
            textSize = 13.5f
            setPadding(0, dp(8), 0, 0)
        }

        boxView.addView(head)
        boxView.addView(body)

        verdictHolder.addView(
            boxView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        )
    }

    private fun setLoading(loading: Boolean) {
        isLoading = loading
        spinner.visibility = if (loading) View.VISIBLE else View.GONE
        loadingRow.visibility = if (loading) View.VISIBLE else View.GONE
        submitBtn.isEnabled = !loading
        submitBtn.isClickable = !loading
        submitBtn.alpha = if (loading) 0.45f else 1f
        submitBtn.text = getString(if (loading) R.string.block_sending else R.string.block_send)
    }

    private fun submitReason() {
        if (isLoading) return
        val reason = reasonInput.text.toString().trim()
        if (reason.isEmpty()) {
            statusText.visibility = View.VISIBLE
            statusText.setTextColor(color(cAmber))
            statusText.text = getString(R.string.block_need_reason)
            return
        }

        val apiKey = Prefs.getApiKey(this)
        setLoading(true)
        statusText.visibility = View.GONE
        verdictHolder.visibility = View.GONE

        Thread {
            val result = GeminiClient.ask(apiKey, appLabel, reason)
            runOnUiThread {
                setLoading(false)

                result.onSuccess { verdict ->
                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()

                        showVerdictCard(
                            getString(R.string.block_approved, verdict.minutes),
                            verdict.reply,
                            cGreen,
                            "#0E2A22"
                        )
                        reasonInput.visibility = View.GONE
                        submitBtn.visibility = View.GONE
                        openAppBtn.visibility = View.VISIBLE
                    } else {
                        showVerdictCard(
                            getString(R.string.block_refused),
                            verdict.reply,
                            cRed,
                            "#2A1416"
                        )
                    }
                }.onFailure { err ->
                    showVerdictCard(
                        getString(R.string.block_error),
                        err.message ?: getString(R.string.block_error),
                        cRed,
                        "#2A1416"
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
