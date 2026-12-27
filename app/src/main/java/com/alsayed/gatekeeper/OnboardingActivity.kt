package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * الإعداد الأول: سؤال واحد في كل شاشة — شريط تقدم رفيع، ماركة التطبيق واسمه،
 * عنوان سيريف كبير، كنترول واحد، وزرار واحد بعرض الشاشة تحت.
 * الأذونات التلاتة ومفتاح Gemini خطوات جوه نفس التدفق، مش صفحة إعدادات.
 */
class OnboardingActivity : Activity() {

    private val totalSteps = 8

    private var step = 0
    private var nameDraft = ""
    private val goals = mutableListOf<String>()
    private var keyDraft = ""

    private lateinit var progressTrack: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var actionHolder: LinearLayout

    private val goalOptions = listOf(
        "وقت شاشة أقل",
        "نوم أحسن",
        "تركيز أعمق",
        "وقت مع الناس",
        "سكرول أقل",
        "دماغ أهدى",
        "مجرد فضول"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor(Ui.BG)
        window.navigationBarColor = Color.parseColor(Ui.BG)
        nameDraft = Prefs.getName(this)
        goals.clear()
        goals.addAll(Prefs.getGoals(this))
        keyDraft = Prefs.getApiKey(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (step in 3..5) render()
    }

    // ---------- بناء الشاشة ----------

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.parseColor(Ui.BG))
            setPadding(Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 18))
        }

        progressTrack = LinearLayout(this).apply {
            background = Ui.round(this@OnboardingActivity, Ui.LINE, 999)
        }
        root.addView(progressTrack, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)))
        Ui.setProgress(progressTrack, (step + 1).toFloat() / totalSteps)

        val mark = Ui.row(this).apply {
            setPadding(0, Ui.dp(this@OnboardingActivity, 22), 0, Ui.dp(this@OnboardingActivity, 18))
        }
        val icon = ImageView(this).apply {
            try {
                setImageDrawable(applicationInfo.loadIcon(packageManager))
            } catch (_: Exception) {
            }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 18))
        }
        mark.addView(icon)
        mark.addView(
            Ui.text(this, getString(R.string.app_name), 12f, Ui.MUTED, medium = true),
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, start = Ui.dp(this, 8))
        )
        root.addView(mark)

        val headline = when (step) {
            0 -> getString(R.string.onb_name_headline)
            1 -> getString(R.string.onb_goals_headline, nameDraft.ifBlank { "صاحبي" })
            2 -> getString(R.string.onb_cost_headline)
            3 -> getString(R.string.onb_acc_headline)
            4 -> getString(R.string.onb_overlay_headline)
            5 -> getString(R.string.onb_batt_headline)
            6 -> getString(R.string.onb_key_headline)
            else -> getString(R.string.onb_done_headline)
        }
        root.addView(Ui.text(this, headline, 30f, Ui.TEXT, serif = true))

        val question = when (step) {
            0 -> getString(R.string.onb_name_question)
            1 -> getString(R.string.onb_goals_question)
            else -> null
        }
        if (question != null) {
            root.addView(
                Ui.text(this, question, 15f, Ui.MUTED),
                Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 10))
            )
        }

        body = Ui.column(this)
        val scroller = ScrollView(this).apply {
            isFillViewport = false
            addView(body)
        }
        root.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        when (step) {
            0 -> buildNameStep()
            1 -> buildGoalsStep()
            2 -> buildCostStep()
            3 -> buildPermissionStep(
                getString(R.string.onb_acc_body),
                isAccessibilityEnabled(),
                getString(R.string.onb_acc_cta)
            )
            4 -> buildPermissionStep(
                getString(R.string.onb_overlay_body),
                hasOverlayPermission(),
                getString(R.string.onb_overlay_cta)
            )
            5 -> buildPermissionStep(
                getString(R.string.onb_batt_body),
                isBatteryUnrestricted(),
                getString(R.string.onb_batt_cta)
            )
            6 -> buildKeyStep()
            else -> buildDoneStep()
        }

        actionHolder = Ui.column(this)
        root.addView(actionHolder, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14)))
        buildAction()

        root.addView(
            Ui.text(this, getString(R.string.onb_privacy_note), 11f, Ui.DIM, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14))
        )

        setContentView(root)
    }

    private fun buildAction() {
        actionHolder.removeAllViews()
        val label: String
        val onClick: () -> Unit
        when (step) {
            0 -> {
                label = getString(R.string.onb_continue)
                onClick = { nextFromName() }
            }
            1 -> {
                label = getString(R.string.onb_continue)
                onClick = { Prefs.setGoals(this, goals); goTo(2) }
            }
            2 -> {
                label = getString(R.string.onb_cost_cta)
                onClick = { goTo(3) }
            }
            3 -> {
                val granted = isAccessibilityEnabled()
                label = if (granted) getString(R.string.onb_continue) else getString(R.string.onb_acc_cta)
                onClick = { if (granted) goTo(4) else openAccessibilitySettings() }
            }
            4 -> {
                val granted = hasOverlayPermission()
                label = if (granted) getString(R.string.onb_continue) else getString(R.string.onb_overlay_cta)
                onClick = { if (granted) goTo(5) else openOverlaySettings() }
            }
            5 -> {
                val granted = isBatteryUnrestricted()
                label = if (granted) getString(R.string.onb_continue) else getString(R.string.onb_batt_cta)
                onClick = { if (granted) goTo(6) else openBatterySettings() }
            }
            6 -> {
                label = getString(R.string.onb_key_cta)
                onClick = { saveKeyAndContinue() }
            }
            else -> {
                label = getString(R.string.onb_done_cta)
                onClick = { finishOnboarding() }
            }
        }

        actionHolder.addView(
            Ui.button(this, label, Ui.INK, Ui.CREAM, 999, 16f) { onClick() },
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56))
        )

        // الإذن ممكن يكون مقفول (Allow restricted settings على أندرويد 13+)،
        // فبنسمح إنه يكمّل ويظبطه بعدين من تاب الإعدادات.
        if (step in 3..5) {
            val later = Ui.text(this, getString(R.string.onb_later), 12.5f, Ui.MUTED, medium = true, gravity = Gravity.CENTER).apply {
                isClickable = true
                setPadding(Ui.dp(this@OnboardingActivity, 14), Ui.dp(this@OnboardingActivity, 10), Ui.dp(this@OnboardingActivity, 14), Ui.dp(this@OnboardingActivity, 10))
                setOnClickListener { goTo(step + 1) }
            }
            actionHolder.addView(later, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 4)))
        }
    }

    // ---------- الخطوات ----------

    private fun buildNameStep() {
        val field = EditText(this).apply {
            hint = getString(R.string.onb_name_hint)
            setHintTextColor(Color.parseColor(Ui.DIM))
            setTextColor(Color.parseColor(Ui.TEXT))
            textSize = 17f
            typeface = Ui.sans()
            isSingleLine = true
            setText(nameDraft)
            background = Ui.round(this@OnboardingActivity, Ui.SURFACE, 999, Ui.LINE)
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 16))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            imeOptions = EditorInfo.IME_ACTION_DONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    nameDraft = s?.toString() ?: ""
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        body.addView(field, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 26)))
    }

    private fun buildGoalsStep() {
        val hint = Ui.row(this).apply { setPadding(0, Ui.dp(this@OnboardingActivity, 18), 0, Ui.dp(this@OnboardingActivity, 14)) }
        hint.addView(View(this).apply { setBackgroundColor(Color.parseColor(Ui.LINE)) }, LinearLayout.LayoutParams(0, Ui.dp(this, 1), 1f))
        hint.addView(Ui.text(this, getString(R.string.onb_goals_hint), 11.5f, Ui.DIM, medium = true).apply {
            letterSpacing = 0.1f
            setPadding(Ui.dp(this@OnboardingActivity, 12), 0, Ui.dp(this@OnboardingActivity, 12), 0)
        })
        hint.addView(View(this).apply { setBackgroundColor(Color.parseColor(Ui.LINE)) }, LinearLayout.LayoutParams(0, Ui.dp(this, 1), 1f))
        body.addView(hint, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        var row: LinearLayout? = null
        var inRow = 0
        for (option in goalOptions) {
            if (row == null || inRow == 2) {
                row = Ui.row(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
                body.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 10)))
                inRow = 0
            }
            val selected = goals.contains(option)
            val chip = Ui.chip(
                this,
                option,
                if (selected) Ui.INK else Ui.TEXT,
                if (selected) Ui.SAGE else Ui.SURFACE,
                if (selected) null else Ui.LINE
            ) {
                if (goals.contains(option)) {
                    goals.remove(option)
                } else if (goals.size < 3) {
                    goals.add(option)
                } else {
                    Toast.makeText(this, "3 اختيارات بالكتير", Toast.LENGTH_SHORT).show()
                }
                Prefs.setGoals(this, goals)
                render()
            }
            row?.addView(chip, Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, start = Ui.dp(this, 6), end = Ui.dp(this, 6)))
            inRow++
        }
    }

    private fun buildCostStep() {
        val card = Ui.card(this, Ui.SURFACE, 24, Ui.LINE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 26), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 26))
        }
        card.addView(
            Ui.text(this, getString(R.string.onb_cost_body), 14f, Ui.MUTED, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        card.addView(
            Ui.text(this, getString(R.string.onb_cost_number), 72f, Ui.CREAM, serif = true, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8))
        )
        card.addView(
            Ui.text(this, getString(R.string.onb_cost_unit), 15f, Ui.TEXT, medium = true, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        card.addView(
            Ui.text(this, getString(R.string.onb_cost_hours), 13f, Ui.DIM, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )

        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@OnboardingActivity, 20), 0, 0)
        }
        for (i in 0 until 20) {
            val tile = View(this).apply {
                background = Ui.round(this@OnboardingActivity, if (i < 4) Ui.SAGE else Ui.LINE, 3)
            }
            tiles.addView(tile, LinearLayout.LayoutParams(0, Ui.dp(this, 22), 1f).apply {
                marginStart = Ui.dp(this@OnboardingActivity, 2)
                marginEnd = Ui.dp(this@OnboardingActivity, 2)
            })
        }
        card.addView(tiles, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        body.addView(card, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 18)))
    }

    private fun buildPermissionStep(description: String, granted: Boolean, actionLabel: String) {
        val card = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
        card.addView(
            Ui.text(this, description, 14f, Ui.MUTED),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        val status = Ui.row(this).apply { setPadding(0, Ui.dp(this@OnboardingActivity, 16), 0, 0) }
        val dot = View(this).apply {
            background = Ui.round(this@OnboardingActivity, if (granted) Ui.GREEN else Ui.AMBER, 999)
        }
        status.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9)))
        status.addView(
            Ui.text(
                this,
                if (granted) getString(R.string.onb_granted) else actionLabel,
                13f,
                if (granted) Ui.GREEN else Ui.AMBER,
                medium = true
            ),
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, start = Ui.dp(this, 8))
        )
        card.addView(status, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        body.addView(card, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 18)))
    }

    private fun buildKeyStep() {
        body.addView(
            Ui.text(this, getString(R.string.onb_key_body), 14f, Ui.MUTED),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14))
        )
        val field = EditText(this).apply {
            hint = getString(R.string.onb_key_hint)
            setHintTextColor(Color.parseColor(Ui.DIM))
            setTextColor(Color.parseColor(Ui.TEXT))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setText(keyDraft)
            background = Ui.round(this@OnboardingActivity, Ui.SURFACE, 16, Ui.LINE)
            setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 15), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 15))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    keyDraft = s?.toString() ?: ""
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        body.addView(field, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 16)))
    }

    private fun buildDoneStep() {
        body.addView(
            Ui.text(this, getString(R.string.onb_done_body), 14f, Ui.MUTED),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 16))
        )
        val chips = Ui.row(this).apply { setPadding(0, Ui.dp(this@OnboardingActivity, 20), 0, 0) }
        for (goal in goals.take(3)) {
            chips.addView(
                Ui.text(this, goal, 12f, Ui.SAGE, medium = true).apply {
                    background = Ui.round(this@OnboardingActivity, Ui.SURFACE, 999, Ui.LINE)
                    setPadding(Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 7), Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 7))
                },
                Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, end = Ui.dp(this, 8))
            )
        }
        if (goals.isNotEmpty()) body.addView(chips, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    // ---------- الحركة بين الخطوات ----------

    private fun nextFromName() {
        val typed = nameDraft.trim()
        if (typed.isEmpty()) {
            Toast.makeText(this, getString(R.string.onb_name_hint), Toast.LENGTH_SHORT).show()
            return
        }
        Prefs.setName(this, typed)
        goTo(1)
    }

    private fun saveKeyAndContinue() {
        val typed = keyDraft.trim()
        if (typed.length < 10) {
            Toast.makeText(this, getString(R.string.onb_key_missing), Toast.LENGTH_SHORT).show()
            return
        }
        Prefs.setApiKey(this, typed)
        goTo(7)
    }

    private fun finishOnboarding() {
        Prefs.setOnboarded(this, true)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        )
        finish()
    }

    private fun goTo(next: Int) {
        step = next.coerceIn(0, totalSteps - 1)
        render()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step > 0) {
            goTo(step - 1)
        } else {
            super.onBackPressed()
        }
    }

    // ---------- حالة الأذونات ----------

    private fun isAccessibilityEnabled(): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(packageName)
    }

    private fun hasOverlayPermission(): Boolean = try {
        Settings.canDrawOverlays(this)
    } catch (_: Exception) {
        false
    }

    private fun isBatteryUnrestricted(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "مش قادر أفتح إعدادات إمكانية الوصول", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOverlaySettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: Exception) {
                Toast.makeText(this, "مش قادر أفتح إعدادات العرض فوق التطبيقات", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "مش قادر أفتح إعدادات البطارية", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
