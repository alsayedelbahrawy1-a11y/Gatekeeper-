package com.alsayed.gatekeeper

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SessionActivity : Activity() {

    private var chosenMinutes = 25
    private var showCustomInput = false
    private var customInputText = ""
    private var taskDraft = ""
    private var customInputView: EditText? = null
    private var taskInputView: EditText? = null
    private val handler = Handler(Looper.getMainLooper())

    private var countdownTv: TextView? = null
    private var subtitleTv: TextView? = null
    private var sessionLengthSubtitleRef: TextView? = null
    private var pauseIconRef: VectorIconView? = null
    private var barFill: View? = null
    private var barTotalWidthPx = 0
    private var breakOverlay: BreakView? = null
    private var breakFinishedUiShown = false
    private var sceneView: SessionSceneView? = null
    private var topSpacerLp: LinearLayout.LayoutParams? = null
    private var exactAlarmNoticeShown = false
    private var permissionsDialog: Dialog? = null
    private var saveTemplateDialog: Dialog? = null
    private var pendingPermissionsRecap = false

    // ضغطة مطوّلة 5 ثوانٍ على زر End early.
    private var holdEndActive = false
    private var holdEndStartElapsed = 0L
    private var holdEndFillRef: View? = null
    private var holdEndLabelRef: TextView? = null
    private var holdEndBtnRef: FrameLayout? = null

    private val chromeViews = mutableListOf<View>()
    private var focusMode = false
    private var contentRoot: View? = null
    private var donePromptVisible = false

    private val recapRunnable = Runnable { maybeShowPermissionsRecap() }

    private val holdEndTick = object : Runnable {
        override fun run() {
            if (!holdEndActive) return
            val btn = holdEndBtnRef ?: return
            val elapsed = SystemClock.elapsedRealtime() - holdEndStartElapsed
            val frac = (elapsed.toFloat() / HOLD_TO_END_MS.toFloat()).coerceIn(0f, 1f)
            val fill = holdEndFillRef
            if (fill != null && btn.width > 0) {
                val lp = fill.layoutParams
                lp.width = (btn.width * frac).toInt()
                fill.layoutParams = lp
            }
            if (elapsed >= HOLD_TO_END_MS) {
                holdEndActive = false
                btn.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                performEndEarly()
                return
            }
            val secsLeft = (((HOLD_TO_END_MS - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(1)
            holdEndLabelRef?.text = "Hold \u00B7 ${secsLeft}s"
            handler.postDelayed(this, 50L)
        }
    }

    private fun cancelHoldToEnd() {
        holdEndActive = false
        handler.removeCallbacks(holdEndTick)
        holdEndFillRef?.let { fill ->
            val lp = fill.layoutParams
            lp.width = 0
            fill.layoutParams = lp
        }
        holdEndLabelRef?.text = "Hold to end"
    }

    private fun performEndEarly() {
        if (Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis()) {
            completeSessionAndBreak(alert = true)
            return
        }
        if (!Prefs.isSessionActive(this) && !Prefs.isSessionPaused(this)) {
            refreshScreen()
            return
        }
        SessionAlarm.cancel(this)
        DndSync.restoreIfNeeded(this)
        Prefs.endSessionEarlyAndRecord(this)
        val back = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(back)
        finish()
    }

    private val tick = object : Runnable {
        override fun run() {
            val endedAt = Prefs.getSessionEnd(this@SessionActivity)
            if (endedAt in 1L..System.currentTimeMillis()) {
                completeSessionAndBreak(alert = true)
                return
            }
            if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                when {
                    Prefs.pendingBreakPlan(this@SessionActivity) != null -> showSessionDonePrompt()
                    Prefs.isBreakActive(this@SessionActivity) -> showBreakScreen()
                    else -> renderSetup()
                }
                return
            }
            val active = Prefs.isSessionActive(this@SessionActivity)
            val leftMs = if (active) Prefs.sessionLeftMs(this@SessionActivity) else Prefs.pausedLeftMs(this@SessionActivity)

            if (active && leftMs <= 0L) {
                completeSessionAndBreak(alert = true)
                return
            }

            updateActiveDisplay(leftMs, active)
            if (active) {
                handler.postDelayed(this, leftMs.coerceIn(50L, 1000L))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chosenMinutes = Prefs.lastSessionMinutes(this)
        taskDraft = Prefs.continueTask(this)
        if (savedInstanceState != null) {
            val savedMinutes = savedInstanceState.getInt(STATE_MINUTES, chosenMinutes)
            if (savedMinutes in 1..600) chosenMinutes = savedMinutes
            showCustomInput = savedInstanceState.getBoolean(STATE_CUSTOM, showCustomInput)
            customInputText = savedInstanceState.getString(STATE_CUSTOM_TEXT, customInputText) ?: ""
            taskDraft = savedInstanceState.getString(STATE_TASK_DRAFT, taskDraft) ?: ""
            focusMode = savedInstanceState.getBoolean(STATE_FOCUS, focusMode)
        }
        Ui.applyDarkWindow(this, Color.parseColor("#131C16"))
        if (savedInstanceState == null && handleStartIntent(intent)) {
            return
        }
        refreshScreen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        captureDraftInputs()
        outState.putInt(STATE_MINUTES, chosenMinutes)
        outState.putBoolean(STATE_CUSTOM, showCustomInput)
        outState.putString(STATE_CUSTOM_TEXT, customInputText)
        outState.putString(STATE_TASK_DRAFT, taskDraft)
        outState.putBoolean(STATE_FOCUS, focusMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleStartIntent(intent)) return
        refreshScreen()
    }

    private fun handleStartIntent(intent: Intent?): Boolean {
        if (intent == null || !intent.hasExtra(EXTRA_START_MINUTES)) return false
        val minutes = intent.getIntExtra(EXTRA_START_MINUTES, 0)
        val extraTask = intent.getStringExtra(EXTRA_START_TASK)
        intent.removeExtra(EXTRA_START_MINUTES)
        intent.removeExtra(EXTRA_START_TASK)
        if (minutes !in 1..600) return false
        if (Prefs.pendingBreakPlan(this) != null ||
            Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis() ||
            Prefs.isBreakActive(this) ||
            Prefs.isSessionActive(this) ||
            Prefs.isSessionPaused(this)
        ) {
            return false
        }
        val task = extraTask ?: Prefs.continueTask(this)
        startSessionMinutes(minutes, task)
        return true
    }

    private fun refreshScreen() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        val endedAt = Prefs.getSessionEnd(this)
        when {
            Prefs.pendingBreakPlan(this) != null -> showSessionDonePrompt()
            endedAt in 1L..System.currentTimeMillis() -> completeSessionAndBreak(alert = true)
            Prefs.isBreakActive(this) -> showBreakScreen()
            Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) -> renderActive()
            else -> renderSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        val endedAt = Prefs.getSessionEnd(this)
        when {
            Prefs.pendingBreakPlan(this) != null -> {
                if (!donePromptVisible) showSessionDonePrompt()
            }
            endedAt in 1L..System.currentTimeMillis() -> {
                completeSessionAndBreak(alert = true)
            }
            Prefs.isBreakActive(this) -> {
                if (breakOverlay == null) {
                    showBreakScreen()
                } else {
                    sceneView?.stopAnimating()
                    handler.post(breakTick)
                }
            }
            breakOverlay != null -> {
                if (breakFinishedUiShown) {
                    breakOverlay?.showFinished()
                } else {
                    SessionEndDispatch.alertBreakIfDue(this)
                    breakFinishedUiShown = true
                    breakOverlay?.showFinished()
                }
            }
            donePromptVisible -> renderSetup()
            Prefs.isSessionActive(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    sceneView?.startAnimating()
                    sceneView?.setPaused(false)
                    pauseIconRef?.setState(IconKind.PAUSE, Ui.TEXT, true)
                    sessionLengthSubtitleRef?.text = "Regular \u00B7 ${Ui.formatDuration(Prefs.getSessionMinutes(this).coerceAtLeast(1))}"
                    handler.post(tick)
                }
            }
            Prefs.isSessionPaused(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    sceneView?.startAnimating()
                    sceneView?.setPaused(true)
                    pauseIconRef?.setState(IconKind.PLAY, Ui.TEXT, true)
                    sessionLengthSubtitleRef?.text = "Regular \u00B7 ${Ui.formatDuration(Prefs.getSessionMinutes(this).coerceAtLeast(1))}"
                    updateActiveDisplay(Prefs.pausedLeftMs(this), false)
                }
            }
            countdownTv != null -> renderSetup()
            exactAlarmNoticeShown != !SessionAlarm.canScheduleExact(this) -> renderSetup()
            else -> {
                sceneView?.startAnimating()
                sceneView?.setPaused(false)
            }
        }
    }

    override fun onPause() {
        cancelHoldToEnd()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(recapRunnable)
        sceneView?.stopAnimating()
        super.onPause()
    }

    private fun captureDraftInputs() {
        customInputView?.let { customInputText = it.text.toString() }
        taskInputView?.let { taskDraft = it.text.toString() }
    }

    private fun setupHeroDuration(rawCustom: String): String {
        val parsed = if (showCustomInput) rawCustom.trim().toIntOrNull() else null
        return Ui.formatDuration(if (parsed != null && parsed in 1..600) parsed else chosenMinutes)
    }

    private fun renderSetup() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        captureDraftInputs()
        keepScreenOn(false)
        breakOverlay = null
        breakFinishedUiShown = false
        donePromptVisible = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        topSpacerLp = null
        exitFocusMode()
        // شاشة الإعداد القديمة اتشالت من المسار: تاب Focus هو اللي بيملك الإعداد دلوقتي.
        // لو الجلسة اتفتحت ومفيش حاجة تتعرض (لا جلسة، ولا استراحة، ولا استراحة مستنية)
        // بنقفل الجلسة ونرجّع المستخدم لتاب Focus في MainActivity.
        returnToFocusTab()
    }

    /** رجوع لـMainActivity على تاب Focus بدل شاشة إعداد جوه الجلسة. */
    private fun returnToFocusTab() {
        val back = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
        }
        startActivity(back)
        finish()
    }

    private fun buildTaskInput(compact: Boolean): EditText {
        return EditText(this).apply {
            hint = "Working on (optional)..."
            setHintTextColor(Color.parseColor("#9BA194"))
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = if (compact) 13f else 13.5f
            isSingleLine = true
            setText(taskDraft)
            setSelection(text.length)
            background = Ui.roundRect(
                Color.parseColor("#33141713"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#38F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                Ui.dp(this@SessionActivity, 14),
                Ui.dp(this@SessionActivity, if (compact) 8 else 10),
                Ui.dp(this@SessionActivity, 14),
                Ui.dp(this@SessionActivity, if (compact) 8 else 10)
            )
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    taskDraft = s?.toString() ?: ""
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
    }

    private fun buildTemplatesBar(
        scene: SessionSceneView,
        compact: Boolean,
        onApply: (SessionTemplate) -> Unit
    ): View {
        val templates = Prefs.getTemplates(this)
        val wrap = WrapLayout(this, Ui.dp(this, 6), Ui.dp(this, 6))
        for (tpl in templates) {
            val tv = Ui.noBreak(TextView(this).apply {
                text = "${tpl.name} \u00B7 ${Ui.formatDuration(tpl.minutes)}"
                typeface = Ui.SANS_MEDIUM
                textSize = if (compact) 11f else 11.5f
                setTextColor(Ui.SAGE)
                background = Ui.roundRect(
                    Color.parseColor("#4D182118"),
                    Ui.dpf(this@SessionActivity, 16f),
                    Color.parseColor("#44C6D5B0"),
                    Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
                )
                setPadding(Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 6), Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 6))
                isClickable = true
                isLongClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    onApply(tpl)
                }
                setOnLongClickListener {
                    confirmDeleteTemplate(tpl)
                    true
                }
            })
            wrap.addView(tv)
        }
        val saveChip = Ui.noBreak(TextView(this).apply {
            text = "+ Save preset"
            typeface = Ui.SANS_MEDIUM
            textSize = if (compact) 11f else 11.5f
            setTextColor(Color.parseColor("#CBD3C4"))
            background = Ui.roundRect(
                Color.parseColor("#33141713"),
                Ui.dpf(this@SessionActivity, 16f),
                Color.parseColor("#33F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 6), Ui.dp(this@SessionActivity, 11), Ui.dp(this@SessionActivity, 6))
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                showSaveTemplateDialog(scene)
            }
        })
        wrap.addView(saveChip)
        return wrap
    }

    private fun confirmDeleteTemplate(tpl: SessionTemplate) {
        AlertDialog.Builder(this)
            .setTitle("Remove preset?")
            .setMessage("Remove \"${tpl.name}\" (${Ui.formatDuration(tpl.minutes)})?")
            .setPositiveButton("Remove") { _, _ ->
                val remaining = Prefs.getTemplates(this).filterNot { it.id == tpl.id }
                Prefs.saveTemplates(this, remaining)
                renderSetup()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSaveTemplateDialog(scene: SessionSceneView) {
        captureDraftInputs()
        val minutes = if (showCustomInput) {
            customInputText.trim().toIntOrNull()?.takeIf { it in 1..600 } ?: chosenMinutes
        } else chosenMinutes
        val soundKey = Prefs.sessionSound(this)
        val style = scene.getStyle()
        val task = taskDraft.trim()

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val nameInput = EditText(this).apply {
            hint = "Preset name (e.g. Deep work)"
            setText(task.take(20))
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@SessionActivity, 14f), Ui.LINE_STRONG, Ui.dp(this@SessionActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 12))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(this@SessionActivity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 18))
            addView(Ui.capsLabel(this@SessionActivity, "Save preset", Ui.SAGE))
            addView(TextView(this@SessionActivity).apply {
                text = "${Ui.formatDuration(minutes)} \u00B7 ${style.label} \u00B7 ${SessionSound.label(this@SessionActivity, soundKey)}" +
                    if (task.isNotBlank()) " \u00B7 $task" else ""
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 12))
            })
            addView(nameInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(
                Ui.creamButton(this@SessionActivity, "Save") {
                    val label = nameInput.text.toString().trim()
                    if (label.isEmpty()) {
                        Toast.makeText(this@SessionActivity, "Enter a preset name", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    val current = Prefs.getTemplates(this@SessionActivity).toMutableList()
                    if (current.size >= 6) {
                        Toast.makeText(this@SessionActivity, "Up to 6 presets saved. Long-press one to remove it.", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    current.add(
                        SessionTemplate(
                            id = "tpl_${System.currentTimeMillis()}",
                            name = label,
                            minutes = minutes,
                            sceneStyle = style.key,
                            soundKey = soundKey,
                            task = task
                        )
                    )
                    Prefs.saveTemplates(this@SessionActivity, current)
                    dialog.dismiss()
                    renderSetup()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@SessionActivity, 50)).apply {
                    topMargin = Ui.dp(this@SessionActivity, 16)
                }
            )
            addView(Ui.ghostButton(this@SessionActivity, "Cancel", Ui.MUTED) { dialog.dismiss() })
        }

        val frame = FrameLayout(this).apply {
            setPadding(Ui.dp(this@SessionActivity, 18), 0, Ui.dp(this@SessionActivity, 18), 0)
            addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
        saveTemplateDialog = dialog
    }

    private fun buildSetupPortrait(scene: SessionSceneView): View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 28))
        }

        val topBar = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(
                Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Focus Session"
                    typeface = Ui.SERIF
                    textSize = 27f
                    setTextColor(Ui.TEXT)
                }),
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 8)
                })
                addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 10)
                })
                addView(
                    Ui.circleIconButton(
                        this@SessionActivity,
                        IconKind.CLOSE,
                        sizeDp = 40,
                        iconDp = 18,
                        bgColor = Color.parseColor("#3316180F"),
                        borderColor = Color.parseColor("#26F2F1E8"),
                        tintColor = Ui.TEXT
                    ) { finish() }
                )
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(topBar)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val heroTv = TextView(this).apply {
            text = setupHeroDuration(customInputText)
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            Ui.noBreak(this)
        }
        root.addView(heroTv)
        root.addView(TextView(this).apply {
            text = "Protected apps stay locked until time ends"
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(Color.parseColor("#CBD3C4"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 22))
        })

        val chipsRow = WrapLayout(this, Ui.dp(this, 8), Ui.dp(this, 8))

        val customInput = EditText(this).apply {
            hint = "1 to 600 min"
            setHintTextColor(Color.parseColor("#9BA194"))
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            setText(customInputText)
            setSelection(text.length)
            visibility = if (showCustomInput) View.VISIBLE else View.GONE
            background = Ui.roundRect(
                Color.parseColor("#33141713"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#55C6D5B0"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    customInputText = s?.toString() ?: ""
                    if (showCustomInput) {
                        heroTv.text = setupHeroDuration(customInputText)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        customInputView = customInput

        val presets = listOf(25, 50, 90, -1)
        val chipButtons = mutableListOf<Pair<Int, TextView>>()
        fun refreshChips() {
            chipButtons.forEach { (v, tv) ->
                val active = if (v == -1) showCustomInput else (!showCustomInput && chosenMinutes == v)
                tv.background = Ui.roundRect(
                    if (active) Ui.CREAM else Color.parseColor("#33141713"),
                    Ui.dpf(this, 22f),
                    if (active) Ui.CREAM else Color.parseColor("#44F2F1E8"),
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.INK else Ui.TEXT)
            }
            customInput.visibility = if (showCustomInput) View.VISIBLE else View.GONE
        }

        for (m in presets) {
            val tv = TextView(this).apply {
                text = if (m == -1) "Custom" else Ui.formatDuration(m)
                typeface = Ui.SANS_MEDIUM
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@SessionActivity, 17), Ui.dp(this@SessionActivity, 10), Ui.dp(this@SessionActivity, 17), Ui.dp(this@SessionActivity, 10))
                isClickable = true
                Ui.noBreak(this)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        showCustomInput = true
                        heroTv.text = setupHeroDuration(customInput.text.toString())
                    } else {
                        showCustomInput = false
                        chosenMinutes = m
                        heroTv.text = Ui.formatDuration(m)
                    }
                    refreshChips()
                }
            }
            chipButtons.add(m to tv)
            chipsRow.addView(tv)
        }
        refreshChips()

        root.addView(chipsRow)
        root.addView(customInput, LinearLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@SessionActivity, 12)
        })

        // خانة التاسك الاختيارية — بتتحفظ للسجل اليومي فقط ومبتظهرش تحت العدّاد ولا في الإشعار.
        val taskInput = buildTaskInput(compact = false)
        taskInputView = taskInput
        root.addView(taskInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@SessionActivity, 16)
        })

        root.addView(
            buildTemplatesBar(scene, compact = false) { tpl ->
                val targetStyle = SessionSceneStyle.values().firstOrNull { it.key == tpl.sceneStyle }
                if (targetStyle != null) scene.setStyle(targetStyle)
                val safeSound = if (tpl.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(this).isBlank()) {
                    SessionSound.OFF
                } else tpl.soundKey
                Prefs.setSessionSound(this, safeSound)
                chosenMinutes = tpl.minutes
                showCustomInput = false
                taskDraft = tpl.task
                renderSetup()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@SessionActivity, 12)
            }
        )

        buildExactAlarmNotice()?.let { notice ->
            root.addView(notice, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@SessionActivity, 12)
            bottomMargin = Ui.dp(this@SessionActivity, 16)
        })
        root.addView(Ui.creamButton(this, "Start Session", IconKind.PLAY) {
            startSessionFrom(customInput)
        })

        scroll.addView(root)
        return scroll
    }

    private fun renderActive() {
        barTotalWidthPx = Ui.dp(this, 168)
        customInputView = null
        taskInputView = null
        keepScreenOn(true)
        breakOverlay = null
        breakFinishedUiShown = false
        donePromptVisible = false
        chromeViews.clear()
        cancelHoldToEnd()
        val scene = SessionSceneView(this)
        val root = if (isLandscape()) buildActiveLandscape(scene) else buildActivePortrait(scene)
        presentScene(root, scene)
        if (focusMode) applyFocusMode(true)

        val active = Prefs.isSessionActive(this)
        val initialLeft = if (active) Prefs.sessionLeftMs(this) else Prefs.pausedLeftMs(this)
        updateActiveDisplay(initialLeft, active)
        if (active) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    private fun buildActivePortrait(scene: SessionSceneView): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 30))
        }

        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val lenSub = Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
            text = "Regular \u00B7 ${Ui.formatDuration(totalMin)}"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(Color.parseColor("#C2CABA"))
        })
        sessionLengthSubtitleRef = lenSub

        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 29f
                    setTextColor(Ui.TEXT)
                }))
                addView(lenSub)
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                // البيل بين بلوك العنوان وصف الشرائح.
                addView(LinearLayout(this@SessionActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(buildAppsPill())
                })
                // صف الشرائح: مكانه ثابت تحت البيل مهما كان طول الأسماء.
                addView(LinearLayout(this@SessionActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@SessionActivity, 6), 0, 0)
                    addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 8)
                    })
                    addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 10)
                    })
                    addView(buildFocusButton(32, 16), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 32), Ui.dp(this@SessionActivity, 32)).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 6)
                    })
                    addView(
                        Ui.circleIconButton(
                            this@SessionActivity,
                            IconKind.CLOSE,
                            sizeDp = 40,
                            iconDp = 18,
                            bgColor = Color.parseColor("#3816180F"),
                            borderColor = Color.parseColor("#26F2F1E8"),
                            tintColor = Ui.TEXT
                        ) { finish() }
                    )
                })
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(header)
        chromeViews.add(header)

        val topSpace = LinearLayout.LayoutParams(1, 0, topSpaceWeight(scene.getStyle()))
        topSpacerLp = topSpace
        root.addView(View(this), topSpace)

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            Ui.noBreak(this)
        }
        subtitleTv = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(Color.parseColor("#D1D8CA"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 8), 0, Ui.dp(this@SessionActivity, 14))
            Ui.noBreak(this)
        }

        val track = buildTrack()
        val controls = buildSessionControls()

        root.addView(countdownTv)
        root.addView(subtitleTv)
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 3)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(controls)

        // المشهد بيرسم على المساحة كلها؛ البيل بقى فوق، والشريط ده بس هو اللي تحت.
        // الموضع ده بنستخدمه عشان قاعدة النبات تقف فوق الأزرار مش وراها.
        root.post {
            scene.setBottomInset((root.height - controls.top).toFloat().coerceAtLeast(0f))
        }
        chromeViews.add(track)
        chromeViews.add(controls)

        return root
    }

    private fun buildPauseButton(): FrameLayout {
        val pauseIcon = VectorIconView(
            this,
            if (Prefs.isSessionPaused(this)) IconKind.PLAY else IconKind.PAUSE,
            Ui.TEXT,
            filled = true
        )
        pauseIconRef = pauseIcon
        return FrameLayout(this).apply {
            background = Ui.roundRect(
                Color.parseColor("#DA161D17"),
                Ui.dpf(this@SessionActivity, 26f),
                Color.parseColor("#33F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            isClickable = true
            isFocusable = true
            addView(pauseIcon, FrameLayout.LayoutParams(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 18), Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                when {
                    Prefs.isSessionPaused(this@SessionActivity) -> {
                        Prefs.resumeSession(this@SessionActivity)
                        val end = Prefs.getSessionEnd(this@SessionActivity)
                        if (end > System.currentTimeMillis()) {
                            SessionAlarm.schedule(this@SessionActivity, end)
                            DndSync.sync(this@SessionActivity, shouldBeActive = true)
                            pauseIcon.setState(IconKind.PAUSE, Ui.TEXT, true)
                            handler.removeCallbacks(tick)
                            handler.post(tick)
                        } else {
                            completeSessionAndBreak(alert = true)
                        }
                    }
                    Prefs.isSessionActive(this@SessionActivity) -> {
                        Prefs.pauseSession(this@SessionActivity)
                        if (Prefs.isSessionPaused(this@SessionActivity)) {
                            SessionAlarm.cancel(this@SessionActivity)
                            DndSync.sync(this@SessionActivity, shouldBeActive = false)
                            pauseIcon.setState(IconKind.PLAY, Ui.TEXT, true)
                            handler.removeCallbacks(tick)
                            updateActiveDisplay(Prefs.pausedLeftMs(this@SessionActivity), false)
                        } else if (Prefs.getSessionEnd(this@SessionActivity) in 1L..System.currentTimeMillis()) {
                            completeSessionAndBreak(alert = true)
                        } else {
                            refreshScreen()
                        }
                    }
                    Prefs.getSessionEnd(this@SessionActivity) in 1L..System.currentTimeMillis() -> {
                        completeSessionAndBreak(alert = true)
                    }
                    else -> refreshScreen()
                }
            }
        }
    }

    private fun buildAddFiveButton(): FrameLayout {
        val label = Ui.noBreak(TextView(this).apply {
            text = "+5m"
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(Ui.SAGE)
            gravity = Gravity.CENTER
        })
        return FrameLayout(this).apply {
            background = Ui.roundRect(
                Color.parseColor("#DA161D17"),
                Ui.dpf(this@SessionActivity, 26f),
                Color.parseColor("#44C6D5B0"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            isClickable = true
            isFocusable = true
            addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                val newEnd = Prefs.addSessionMinutes(this@SessionActivity, 5)
                if (newEnd > System.currentTimeMillis()) {
                    SessionAlarm.schedule(this@SessionActivity, newEnd)
                }
                val active = Prefs.isSessionActive(this@SessionActivity)
                val left = if (active) Prefs.sessionLeftMs(this@SessionActivity) else Prefs.pausedLeftMs(this@SessionActivity)
                sessionLengthSubtitleRef?.text = "Regular \u00B7 ${Ui.formatDuration(Prefs.getSessionMinutes(this@SessionActivity).coerceAtLeast(1))}"
                updateActiveDisplay(left, active)
                if (active) {
                    handler.removeCallbacks(tick)
                    handler.post(tick)
                }
            }
        }
    }

    /** زرار Hold to end: محتاج ضغطة مستمرة 5 ثوانٍ متواصلة عشان مفيش إنهاء بالغلط. */
    @SuppressLint("ClickableViewAccessibility")
    private fun buildHoldToEndButton(): FrameLayout {
        val fill = View(this).apply {
            background = Ui.roundRect(
                Color.parseColor("#55D9756B"),
                Ui.dpf(this@SessionActivity, 26f)
            )
        }
        val label = Ui.noBreak(TextView(this).apply {
            text = "Hold to end"
            typeface = Ui.SANS_MEDIUM
            textSize = 14.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
        })
        val btn = FrameLayout(this).apply {
            background = Ui.roundRect(
                Color.parseColor("#DA161D17"),
                Ui.dpf(this@SessionActivity, 26f),
                Color.parseColor("#33F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            clipToOutline = true
            isClickable = true
            isFocusable = true
            addView(fill, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
            addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }

        holdEndFillRef = fill
        holdEndLabelRef = label
        holdEndBtnRef = btn

        btn.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    holdEndActive = true
                    holdEndStartElapsed = SystemClock.elapsedRealtime()
                    handler.removeCallbacks(holdEndTick)
                    handler.post(holdEndTick)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (holdEndActive && (event.x < -16f || event.x > v.width + 16f || event.y < -16f || event.y > v.height + 16f)) {
                        cancelHoldToEnd()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (holdEndActive) {
                        cancelHoldToEnd()
                    }
                    true
                }
                else -> false
            }
        }
        return btn
    }

    /** صف التحكم المتوازن في الوضع الرأسي: [Pause] [Hold to end] [+5m]. */
    private fun buildSessionControls(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildHoldToEndButton(), LinearLayout.LayoutParams(0, Ui.dp(this@SessionActivity, 52), 1f))
            addView(buildAddFiveButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
    }

    private fun presentScene(content: View, scene: SessionSceneView, padForIme: Boolean = false) {
        sceneView = scene
        contentRoot = content
        val host = FrameLayout(this)
        host.addView(
            scene,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        host.addView(
            content,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        setContentView(host)
        Ui.applyStatusBarInset(content)
        if (padForIme) Ui.applyImeBottomPadding(content)
        if (Prefs.isSessionPaused(this)) scene.setPaused(true)
    }

    private fun buildFocusButton(sizeDp: Int, iconDp: Int): FrameLayout =
        Ui.circleIconButton(
            this,
            IconKind.EYE,
            sizeDp = sizeDp,
            iconDp = iconDp,
            bgColor = Color.parseColor("#3316180F"),
            borderColor = Color.parseColor("#26F2F1E8"),
            tintColor = Ui.TEXT
        ) { applyFocusMode(true) }

    private fun applyFocusMode(on: Boolean) {
        focusMode = on
        chromeViews.forEach { view -> view.visibility = if (on) View.GONE else View.VISIBLE }
        val root = contentRoot ?: return
        if (on) {
            root.isClickable = true
            root.setOnClickListener {
                IconAnim.tapBounce(it)
                applyFocusMode(false)
            }
        } else {
            root.setOnClickListener(null)
            root.isClickable = false
        }
    }

    private fun exitFocusMode() {
        focusMode = false
        chromeViews.clear()
        val root = contentRoot
        contentRoot = null
        if (root != null) {
            root.setOnClickListener(null)
            root.isClickable = false
        }
    }

    private fun topSpaceWeight(style: SessionSceneStyle): Float = when (style) {
        SessionSceneStyle.SILK -> 0.36f
        else -> 0.30f
    }

    private fun buildStyleChip(scene: SessionSceneView): TextView {
        return Ui.noBreak(TextView(this).apply {
            text = scene.getStyle().label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(Color.parseColor("#D6DCCD"))
            gravity = Gravity.CENTER
            background = Ui.roundRect(
                Color.parseColor("#C416180F"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#26F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                scene.setStyle(scene.getStyle().next())
                text = scene.getStyle().label
                topSpacerLp?.let { lp ->
                    lp.weight = topSpaceWeight(scene.getStyle())
                    requestLayout()
                }
            }
        })
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun buildTrack(): FrameLayout {
        val track = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#44F2F1E8"), Ui.dpf(this@SessionActivity, 2f))
        }
        barFill = View(this).apply {
            background = Ui.roundRect(Ui.CREAM, Ui.dpf(this@SessionActivity, 2f))
        }
        track.addView(barFill, FrameLayout.LayoutParams(0, Ui.dp(this, 3)))
        return track
    }

    private fun buildExactAlarmNotice(): View? {
        if (SessionAlarm.canScheduleExact(this)) {
            exactAlarmNoticeShown = false
            return null
        }
        exactAlarmNoticeShown = true
        return TextView(this).apply {
            text = "Alerts may not wake a sleeping phone \u00B7 Allow"
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Color.parseColor("#D9B678"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                AppPermissions.openExactAlarmSettings(this@SessionActivity)
            }
        }
    }

    private fun startSessionFrom(input: EditText) {
        captureDraftInputs()
        val minutes = if (showCustomInput) {
            val raw = input.text.toString()
            customInputText = raw
            val parsed = raw.trim().toIntOrNull()
            if (parsed == null || parsed !in 1..600) {
                Toast.makeText(this, "Enter a number from 1 to 600", Toast.LENGTH_SHORT).show()
                return
            }
            parsed
        } else chosenMinutes
        startSessionMinutes(minutes, taskDraft.trim())
    }

    private fun startSessionMinutes(minutes: Int, task: String = "") {
        val askedRuntime = askNotificationPermissionIfNeeded()
        SessionAlarm.cancelBreak(this)
        SessionEndNotifier.cancelBreakEnd(this)
        Prefs.clearPendingBreak(this)
        val end = Prefs.startSession(this, minutes, task)
        SessionAlarm.schedule(this, end)
        DndSync.sync(this, shouldBeActive = true)
        renderActive()
        if (askedRuntime) {
            pendingPermissionsRecap = true
        } else {
            handler.removeCallbacks(recapRunnable)
            handler.postDelayed(recapRunnable, 500L)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATIONS && pendingPermissionsRecap) {
            pendingPermissionsRecap = false
            handler.removeCallbacks(recapRunnable)
            handler.postDelayed(recapRunnable, 300L)
        }
    }

    private fun maybeShowPermissionsRecap() {
        if (isFinishing || isDestroyed) return
        if (Prefs.permissionRecapShown(this)) return
        val missing = AppPermissions.missingLabels(this)
        if (missing.isEmpty()) return
        Prefs.setPermissionRecapShown(this, true)

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(this@SessionActivity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 18))
            addView(TextView(this@SessionActivity).apply {
                text = if (missing.size == 1) "One permission is off" else "Two permissions are off"
                typeface = Ui.SERIF
                textSize = 23f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@SessionActivity).apply {
                text = "The session starts anyway, but these keep alerts reliable in the background:"
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@SessionActivity, 8), 0, 0)
            })
            missing.forEach { label ->
                addView(TextView(this@SessionActivity).apply {
                    text = "\u00B7  $label"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.SAGE)
                    setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
                })
            }
            addView(
                Ui.creamButton(this@SessionActivity, "Open Settings") {
                    dialog.dismiss()
                    AppPermissions.openAppSettingsSection(this@SessionActivity)
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@SessionActivity, 52)).apply {
                    topMargin = Ui.dp(this@SessionActivity, 18)
                }
            )
        }

        val frame = FrameLayout(this).apply {
            setPadding(Ui.dp(this@SessionActivity, 18), 0, Ui.dp(this@SessionActivity, 18), 0)
            addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
        permissionsDialog = dialog
    }

    override fun onDestroy() {
        permissionsDialog?.dismiss()
        permissionsDialog = null
        saveTemplateDialog?.dismiss()
        saveTemplateDialog = null
        cancelHoldToEnd()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(recapRunnable)
        super.onDestroy()
    }

    private fun buildSetupLandscape(scene: SessionSceneView): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 16))
        }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        left.addView(TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(
                Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Focus Session"
                    typeface = Ui.SERIF
                    textSize = 24f
                    setTextColor(Ui.TEXT)
                }),
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 8)
                })
                addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 10)
                })
                addView(
                    Ui.circleIconButton(
                        this@SessionActivity,
                        IconKind.CLOSE,
                        sizeDp = 36,
                        iconDp = 16,
                        bgColor = Color.parseColor("#3316180F"),
                        borderColor = Color.parseColor("#26F2F1E8"),
                        tintColor = Ui.TEXT
                    ) { finish() }
                )
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })

        val heroTv = TextView(this).apply {
            text = setupHeroDuration(customInputText)
            typeface = Ui.SERIF
            textSize = 50f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 4), 0, 0)
            Ui.noBreak(this)
        }
        left.addView(heroTv)
        left.addView(TextView(this).apply {
            text = "Protected apps stay locked until time ends"
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD3C4"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 2), 0, Ui.dp(this@SessionActivity, 8))
        })

        val chipsRow = WrapLayout(this, Ui.dp(this, 8), Ui.dp(this, 8))

        val customInput = EditText(this).apply {
            hint = "1 to 600 min"
            setHintTextColor(Color.parseColor("#9BA194"))
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            setText(customInputText)
            setSelection(text.length)
            visibility = if (showCustomInput) View.VISIBLE else View.GONE
            background = Ui.roundRect(
                Color.parseColor("#33141713"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#55C6D5B0"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 8), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    customInputText = s?.toString() ?: ""
                    if (showCustomInput) {
                        heroTv.text = setupHeroDuration(customInputText)
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        customInputView = customInput

        val presets = listOf(25, 50, 90, -1)
        val chipButtons = mutableListOf<Pair<Int, TextView>>()
        fun refreshChips() {
            chipButtons.forEach { (v, tv) ->
                val active = if (v == -1) showCustomInput else (!showCustomInput && chosenMinutes == v)
                tv.background = Ui.roundRect(
                    if (active) Ui.CREAM else Color.parseColor("#33141713"),
                    Ui.dpf(this, 22f),
                    if (active) Ui.CREAM else Color.parseColor("#44F2F1E8"),
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.INK else Ui.TEXT)
            }
            customInput.visibility = if (showCustomInput) View.VISIBLE else View.GONE
        }

        for (m in presets) {
            val tv = TextView(this).apply {
                text = if (m == -1) "Custom" else Ui.formatDuration(m)
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@SessionActivity, 15), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 15), Ui.dp(this@SessionActivity, 7))
                isClickable = true
                Ui.noBreak(this)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        showCustomInput = true
                        heroTv.text = setupHeroDuration(customInput.text.toString())
                    } else {
                        showCustomInput = false
                        chosenMinutes = m
                        heroTv.text = Ui.formatDuration(m)
                    }
                    refreshChips()
                }
            }
            chipButtons.add(m to tv)
            chipsRow.addView(tv)
        }
        refreshChips()

        left.addView(chipsRow)
        left.addView(customInput, LinearLayout.LayoutParams(Ui.dp(this, 170), Ui.dp(this, 40)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@SessionActivity, 6)
        })
        buildExactAlarmNotice()?.let { notice -> left.addView(notice) }
        left.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        val taskInput = buildTaskInput(compact = true)
        taskInputView = taskInput
        right.addView(taskInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@SessionActivity, 8)
        })
        right.addView(
            buildTemplatesBar(scene, compact = true) { tpl ->
                val targetStyle = SessionSceneStyle.values().firstOrNull { it.key == tpl.sceneStyle }
                if (targetStyle != null) scene.setStyle(targetStyle)
                val safeSound = if (tpl.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(this).isBlank()) {
                    SessionSound.OFF
                } else tpl.soundKey
                Prefs.setSessionSound(this, safeSound)
                chosenMinutes = tpl.minutes
                showCustomInput = false
                taskDraft = tpl.task
                renderSetup()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@SessionActivity, 10)
            }
        )
        right.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@SessionActivity, 10)
        })
        right.addView(Ui.creamButton(this, "Start Session", IconKind.PLAY) {
            startSessionFrom(customInput)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)))

        root.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        root.addView(right, LinearLayout.LayoutParams(Ui.dp(this, 240), LinearLayout.LayoutParams.MATCH_PARENT).apply {
            marginStart = Ui.dp(this@SessionActivity, 20)
        })
        return root
    }

    private fun buildActiveLandscape(scene: SessionSceneView): View {
        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 16))
        }

        val lenSub = Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
            text = "Regular \u00B7 ${Ui.formatDuration(totalMin)}"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Color.parseColor("#C2CABA"))
        })
        sessionLengthSubtitleRef = lenSub

        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 24f
                    setTextColor(Ui.TEXT)
                }))
                addView(lenSub)
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(LinearLayout(this@SessionActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 8)
                    })
                    addView(buildSoundChip(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 10)
                    })
                    addView(buildFocusButton(36, 16), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 36), Ui.dp(this@SessionActivity, 36)).apply {
                        marginEnd = Ui.dp(this@SessionActivity, 8)
                    })
                    addView(
                        Ui.circleIconButton(
                            this@SessionActivity,
                            IconKind.CLOSE,
                            sizeDp = 36,
                            iconDp = 16,
                            bgColor = Color.parseColor("#3816180F"),
                            borderColor = Color.parseColor("#26F2F1E8"),
                            tintColor = Ui.TEXT
                        ) { finish() }
                    )
                })
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(header)

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 78f
            setTextColor(Ui.TEXT)
            gravity = Gravity.START
            Ui.noBreak(this)
        }
        subtitleTv = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(Color.parseColor("#D1D8CA"))
            gravity = Gravity.START
            setPadding(0, Ui.dp(this@SessionActivity, 4), 0, Ui.dp(this@SessionActivity, 10))
            Ui.noBreak(this)
        }

        topSpacerLp = null
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(countdownTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(subtitleTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val track = buildTrack()
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 3)))
        chromeViews.add(track)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildAppsPill())
            addView(View(this@SessionActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildHoldToEndButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 164), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
            addView(buildAddFiveButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
        root.addView(bottomRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(bottomRow)

        root.post {
            scene.setBottomInset((root.height - bottomRow.top).toFloat().coerceAtLeast(0f))
        }

        return root
    }

    private fun buildSoundChip(): TextView {
        return Ui.noBreak(TextView(this).apply {
            text = SessionSound.label(this@SessionActivity, Prefs.sessionSound(this@SessionActivity))
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(Color.parseColor("#D6DCCD"))
            gravity = Gravity.CENTER
            background = Ui.roundRect(
                Color.parseColor("#C416180F"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#26F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                val hasCustom = Prefs.soundCustomUri(this@SessionActivity).isNotBlank()
                val next = SessionSound.next(Prefs.sessionSound(this@SessionActivity), hasCustom)
                Prefs.setSessionSound(this@SessionActivity, next)
                text = SessionSound.label(this@SessionActivity, next)
            }
        })
    }

    private val breakTick = object : Runnable {
        override fun run() {
            val view = breakOverlay ?: return
            val left = Prefs.breakLeftMs(this@SessionActivity)
            if (left <= 0L) {
                SessionEndDispatch.alertBreakIfDue(this@SessionActivity)
                breakFinishedUiShown = true
                view.showFinished()
                return
            }
            view.setLeft(left)
            handler.postDelayed(this, left.coerceIn(50L, 1000L))
        }
    }

    private fun completeSessionAndBreak(alert: Boolean) {
        handler.removeCallbacks(tick)
        cancelHoldToEnd()
        DndSync.restoreIfNeeded(this)
        val endedAt = Prefs.getSessionEnd(this)
        if (alert) {
            SessionEndDispatch.alertIfDue(this)
        } else {
            if (endedAt > 0L) Prefs.markSessionEndAlerted(this, endedAt)
        }
        SessionAlarm.cancel(this)
        val plan = Prefs.completeSessionPendingBreak(this) ?: Prefs.pendingBreakPlan(this)
        if (plan == null) {
            renderSetup()
            return
        }
        showSessionDonePrompt()
    }

    private fun showSessionDonePrompt() {
        val plan = Prefs.pendingBreakPlan(this)
        if (plan == null) {
            renderSetup()
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(false)
        sceneView?.stopAnimating()
        sceneView = null
        breakOverlay = null
        breakFinishedUiShown = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        topSpacerLp = null
        customInputView = null
        taskInputView = null
        exitFocusMode()
        donePromptVisible = true
        var handled = false
        val sessionTask = Prefs.pendingBreakTask(this)
        val initialDone = Prefs.isPendingBreakTaskDone(this)
        val host = FrameLayout(this)
        host.background = SessionBackdropDrawable()
        val view = SessionDoneView(
            this,
            plan.minutes,
            plan.isLong,
            onStartBreak = {
                if (handled) return@SessionDoneView
                handled = true
                Prefs.clearPendingBreak(this)
                val breakEnd = Prefs.startBreak(this, plan.minutes, plan.isLong)
                SessionAlarm.scheduleBreak(this, breakEnd)
                GatekeeperService.instance?.ensureTickerRunning()
                showBreakScreen()
            },
            onSkip = {
                if (handled) return@SessionDoneView
                handled = true
                Prefs.clearPendingBreak(this)
                taskDraft = Prefs.continueTask(this)
                renderSetup()
            },
            sessionTask = sessionTask,
            initialTaskDone = initialDone,
            onTaskDoneChange = { done ->
                Prefs.setPendingBreakTaskDone(this, done)
            }
        )
        host.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(host)
    }

    private fun showBreakScreen() {
        if (!Prefs.isBreakActive(this)) {
            finishBreak()
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        cancelHoldToEnd()
        keepScreenOn(false)
        DndSync.restoreIfNeeded(this)
        donePromptVisible = false
        breakFinishedUiShown = false
        countdownTv = null
        subtitleTv = null
        sessionLengthSubtitleRef = null
        pauseIconRef = null
        barFill = null
        topSpacerLp = null
        customInputView = null
        taskInputView = null
        exitFocusMode()
        sceneView?.stopAnimating()
        sceneView = null
        val host = FrameLayout(this)
        host.background = SessionBackdropDrawable()
        val nextMins = Prefs.lastSessionMinutes(this)
        val view = BreakView(
            this,
            Prefs.breakMinutes(this).coerceAtLeast(1),
            Prefs.isLongBreak(this),
            onSkip = { finishBreak() },
            nextSessionMinutes = nextMins,
            onStartNext = {
                handler.removeCallbacks(breakTick)
                SessionAlarm.cancelBreak(this)
                SessionEndNotifier.cancelBreakEnd(this)
                Prefs.endBreak(this)
                breakOverlay = null
                breakFinishedUiShown = false
                startSessionMinutes(Prefs.lastSessionMinutes(this), Prefs.continueTask(this))
            }
        )
        host.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        breakOverlay = view
        setContentView(host)
        view.setLeft(Prefs.breakLeftMs(this))
        handler.post(breakTick)
    }

    private fun finishBreak() {
        handler.removeCallbacks(breakTick)
        SessionAlarm.cancelBreak(this)
        SessionEndNotifier.cancelBreakEnd(this)
        Prefs.endBreak(this)
        breakOverlay?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
        breakOverlay = null
        breakFinishedUiShown = false
        taskDraft = Prefs.continueTask(this)
        renderSetup()
    }

    private fun keepScreenOn(on: Boolean) {
        try {
            if (on) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateActiveDisplay(leftMs: Long, active: Boolean) {
        countdownTv?.text = Ui.formatClock(leftMs)
        subtitleTv?.text = if (active) "left \u00B7 ends ${Ui.formatEndTime(leftMs)}" else "Session paused"

        val totalMs = Prefs.getSessionMinutes(this).coerceAtLeast(1) * 60_000L
        val frac = ((totalMs - leftMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        sceneView?.setProgress(frac)
        sceneView?.setPaused(Prefs.isSessionPaused(this))
        barFill?.let { view ->
            val lp = view.layoutParams
            lp.width = (barTotalWidthPx * frac).toInt().coerceAtLeast(Ui.dp(this, 4))
            view.layoutParams = lp
        }
    }

    private fun askNotificationPermissionIfNeeded(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val EXTRA_START_MINUTES = "extra_start_minutes"
        const val EXTRA_START_TASK = "extra_start_task"
        private const val HOLD_TO_END_MS = 5_000L
        private const val REQ_NOTIFICATIONS = 4201
        private const val STATE_MINUTES = "session_chosen_minutes"
        private const val STATE_CUSTOM = "session_custom_open"
        private const val STATE_CUSTOM_TEXT = "session_custom_text"
        private const val STATE_TASK_DRAFT = "session_task_draft"
        private const val STATE_FOCUS = "session_focus_mode"
    }

    /** البيل بقى شريحة في صف الأدوات فوق، بنفس شكل شرائح الستايل والصوت. */
    private fun buildAppsPill(): LinearLayout {
        val blocked = Prefs.getBlockedPackages(this).toList()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                Color.parseColor("#C416180F"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#26F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 10), Ui.dp(this@SessionActivity, 6), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 6))
            blocked.take(2).forEachIndexed { idx, pkg ->
                val iv = ImageView(this@SessionActivity).apply {
                    setImageDrawable(Ui.safeAppIcon(this@SessionActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(iv, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 16)).apply {
                    if (idx > 0) marginStart = Ui.dp(this@SessionActivity, -3)
                })
            }
            addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                text = when {
                    blocked.isEmpty() -> "No apps selected"
                    blocked.size == 1 -> "1 app selected"
                    else -> "${blocked.size} apps selected"
                }
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                letterSpacing = 0.04f
                setTextColor(Color.parseColor("#D6DCCD"))
                setPadding(Ui.dp(this@SessionActivity, 6), 0, 0, 0)
            }))
        }
    }
}
