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
    private val totalSteps = 8
    private var selectedGoals = mutableListOf<String>()
    private var dailyHours = 5f
    private var userName = ""

    private val goalOptions = listOf(
        "تقليل وقت الشاشة",
        "نوم أهدى",
        "تركيز أعمق",
        "وقت مع الناس",
        "تصفح أقل",
        "هدوء أكتر",
        "فضول بس"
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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = AmbientBackgroundDrawable()
            setPadding(Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 22))
        }

        val progress = (step + 1).toFloat() / totalSteps.toFloat()
        outer.addView(
            Ui.stepProgressBar(this, progress, 3),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3))
        )

        val brand = Ui.brandRow(this, "Save Your Life", 18).apply {
            setPadding(0, Ui.dp(this@OnboardingActivity, 22), 0, Ui.dp(this@OnboardingActivity, 14))
        }
        val brandWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            addView(brand)
        }
        outer.addView(brandWrap)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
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
        outer.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        outer.addView(bottomBar)
        setContentView(outer)
    }

    private fun headline(text: String, sizeSp: Float = 27f): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SERIF
            textSize = sizeSp
            setTextColor(Ui.TEXT)
            setLineSpacing(Ui.dpf(this@OnboardingActivity, 4f), 1.08f)
            setPadding(0, Ui.dp(this@OnboardingActivity, 6), 0, Ui.dp(this@OnboardingActivity, 8))
        }
    }

    private fun subText(text: String, color: Int = Ui.MUTED): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 15f
            setTextColor(color)
            setLineSpacing(Ui.dpf(this@OnboardingActivity, 4f), 1.1f)
        }
    }

    private fun privacyNote(text: String = "بياناتك ومفتاحك محفوظين على جهازك فقط — مفيش أي سيرفر."): TextView {
        return TextView(this).apply {
            this.text = text
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 12), 0, 0)
        }
    }

    private fun buildNameStep(body: LinearLayout, bottom: LinearLayout) {
        body.addView(headline("أهلاً بيك في\nSave Your Life!"))
        body.addView(subText("خلّينا نوسّع مكان للحاجات اللي بتحبها وتستاهل وقتك.\nتحب نناديك بإيه؟"))

        val spacer = View(this)
        body.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))

        val errorTv = TextView(this).apply {
            text = "اكتب اسمك الأول عشان نبدأ."
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.RED)
            visibility = View.GONE
            setPadding(Ui.dp(this@OnboardingActivity, 8), 0, Ui.dp(this@OnboardingActivity, 8), Ui.dp(this@OnboardingActivity, 8))
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val nameInput = EditText(this).apply {
            hint = "اسمك"
            setText(userName)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 15.5f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 28f), Ui.LINE, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 20), 0, Ui.dp(this@OnboardingActivity, 20), 0)
        }

        val sendBtn = TextView(this).apply {
            text = "←"
            typeface = Ui.SANS_MEDIUM
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Ui.INK)
            background = Ui.roundRect(if (userName.isNotBlank()) Ui.CREAM else Color.parseColor("#474E41"), Ui.dpf(this@OnboardingActivity, 28f))
            isClickable = true
            isFocusable = true
        }

        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val ok = !s.isNullOrBlank()
                sendBtn.background = Ui.roundRect(if (ok) Ui.CREAM else Color.parseColor("#474E41"), Ui.dpf(this@OnboardingActivity, 28f))
                errorTv.visibility = View.GONE
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        sendBtn.setOnClickListener {
            val clean = nameInput.text.toString().trim()
            if (clean.isEmpty()) {
                errorTv.visibility = View.VISIBLE
                return@setOnClickListener
            }
            userName = clean
            Prefs.setName(this, clean)
            step = 1
            renderStep()
        }

        inputRow.addView(
            nameInput,
            LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f).apply { marginEnd = Ui.dp(this@OnboardingActivity, 10) }
        )
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)))

        bottom.addView(errorTv)
        bottom.addView(inputRow)
        bottom.addView(privacyNote())
    }

    private fun buildGoalsStep(body: LinearLayout, bottom: LinearLayout) {
        val display = userName.ifBlank { "صاحبي" }
        body.addView(headline("تشرفنا يا $display!"))
        body.addView(subText("إيه اللي جابك هنا؟"))

        val dividerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@OnboardingActivity, 32), 0, Ui.dp(this@OnboardingActivity, 18))
            addView(View(this@OnboardingActivity).apply {
                setBackgroundColor(Ui.LINE)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
            addView(TextView(this@OnboardingActivity).apply {
                text = "اختار لحد 3"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.DIM)
                setPadding(Ui.dp(this@OnboardingActivity, 12), 0, Ui.dp(this@OnboardingActivity, 12), 0)
            })
            addView(View(this@OnboardingActivity).apply {
                setBackgroundColor(Ui.LINE)
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1), 1f)
            })
        }
        body.addView(dividerRow)

        val wrap = WrapLayout(this, Ui.dp(this, 10), Ui.dp(this, 10)).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val chipViews = mutableListOf<Pair<String, TextView>>()
        fun styleChip(tv: TextView, selected: Boolean) {
            tv.background = Ui.roundRect(
                if (selected) Color.parseColor("#252D21") else Ui.SURFACE,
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
                textSize = 14f
                setPadding(Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 18), Ui.dp(this@OnboardingActivity, 12))
                isClickable = true
                isFocusable = true
            }
            styleChip(tv, selectedGoals.contains(label))
            tv.setOnClickListener {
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

        bottom.addView(Ui.creamButton(this, "كمّل") {
            Prefs.setGoals(this, selectedGoals)
            step = 2
            renderStep()
        })
        bottom.addView(privacyNote())
    }

    private fun buildTimeAuditStep(body: LinearLayout, bottom: LinearLayout) {
        body.addView(headline("ده وقت بيتجمع بسرعة."))
        body.addView(subText("تقريباً بتقضي قد إيه على موبايلك كل يوم؟"))

        val bigHours = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 46f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(0, Ui.dp(this@OnboardingActivity, 26), 0, Ui.dp(this@OnboardingActivity, 2))
        }

        val perDay = TextView(this).apply {
            text = "يومياً"
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 12))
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
            textDirection = View.TEXT_DIRECTION_LTR
        }

        val impactCaption = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 2))
        }

        val impactSub = TextView(this).apply {
            typeface = Ui.SANS
            textSize = 12.5f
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
            text = "■ مربع = يوم"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
        }
        val legendRight = TextView(this).apply {
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.END
        }
        legendRow.addView(legendLeft, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        legendRow.addView(legendRight)

        val amberNote = TextView(this).apply {
            text = "Save Your Life يقدر يرجّعلك جزء كبير من الوقت ده."
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(Ui.AMBER)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@OnboardingActivity, 4), 0, 0)
        }

        fun updateAudit(hrs: Float) {
            val h = hrs.toInt()
            val m = ((hrs - h) * 60f).roundToInt()
            bigHours.text = String.format(java.util.Locale.US, "%dh %02dm", h, m)
            val totalHoursYear = (hrs * 365f).roundToInt()
            val fullDays = (totalHoursYear / 24f).roundToInt()
            val pct = ((fullDays / 365f) * 100f).roundToInt()
            impactNum.text = fullDays.toString()
            impactCaption.text = "يوم كامل كل سنة"
            impactSub.text = "يعني حوالي $totalHoursYear ساعة سنوياً"
            legendRight.text = "حوالي $pct% من السنة"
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
                topMargin = Ui.dp(this@OnboardingActivity, 14)
            }
        )

        bottom.addView(Ui.creamButton(this, "ابدأ توفير وقتك") {
            step = 3
            renderStep()
        })
        bottom.addView(privacyNote())
    }

    private fun buildPermissionStep(
        body: LinearLayout,
        bottom: LinearLayout,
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

        val badge = TextView(this).apply {
            text = if (granted) "مفعّل ✓" else "مطلوب تفعيل"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(if (granted) Ui.GREEN else Ui.AMBER)
            background = Ui.roundRect(
                if (granted) Color.parseColor("#1B2819") else Color.parseColor("#2A2417"),
                Ui.dpf(this@OnboardingActivity, 16f)
            )
            setPadding(Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 6), Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 6))
        }
        val badgeWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(badge)
        }
        card.addView(badgeWrap)

        if (extraHint != null) {
            card.addView(TextView(this).apply {
                text = extraHint
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.AMBER)
                setLineSpacing(Ui.dpf(this@OnboardingActivity, 3f), 1.15f)
                setPadding(0, Ui.dp(this@OnboardingActivity, 14), 0, 0)
            })
        }

        body.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 24)
            }
        )

        if (granted) {
            bottom.addView(Ui.creamButton(this, "كمّل") {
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

        bottom.addView(Ui.ghostButton(this, "بعدين") {
            step++
            renderStep()
        })
    }

    private fun buildAccessibilityStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            granted = Ui.isAccessibilityEnabled(this),
            title = "إذن خدمة المراقبة",
            description = "ده اللي بيخلي Save Your Life يحس أول ما تفتح تطبيق مقيد، ويطردك في نفس الثانية لما وقتك يخلص.",
            extraHint = "لو التطبيق متثبت من بره Play Store وظهرلك الإذن مقفول: افتح إعدادات التطبيق ← التلات نقط فوق ← Allow restricted settings، وبعدين ارجع فعّله.",
            actionLabel = "فتح إعدادات المراقبة",
            onOpenSetting = {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )
    }

    private fun buildOverlayStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            granted = Ui.canDrawOverlays(this),
            title = "إذن الظهور فوق التطبيقات",
            description = "ضروري عشان شاشة الاستئذان من الحارس تفتح فوراً فوق الشاشة وما تتحجبش بنظام Android الحديث.",
            extraHint = null,
            actionLabel = "تفعيل الظهور فوق التطبيقات",
            onOpenSetting = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        )
    }

    private fun buildBatteryStep(body: LinearLayout, bottom: LinearLayout) {
        buildPermissionStep(
            body,
            bottom,
            granted = Ui.isBatteryUnrestricted(this),
            title = "البطارية غير مقيدة",
            description = "عشان النظام ما يجمّدش مؤقت الحارس في الخلفية — واستهلاك التطبيق الفعلي أقل من 1% في اليوم.",
            extraHint = null,
            actionLabel = "إلغاء قيود البطارية",
            onOpenSetting = {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        )
    }

    private fun buildApiKeyStep(body: LinearLayout, bottom: LinearLayout) {
        val markWrap = FrameLayout(this).apply {
            setPadding(0, Ui.dp(this@OnboardingActivity, 10), 0, Ui.dp(this@OnboardingActivity, 14))
            addView(BrandMarkView(this@OnboardingActivity), FrameLayout.LayoutParams(Ui.dp(this@OnboardingActivity, 68), Ui.dp(this@OnboardingActivity, 68), Gravity.CENTER))
        }
        body.addView(markWrap)
        body.addView(Ui.capsLabel(this, "MEET YOUR GATEKEEPER", Ui.MUTED).apply { gravity = Gravity.CENTER })
        body.addView(headline("فعّل الحارس", 30f).apply { gravity = Gravity.CENTER })
        body.addView(subText("الصق مفتاح Gemini API عشان الحارس يقيّم أسبابك ويحدد الدقايق المناسبة.").apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 20))
        })

        val existing = Prefs.getApiKey(this)
        val input = EditText(this).apply {
            hint = "الصق مفتاح Gemini API هنا..."
            setText(existing)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 13.5f
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@OnboardingActivity, 16f), Ui.LINE, Ui.dp(this@OnboardingActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14), Ui.dp(this@OnboardingActivity, 16), Ui.dp(this@OnboardingActivity, 14))
        }
        body.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)))

        val errTv = TextView(this).apply {
            text = "المفتاح قصير جداً — لازم يكون 10 حروف على الأقل."
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.RED)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, Ui.dp(this@OnboardingActivity, 10), 0, 0)
        }
        body.addView(errTv)

        bottom.addView(Ui.creamButton(this, "حفظ ومتابعة") {
            val k = input.text.toString().trim()
            if (k.length < 10) {
                errTv.visibility = View.VISIBLE
                return@creamButton
            }
            Prefs.setApiKey(this, k)
            step = 7
            renderStep()
        })
        bottom.addView(privacyNote())
    }

    private fun buildReadyStep(body: LinearLayout, bottom: LinearLayout) {
        val display = userName.ifBlank { "صاحبي" }
        body.addView(headline("بداية ممتازة يا $display!\nده ملخص إعدادك."))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@OnboardingActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20), Ui.dp(this@OnboardingActivity, 20))
        }

        val cardHead = TextView(this).apply {
            text = "إعدادك الحالي"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
            setPadding(0, 0, 0, Ui.dp(this@OnboardingActivity, 12))
        }
        card.addView(cardHead)

        fun summaryItem(title: String, desc: String, accent: Int = Ui.AMBER) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@OnboardingActivity, 6), 0, Ui.dp(this@OnboardingActivity, 6))
            }
            val dot = View(this).apply {
                background = Ui.roundRect(accent, Ui.dpf(this@OnboardingActivity, 6f))
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@OnboardingActivity, 12), 0, Ui.dp(this@OnboardingActivity, 12), 0)
                addView(TextView(this@OnboardingActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14.5f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@OnboardingActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 12.5f
                    setTextColor(Ui.MUTED)
                })
            }
            row.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 10), Ui.dp(this, 10)))
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row)
        }

        val goalsSummary = if (selectedGoals.isEmpty()) "تركيز أعمق ووقت أهدى" else selectedGoals.joinToString(" · ")
        val permsCount = Ui.countPermissionsGranted(this)
        val hasKey = Prefs.getApiKey(this).length >= 10

        summaryItem(display, "$goalsSummary\nوقت يومي تقريبي: ${dailyHours.toInt()} ساعات", Ui.SAGE)
        card.addView(Ui.divider(this, 8))
        summaryItem(
            "الأذونات",
            if (permsCount == 3) "التلات أذونات مفعّلة بالكامل ✓" else "$permsCount من 3 مفعّل — تقدر تكملهم من الإعدادات",
            if (permsCount == 3) Ui.GREEN else Ui.AMBER
        )
        card.addView(Ui.divider(this, 8))
        summaryItem(
            "الحارس (Gemini)",
            if (hasKey) "جاهز يقيّم أسبابك ويستقبلك" else "لسه مش متضاف",
            if (hasKey) Ui.GREEN else Ui.RED
        )

        body.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 18)
            }
        )

        bottom.addView(Ui.creamButton(this, "يلا نبدأ") {
            Prefs.setOnboarded(this, true)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
            finish()
        })
        bottom.addView(privacyNote("تقدر تختار التطبيقات المقيدة من تبويب التطبيقات فوراً."))
    }
}
