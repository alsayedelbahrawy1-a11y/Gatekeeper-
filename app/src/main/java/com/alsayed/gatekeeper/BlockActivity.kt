package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class BlockActivity : Activity() {

    private var targetPkg: String = ""
    private var appLabel: String = "التطبيق"
    private lateinit var reasonInput: EditText
    private lateinit var statusText: TextView
    private lateinit var submitBtn: Button
    private lateinit var closeBtn: Button
    private lateinit var openAppBtn: Button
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

    private fun roundedBg(colorHex: String, radiusDp: Int = 14): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor("#0F1117"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(24), dp(32), dp(24), dp(32))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = roundedBg("#1A1D27", 20)
            setPadding(dp(22), dp(24), dp(22), dp(24))
        }

        val title = TextView(this).apply {
            text = "🛡️ حارس التطبيقات"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "وقتك خلص في $appLabel!\nعايز تفتحه ليه بالظبط؟"
            setTextColor(Color.parseColor("#B0B7C3"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(18))
        }

        reasonInput = EditText(this).apply {
            hint = "اكتب السبب بوضوح..."
            setHintTextColor(Color.parseColor("#6E7686"))
            setTextColor(Color.WHITE)
            textSize = 15f
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = roundedBg("#252936", 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        statusText = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), dp(6))
            visibility = View.GONE
        }

        submitBtn = Button(this).apply {
            text = "إرسال للمراجعة"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 15f
            background = roundedBg("#2563EB", 12)
            setPadding(0, dp(12), 0, dp(12))
            setOnClickListener { submitReason() }
        }

        openAppBtn = Button(this).apply {
            text = "فتح $appLabel"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 15f
            background = roundedBg("#16A34A", 12)
            setPadding(0, dp(12), 0, dp(12))
            visibility = View.GONE
            setOnClickListener { openTargetApp() }
        }

        closeBtn = Button(this).apply {
            text = "خلاص هقفل"
            isAllCaps = false
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            background = roundedBg("#2A2F3D", 12)
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { goHomeAndFinish() }
        }

        val btnParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }

        val inputParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        card.addView(title)
        card.addView(subtitle)
        card.addView(reasonInput, inputParams)
        card.addView(statusText)
        card.addView(submitBtn, btnParams)
        card.addView(openAppBtn, btnParams)
        card.addView(closeBtn, btnParams)

        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun submitReason() {
        if (isLoading) return
        val reason = reasonInput.text.toString().trim()
        if (reason.isEmpty()) {
            statusText.visibility = View.VISIBLE
            statusText.setTextColor(Color.parseColor("#F59E0B"))
            statusText.text = "اكتب السبب الأول عشان أراجعه."
            return
        }

        val apiKey = Prefs.getApiKey(this)
        isLoading = true
        submitBtn.isEnabled = false
        submitBtn.text = "جاري المراجعة..."
        statusText.visibility = View.VISIBLE
        statusText.setTextColor(Color.parseColor("#93C5FD"))
        statusText.text = "براجع السبب مع الحارس..."

        Thread {
            val result = GeminiClient.ask(apiKey, appLabel, reason)
            runOnUiThread {
                isLoading = false
                submitBtn.isEnabled = true
                submitBtn.text = "إرسال للمراجعة"

                result.onSuccess { verdict ->
                    if (verdict.decision == "YES" && verdict.minutes > 0) {
                        Prefs.setExpiry(this, targetPkg, verdict.minutes)
                        GatekeeperService.instance?.ensureTickerRunning()

                        statusText.setTextColor(Color.parseColor("#4ADE80"))
                        statusText.text = "✅ مسموح (${verdict.minutes} دقيقة)\n\n${verdict.reply}"
                        reasonInput.visibility = View.GONE
                        submitBtn.visibility = View.GONE
                        openAppBtn.visibility = View.VISIBLE
                    } else {
                        statusText.setTextColor(Color.parseColor("#F87171"))
                        statusText.text = "⛔ مرفوض\n\n${verdict.reply}"
                    }
                }.onFailure { err ->
                    statusText.setTextColor(Color.parseColor("#F87171"))
                    statusText.text = err.message ?: "حصل خطأ في الاتصال."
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
