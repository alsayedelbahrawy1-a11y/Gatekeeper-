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
import java.util.Locale
import kotlin.math.roundToInt

class OnboardingActivity : Activity() {

    private var step = 0
    private val totalSteps = 8
    private var selectedGoals = mutableListOf<String>()
    private var dailyHours = 5f
    private var userName = ""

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
        renderStep()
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
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable()
            setPadding(
                Ui.dp(this@OnboardingActivity, 22),
                Ui.dp(this@OnboardingActivity, 20),
                Ui.dp(this@OnboardingActivity, 22),
                Ui.dp(this@OnboardingActivity, 24)
            )
        }

        val progress = (step + 1).toFloat() / totalSteps.toFloat()
        outer.addView(
            Ui.stepProgressBar(this, progress, 3),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3))
        )

        outer.addView(
            Ui.brandRow(this, "Awareness", 18).apply {
                setPadding(0, Ui.dp(this@OnboardingActivity, 20), 0, Ui.dp(this@OnboardingActivity, 16))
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
            2 -> buildTimeAuditStep(body, bottomBar)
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
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 28f), Ui.LINE, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 20), 0, Ui.dp(this@OnboardingActivity, 20), 0)
        }

        val sendBtn = Ui.circleIconButton(
            this,
            IconKind.ARROW_RIGHT,
            sizeDp = 54,
            iconDp = 20,
            bgColor = if (userName.isNotBlank()) Ui.CREAM else Color.parseColor("#474E41"),
            borderColor = null,
            tintColor = Ui.INK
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
                sendBtn.background = Ui.roundRect(if (ok) Ui.CREAM else Color.parseColor("#474E41"), Ui.dpf(this@OnboardingActivity, 27f))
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
                setBackgroundColor(Ui.LINE)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
            addView(TextView(this@OnboardingActivity).apply {
                text = "Choose up to 3"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.DIM)
                setPadding(Ui.dp(this@OnboardingActivity, 12), 0, Ui.dp(this@OnboardingActivity, 12), 0)
            })
            addView(View(this@OnboardingActivity).apply {
                setBackgroundColor(Ui.LINE)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
        }
        body.addView(dividerRow)

        val wrap = WrapLayout(this, Ui.dp(this, 9), Ui.dp(this, 9))
        val chipViews = mutableListOf<Pair<String, TextView>>()

        fun styleChip(tv: TextView, selected: Boolean) {
            tv.background = Ui.roundRect(
                if (selected) Color.parseColor("#232C20") else Ui.SURFACE,
                Ui.dpf(this, 24f),
                if (selected) Ui.SAGE else Ui.LINE,
                Ui.dp(this, 1).coerceAtLeast(1)
            )
            tv.setTextColor(if (selected) Ui.SAGE else Ui.TEXT)
        }

        for (label in goalOptions) {
            val tv = TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                setPadding(Ui.dp(this@OnboardingActivity, 17), Ui.dp(this@OnboardingActivity, 10), Ui.dp(this@OnboardingActivity, 17), Ui.dp(this@OnboardingActivity, 10))
                isClickable = true
                isFocusable = true
            }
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

    private fun buildTimeAuditStep(body: LinearLayout, bottom: LinearLayout) {
        body.addView(headline("That time adds up."))
        body.addView(subText("About how much time do you spend on your phone each day?"))

        val bigHours = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 44f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 20), 0, Ui.dp(this@OnboardingActivity, 2))
        }

        val perDay = TextView(this).apply {
            text = "a day"
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 10))
        }

        val impactCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 16))
        }

        val impactNum = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 40f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }

        val impactCaption = TextView(this).apply {
            text = "full days every year"
            typeface = Ui.SANS_MEDIUM
            textSize = 13.5f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 2), 0, Ui.dp(this@OnboardingActivity, 2))
        }

        val impactSub = TextView(this).apply {
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 14))
        }

        val grid = DayGridView(this)

        val legendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@OnboardingActivity, 10), 0, Ui.dp(this@OnboardingActivity, 8))
        }
        val legendLeft = TextView(this).apply {
            text = "1 tile = 1 day"
            typeface = Ui.SANS
            textSize = 10.5f
            setTextColor(Ui.DIM)
        }
        val legendRight = TextView(this).apply {
            typeface = Ui.SANS
            textSize = 10.5f
            setTextColor(Ui.DIM)
        }
        legendRow.addView(legendLeft, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        legendRow.addView(legendRight)

        val amberNote = TextView(this).apply {
            text = "Awareness helps you get some of that time back."
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(Ui.AMBER)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 4), 0, 0)
        }

        fun updateAudit(hrs: Float) {
            val h = hrs.toInt()
            val m = ((hrs - h) * 60f).roundToInt()
            bigHours.text = String.format(Locale.US, "%dh %02dm", h, m)
            val totalHoursYear = (hrs * 365f).roundToInt()
            val fullDays = (totalHoursYear / 24f).roundToInt()
            val pct = ((fullDays / 365f) * 100f).roundToInt()
            impactNum.text = fullDays.toString()
            impactSub.text = "That\u2019s ${String.format(Locale.US, "%,d", totalHoursYear)} hours."
            legendRight.text = "About $pct% of the year"
            grid.setLitDays(fullDays)
        }

        val ruler = RulerSliderView(this, dailyHours) { hrs ->
            dailyHours = hrs
            updateAudit(hrs)
        }

        updateAudit(dailyHours)

        body.addView(bigHours)
        body.addView(perDay)
        body.addView(ruler)

        impactCard.addView(impactNum)
        impactCard.addView(impactCaption)
        impactCard.addView(impactSub)
        impactCard.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        impactCard.addView(legendRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        impactCard.addView(amberNote)

        body.addView(
            impactCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 12)
            }
        )

        bottom.addView(Ui.creamButton(this, "Start saving time") {
            // الرقم اللي اختاره في الخطوة دي هو الهدف اليومي نفسه.
            Prefs.setDailyGoalMinutes(this, (dailyHours * 60f).roundToInt())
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
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 20, if (granted) Ui.GREEN else Ui.LINE)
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
                    bg = if (granted) Color.parseColor("#182317") else Color.parseColor("#231E14"),
                    border = if (granted) Color.parseColor("#2B3E28") else Color.parseColor("#3E331F")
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
            description = "Lets Awareness detect blocked apps the instant they open and close them at 00:00.",
            extraHint = "Installed outside Play Store? Open App Info \u2192 More \u2192 Allow restricted settings, then return here to enable it.",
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
            description = "Required so the Gatekeeper Check In appears immediately above blocked apps on modern Android.",
            extraHint = null,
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
            description = "Stops the system from pausing your timers in the background. Actual daily use stays under 1%.",
            extraHint = null,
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
                HourglassMarkView(this@OnboardingActivity),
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

        val existing = Prefs.getApiKey(this)
        val input = EditText(this).apply {
            hint = "Paste Gemini API key..."
            setText(existing)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 13.5f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 16f), Ui.LINE, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14))
        }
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
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20))
        }

        card.addView(TextView(this).apply {
            text = "Your setup"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 12))
        })

        fun summaryRow(icon: IconKind, tint: Int, bg: Int, border: Int, title: String, desc: String) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@OnboardingActivity, 6), 0, Ui.dp(this@OnboardingActivity, 6))
            }
            row.addView(Ui.iconChip(this, icon, sizeDp = 32, iconDp = 15, tint = tint, bg = bg, border = border, radiusDp = 10))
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
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)
        }

        val goalsSummary = if (selectedGoals.isEmpty()) "Deeper focus" else selectedGoals.joinToString(" \u00B7 ")
        val permsCount = Ui.countPermissionsGranted(this)
        val hasKey = Prefs.getApiKey(this).length >= 10

        summaryRow(
            IconKind.SPARK,
            Ui.SAGE,
            Ui.SURFACE_2,
            Ui.LINE,
            display,
            "$goalsSummary \u00B7 ${dailyHours.toInt()}h/day"
        )
        card.addView(Ui.divider(this, 8))
        summaryRow(
            IconKind.CHECK,
            if (permsCount == 3) Ui.GREEN else Ui.AMBER,
            if (permsCount == 3) Color.parseColor("#182317") else Color.parseColor("#231E14"),
            if (permsCount == 3) Color.parseColor("#2B3E28") else Color.parseColor("#3E331F"),
            "Permissions",
            "$permsCount of 3 active"
        )
        card.addView(Ui.divider(this, 8))
        summaryRow(
            IconKind.CHAT,
            if (hasKey) Ui.GREEN else Ui.RED,
            if (hasKey) Color.parseColor("#182317") else Ui.ERROR_BG,
            if (hasKey) Color.parseColor("#2B3E28") else Ui.ERROR_LINE,
            "Gatekeeper",
            if (hasKey) "Ready \u00B7 Egyptian Arabic replies" else "API key not set"
        )

        body.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 14)
            }
        )

        bottom.addView(Ui.creamButton(this, "Looks good") {
            Prefs.setOnboarded(this, true)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            finish()
        })
    }
}
