package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class OnboardingActivity : Activity() {

    private var step = 0
    private var lastRenderedStep = 0
    private var hasRenderedOnce = false
    private val totalSteps = 8
    private var selectedGoals = mutableListOf<String>()
    private var goalMinutes = 120
    private var userName = ""
    private var apiKeyDraft = ""
    private var nameInputView: EditText? = null
    private var apiKeyInputView: EditText? = null

    private val goalOptions = listOf(
        "Reduce screen time",
        "Better sleep",
        "Deeper focus",
        "Time with people",
        "Less doomscrolling",
        "A calmer head",
        "Just curious"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        userName = Prefs.getName(this)
        selectedGoals = Prefs.getGoals(this).toMutableList()
        goalMinutes = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        apiKeyDraft = Prefs.getApiKey(this)
        if (savedInstanceState != null) {
            step = savedInstanceState.getInt(STATE_STEP, 0).coerceIn(0, totalSteps - 1)
            userName = savedInstanceState.getString(STATE_NAME, userName) ?: userName
            savedInstanceState.getStringArrayList(STATE_GOALS)?.let { saved ->
                selectedGoals = saved.toMutableList()
            }
            goalMinutes = savedInstanceState.getInt(STATE_GOAL_MINUTES, goalMinutes).coerceIn(5, 960)
            apiKeyDraft = savedInstanceState.getString(STATE_API_KEY, apiKeyDraft) ?: apiKeyDraft
        }
        renderStep()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        nameInputView?.let { userName = it.text.toString() }
        apiKeyInputView?.let { apiKeyDraft = it.text.toString() }
        outState.putInt(STATE_STEP, step)
        outState.putString(STATE_NAME, userName)
        outState.putStringArrayList(STATE_GOALS, ArrayList(selectedGoals))
        outState.putInt(STATE_GOAL_MINUTES, goalMinutes)
        outState.putString(STATE_API_KEY, apiKeyDraft)
    }

    override fun onResume() {
        super.onResume()
        if (step in 3..5) {
            renderStep()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step > 0) {
            step--
            renderStep()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun renderStep() {
        nameInputView = null
        apiKeyInputView = null

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable()
            setPadding(
                Ui.dp(this@OnboardingActivity, 22),
                Ui.dp(this@OnboardingActivity, 14),
                Ui.dp(this@OnboardingActivity, 22),
                Ui.dp(this@OnboardingActivity, 22)
            )
        }

        val progress = (step + 1).toFloat() / totalSteps.toFloat()
        outer.addView(
            Ui.stepProgressBar(this, progress, 3),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3))
        )

        outer.addView(
            Ui.brandRow(this, "Awareness", 18).apply {
                setPadding(0, Ui.dp(this@OnboardingActivity, 18), 0, Ui.dp(this@OnboardingActivity, 14))
            }
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(0, Ui.dp(this@OnboardingActivity, 12), 0, 0)
        }

        when (step) {
            0 -> buildNameStep(body, bottomBar)
            1 -> buildGoalsStep(body, bottomBar)
            2 -> buildDailyGoalStep(body, bottomBar)
            3 -> buildAccessibilityStep(body, bottomBar)
            4 -> buildOverlayStep(body, bottomBar)
            5 -> buildBatteryStep(body, bottomBar)
            6 -> buildApiKeyStep(body, bottomBar)
            7 -> buildReadyStep(body, bottomBar)
        }

        scroll.addView(body)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.addView(bottomBar)
        setContentView(outer)
        Ui.applyStatusBarInset(outer)
        Ui.applyImeBottomPadding(outer)
        val dir = if (step >= lastRenderedStep) 1 else -1
        lastRenderedStep = step
        if (hasRenderedOnce) {
            scroll.alpha = 0f
            scroll.translationX = dir * Ui.dpf(this, 26f)
            scroll.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(260L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
        } else {
            hasRenderedOnce = true
        }
    }

    private fun headline(text: String, sizeSp: Float = 29f): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SERIF
            textSize = sizeSp
            setTextColor(Ui.TEXT)
            setLineSpacing(Ui.dpf(this@OnboardingActivity, 3f), 1.06f)
            setPadding(0, Ui.dp(this@OnboardingActivity, 4), 0, Ui.dp(this@OnboardingActivity, 10))
        }
    }

    private fun subText(text: String, color: Int = Ui.MUTED): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 14.5f
            setTextColor(color)
            setLineSpacing(Ui.dpf(this@OnboardingActivity, 3f), 1.15f)
        }
    }

    private fun privacyNote(text: String = "Your key and data stay on your device. No servers."): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 12), 0, 0)
        }
    }

    private fun buildNameStep(body: LinearLayout, bottom: LinearLayout) {
        body.addView(headline("Welcome to\nAwareness."))
        body.addView(subText("Let\u2019s make more room for the things you love.\nWhat should we call you?"))
        body.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val errorTv = TextView(this).apply {
            text = "Please enter your name to continue."
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.RED)
            visibility = View.GONE
            setPadding(Ui.dp(this@OnboardingActivity, 8), 0, Ui.dp(this@OnboardingActivity, 8), Ui.dp(this@OnboardingActivity, 8))
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val nameInput = EditText(this).apply {
            hint = "Your name"
            setText(userName)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 15f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 28f), Ui.LINE_STRONG, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 20), 0, Ui.dp(this@OnboardingActivity, 20), 0)
        }
        nameInputView = nameInput

        val disabledBtnBg = if (Ui.isLight) Color.parseColor("#C9C4B4") else Color.parseColor("#474E41")
        val sendBtn = Ui.circleIconButton(
            this,
            IconKind.ARROW_RIGHT,
            sizeDp = 54,
            iconDp = 20,
            bgColor = if (userName.isNotBlank()) Ui.CTA_BG else disabledBtnBg,
            borderColor = null,
            tintColor = Ui.CTA_FG
        ) {
            val clean = nameInput.text.toString().trim()
            if (clean.isEmpty()) {
                errorTv.visibility = View.VISIBLE
                return@circleIconButton
            }
            userName = clean
            Prefs.setName(this, clean)
            step = 1
            renderStep()
        }

        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val ok = !s.isNullOrBlank()
                sendBtn.background = Ui.roundRect(if (ok) Ui.CTA_BG else disabledBtnBg, Ui.dpf(this@OnboardingActivity, 27f))
                errorTv.visibility = View.GONE
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        inputRow.addView(
            nameInput,
            LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f).apply { marginEnd = Ui.dp(this@OnboardingActivity, 10) }
        )
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54)))

        bottom.addView(errorTv)
        bottom.addView(inputRow)
        bottom.addView(privacyNote())
    }

    private fun buildGoalsStep(body: LinearLayout, bottom: LinearLayout) {
        val display = userName.ifBlank { "friend" }
        body.addView(headline("Great to meet you,\n$display!"))
        body.addView(subText("What brings you here?"))

        val dividerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@OnboardingActivity, 28), 0, Ui.dp(this@OnboardingActivity, 18))
            addView(View(this@OnboardingActivity).apply {
                setBackgroundColor(Ui.LINE_STRONG)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
            addView(Ui.noBreak(TextView(this@OnboardingActivity).apply {
                text = "Choose up to 3"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.DIM)
                setPadding(Ui.dp(this@OnboardingActivity, 12), 0, Ui.dp(this@OnboardingActivity, 12), 0)
            }))
            addView(View(this@OnboardingActivity).apply {
                setBackgroundColor(Ui.LINE_STRONG)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
        }
        body.addView(dividerRow)

        val wrap = WrapLayout(this, Ui.dp(this, 9), Ui.dp(this, 9))
        val chipViews = mutableListOf<Pair<String, TextView>>()

        fun styleChip(tv: TextView, selected: Boolean) {
            tv.background = Ui.roundRect(
                if (selected) (if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#232C20")) else Ui.SURFACE,
                Ui.dpf(this, 24f),
                if (selected) Ui.SAGE else Ui.LINE_STRONG,
                Ui.dp(this, 1).coerceAtLeast(1)
            )
            tv.setTextColor(if (selected) Ui.SAGE else Ui.TEXT)
        }

        for (label in goalOptions) {
            val tv = Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                setPadding(Ui.dp(this@OnboardingActivity, 17), Ui.dp(this@OnboardingActivity, 10), Ui.dp(this@OnboardingActivity, 17), Ui.dp(this@OnboardingActivity, 10))
                isClickable = true
                isFocusable = true
            })
            styleChip(tv, selectedGoals.contains(label))
            tv.setOnClickListener {
                IconAnim.tapBounce(tv)
                if (selectedGoals.contains(label)) {
                    selectedGoals.remove(label)
                } else if (selectedGoals.size < 3) {
                    selectedGoals.add(label)
                }
                chipViews.forEach { (g, v) -> styleChip(v, selectedGoals.contains(g)) }
            }
            chipViews.add(label to tv)
            wrap.addView(tv)
        }
        body.addView(wrap)

        bottom.addView(Ui.creamButton(this, "Continue") {
            Prefs.setGoals(this, selectedGoals)
            step = 2
            renderStep()
        })
    }

    private fun buildDailyGoalStep(body: LinearLayout, bottom: LinearLayout) {
        body.addView(headline("Set your daily\nfocus goal."))
        body.addView(subText("Pick any target that fits your day \u2014 slide, tap \u00B115m, or enter a custom time."))

        val impactLine = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(Ui.AMBER)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 16), 0, Ui.dp(this@OnboardingActivity, 8))
        }

        val grid = DayGridView(this)

        fun updateImpact(mins: Int) {
            val fullDays = ((mins * 365f) / 1440f).roundToInt()
            impactLine.text = "${Ui.formatDuration(mins)}/day adds up to $fullDays full days every year."
            grid.setLitDays(fullDays)
        }

        body.addView(
            Ui.makeCustomGoalEditor(this, goalMinutes, todayFocusMinutes = null) { updated ->
                goalMinutes = updated
                updateImpact(updated)
            }
        )

        val impactCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 4), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 16))
            addView(impactLine)
            addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        body.addView(
            impactCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 16)
            }
        )

        updateImpact(goalMinutes)

        bottom.addView(Ui.creamButton(this, "Save goal & continue") {
            Prefs.setDailyGoalMinutes(this, goalMinutes)
            step = 3
            renderStep()
        })
    }

    private fun buildPermissionStep(
        body: LinearLayout,
        bottom: LinearLayout,
        iconKind: IconKind,
        granted: Boolean,
        title: String,
        description: String,
        extraHint: String? = null,
        actionLabel: String,
        onOpenSetting: () -> Unit
    ) {
        body.addView(headline(title))
        body.addView(subText(description))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 22, if (granted) Ui.GREEN else Ui.LINE_STRONG)
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.iconChip(
                    this@OnboardingActivity,
                    iconKind,
                    tint = if (granted) Ui.GREEN else Ui.AMBER,
                    bg = if (granted) (if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182317")) else (if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#231E14")),
                    border = if (granted) (if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2B3E28")) else (if (Ui.isLight) Ui.WARN_BORDER else Color.parseColor("#3E331F"))
                )
            )
            addView(View(this@OnboardingActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(Ui.statusBadge(this@OnboardingActivity, if (granted) "Granted" else "Action needed", granted))
        }
        card.addView(topRow)

        if (extraHint != null) {
            card.addView(TextView(this).apply {
                text = extraHint
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.AMBER)
                setLineSpacing(Ui.dpf(this@OnboardingActivity, 3f), 1.15f)
                setPadding(0, Ui.dp(this@OnboardingActivity, 16), 0, 0)
            })
        }

        body.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 24)
            }
        )

        if (granted) {
            bottom.addView(Ui.creamButton(this, "Continue") {
                step++
                renderStep()
            })
        } else {
            bottom.addView(Ui.creamButton(this, actionLabel) {
                try {
                    onOpenSetting()
                } catch (_: Exception) {
                }
            })
        }

        bottom.addView(Ui.ghostButton(this, "Later") {
            step++
            renderStep()
        })
    }

    private fun buildAccessibilityStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            iconKind = IconKind.SHIELD,
            granted = Ui.isAccessibilityEnabled(this),
            title = "Accessibility Service",
            description = "Lets Awareness detect blocked apps the instant they open and lock them when your pass timer ends. Reads app names only \u2014 never your messages or screen text.",
            extraHint = "Without this, blocked apps will open freely. Installed outside Play Store? App Info \u2192 More \u2192 Allow restricted settings.",
            actionLabel = "Open Accessibility Settings",
            onOpenSetting = {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )
    }

    private fun buildOverlayStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            iconKind = IconKind.LAYERS,
            granted = Ui.canDrawOverlays(this),
            title = "Display over other apps",
            description = "Required so the Check In opens immediately above a blocked app instead of getting delayed. Without it, blocks may miss the launch.",
            actionLabel = "Allow Display Over Apps",
            onOpenSetting = {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )
    }

    private fun buildBatteryStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            iconKind = IconKind.BATTERY,
            granted = Ui.isBatteryUnrestricted(this),
            title = "Unrestricted Battery",
            description = "Stops Android from freezing your pass or focus timers while the screen is off. Without it, locks can fire late. Daily use stays under 1%.",
            actionLabel = "Set Battery Unrestricted",
            onOpenSetting = {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )
    }

    private fun buildApiKeyStep(body: LinearLayout, bottom: LinearLayout) {
        val markWrap = FrameLayout(this).apply {
            setPadding(0, Ui.dp(this@OnboardingActivity, 10), 0, Ui.dp(this@OnboardingActivity, 14))
            addView(
                MeridianMarkView(this@OnboardingActivity),
                FrameLayout.LayoutParams(Ui.dp(this@OnboardingActivity, 70), Ui.dp(this@OnboardingActivity, 70), Gravity.CENTER)
            )
        }
        body.addView(markWrap)
        body.addView(Ui.capsLabel(this, "Meet Your Gatekeeper", Ui.MUTED).apply { gravity = Gravity.CENTER })
        body.addView(headline("Activate Gemini", 32f).apply { gravity = Gravity.CENTER })
        body.addView(subText("Paste your Gemini API key. Your Gatekeeper listens and replies in strict Egyptian Arabic.").apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 20))
        })

        val input = EditText(this).apply {
            hint = "Paste Gemini API key..."
            setText(apiKeyDraft)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 13.5f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 16f), Ui.LINE_STRONG, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14))
        }
        apiKeyInputView = input
        body.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)))

        val errTv = TextView(this).apply {
            text = "Key must be at least 10 characters."
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.RED)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, Ui.dp(this@OnboardingActivity, 10), 0, 0)
        }
        body.addView(errTv)

        bottom.addView(Ui.creamButton(this, "Save & Continue") {
            val k = input.text.toString().trim()
            if (k.length < 10) {
                errTv.visibility = View.VISIBLE
                return@creamButton
            }
            apiKeyDraft = k
            Prefs.setApiKey(this, k)
            step = 7
            renderStep()
        })
        bottom.addView(privacyNote("Stored locally only. Never sent anywhere except Gemini."))
    }

    private fun buildReadyStep(body: LinearLayout, bottom: LinearLayout) {
        val display = userName.ifBlank { "friend" }
        body.addView(headline("You\u2019ve made a great start!\nHere\u2019s your setup."))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20))
        }

        card.addView(Ui.noBreak(TextView(this).apply {
            text = "Your setup"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 12))
        }))

        fun summaryRow(icon: IconKind, tint: Int, bg: Int, border: Int, title: String, desc: String) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@OnboardingActivity, 6), 0, Ui.dp(this@OnboardingActivity, 6))
            }
            row.addView(Ui.iconChip(this, icon, sizeDp = 34, iconDp = 15, tint = tint, bg = bg, border = border, radiusDp = 10))
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@OnboardingActivity, 12), 0, 0, 0)
                addView(TextView(this@OnboardingActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@OnboardingActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)
        }

        val goalsSummary = if (selectedGoals.isEmpty()) "Deeper focus" else selectedGoals.joinToString(" \u00B7 ")
        val permsCount = Ui.countPermissionsGranted(this)
        val hasKey = Prefs.getApiKey(this).length >= 10
        val savedGoal = Prefs.dailyGoalMinutes(this).let { if (it <= 0) goalMinutes else it }

        summaryRow(IconKind.SPARK, Ui.SAGE, Ui.SURFACE_2, Ui.LINE, display, "$goalsSummary \u00B7 Goal ${Ui.formatDuration(savedGoal)}/day")
        card.addView(Ui.divider(this, 8))
        val okChipBg = if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182317")
        val okChipBorder = if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2B3E28")
        val warnChipBg = if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#231E14")
        val warnChipBorder = if (Ui.isLight) Ui.WARN_BORDER else Color.parseColor("#3E331F")
        summaryRow(
            IconKind.CHECK,
            if (permsCount == 3) Ui.GREEN else Ui.AMBER,
            if (permsCount == 3) okChipBg else warnChipBg,
            if (permsCount == 3) okChipBorder else warnChipBorder,
            // التلاتة دول الأساسية بس؛ الإشعارات والمنبّهات الدقيقة بيطلبهم الشاشة الرئيسية بعد كده.
            "Core permissions",
            if (permsCount == 3) "3 of 3 core active \u00B7 2 alert permissions requested on first session" else "$permsCount of 3 core active"
        )
        card.addView(Ui.divider(this, 8))
        summaryRow(
            IconKind.CHAT,
            if (hasKey) Ui.GREEN else Ui.RED,
            if (hasKey) okChipBg else Ui.ERROR_BG,
            if (hasKey) okChipBorder else Ui.ERROR_LINE,
            "Gatekeeper",
            if (hasKey) "Ready \u00B7 Egyptian Arabic replies" else "API key not set"
        )

        body.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 14)
            }
        )

        var chosenPack = if (Prefs.getTemplates(this).isEmpty()) "study" else "none"
        if (Prefs.getTemplates(this).isEmpty()) {
            val packCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 16)
                setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 13), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 13))
                addView(Ui.capsLabel(this@OnboardingActivity, "Starter Presets (Optional)", Ui.SAGE, 9.5f))
                addView(TextView(this@OnboardingActivity).apply {
                    text = "Load a ready set so Focus isn\u2019t blank on day one. Edit or delete anytime."
                    typeface = Ui.SANS; textSize = 11.5f; setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@OnboardingActivity, 3), 0, Ui.dp(this@OnboardingActivity, 9))
                })
                val chipRow = LinearLayout(this@OnboardingActivity).apply { orientation = LinearLayout.HORIZONTAL }
                val chips = ArrayList<Pair<String, TextView>>()
                fun stylePack() {
                    chips.forEach { (k, tv) ->
                        val on = chosenPack == k
                        tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(this@OnboardingActivity, 99f), if (on) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
                        tv.setTextColor(if (on) Ui.CTA_FG else Ui.MUTED)
                    }
                }
                listOf("study" to "Study (25/45/90m)", "calm" to "Calm (20/40m/\u221E)", "none" to "Start blank").forEachIndexed { idx, (k, lbl) ->
                    val tv = Ui.noBreak(TextView(this@OnboardingActivity).apply {
                        text = lbl; typeface = Ui.SANS_MEDIUM; textSize = 11f; gravity = Gravity.CENTER
                        setPadding(Ui.dp(this@OnboardingActivity, 8), Ui.dp(this@OnboardingActivity, 7), Ui.dp(this@OnboardingActivity, 8), Ui.dp(this@OnboardingActivity, 7))
                        isClickable = true
                        setOnClickListener { chosenPack = k; stylePack() }
                    })
                    chips.add(k to tv)
                    chipRow.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) marginEnd = Ui.dp(this@OnboardingActivity, 6) })
                }
                stylePack()
                addView(chipRow)
            }
            body.addView(packCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 12)
            })
        }

        bottom.addView(Ui.creamButton(this, "Looks good") {
            if (Prefs.getTemplates(this).isEmpty()) {
                val now = System.currentTimeMillis()
                val seeded = when (chosenPack) {
                    "study" -> listOf(
                        SessionTemplate("tpl_s1_$now", "Quick Review", 25, SessionSceneStyle.MIST.key, SessionSound.OFF, "", false),
                        SessionTemplate("tpl_s2_$now", "Deep Study", 45, SessionSceneStyle.ORBITS.key, SessionSound.OFF, "", false),
                        SessionTemplate("tpl_s3_$now", "Long Block", 90, SessionSceneStyle.CONTOUR.key, SessionSound.OFF, "", false)
                    )
                    "calm" -> listOf(
                        SessionTemplate("tpl_c1_$now", "Reading", 20, SessionSceneStyle.MIST.key, SessionSound.OFF, "", false),
                        SessionTemplate("tpl_c2_$now", "Quiet Work", 40, SessionSceneStyle.ORBITS.key, SessionSound.OFF, "", false),
                        SessionTemplate("tpl_c3_$now", "Open Flow", 25, FlowSceneStyle.RESONANCE.key, SessionSound.OFF, "", true)
                    )
                    else -> emptyList()
                }
                if (seeded.isNotEmpty()) {
                    Prefs.saveTemplates(this, seeded)
                    Prefs.setLastPresetId(this, isFlow = false, seeded.firstOrNull { !it.isFlow }?.id)
                    seeded.firstOrNull { it.isFlow }?.let { Prefs.setLastPresetId(this, isFlow = true, it.id) }
                }
            }
            Prefs.setDailyGoalMinutes(this, savedGoal)
            Prefs.setOnboarded(this, true)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            finish()
        })
    }

    companion object {
        private const val STATE_STEP = "onb_step"
        private const val STATE_NAME = "onb_name"
        private const val STATE_GOALS = "onb_goals"
        private const val STATE_GOAL_MINUTES = "onb_goal_minutes"
        private const val STATE_API_KEY = "onb_api_key"
    }
}
