package com.alsayed.gatekeeper

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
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
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class SessionActivity : Activity() {

    private var chosenMinutes = 25
    private var showCustomInput = false
    private var customInputText = ""
    private var customInputView: EditText? = null
    private val handler = Handler(Looper.getMainLooper())

    private var countdownTv: TextView? = null
    private var subtitleTv: TextView? = null
    private var barFill: View? = null
    private var barTotalWidthPx = 0
    private var breakOverlay: BreakView? = null
    private var sceneView: SessionSceneView? = null
    private var topSpacerLp: LinearLayout.LayoutParams? = null
    private var exactAlarmNoticeShown = false
    private var permissionsDialog: Dialog? = null
    private var pendingPermissionsRecap = false

    /** عناصر الشاشة اللي وضع التركيز بيخفيها (كل حاجة ما عدا العدّاد والرسمة). */
    private val chromeViews = mutableListOf<View>()
    private var focusMode = false
    private var contentRoot: View? = null
    private var donePromptVisible = false

    private val recapRunnable = Runnable { maybeShowPermissionsRecap() }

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
        if (savedInstanceState != null) {
            val savedMinutes = savedInstanceState.getInt(STATE_MINUTES, chosenMinutes)
            if (savedMinutes in 1..600) chosenMinutes = savedMinutes
            showCustomInput = savedInstanceState.getBoolean(STATE_CUSTOM, showCustomInput)
            customInputText = savedInstanceState.getString(STATE_CUSTOM_TEXT, customInputText) ?: ""
            focusMode = savedInstanceState.getBoolean(STATE_FOCUS, focusMode)
        }
        Ui.applyDarkWindow(this, Color.parseColor("#131C16"))
        if (savedInstanceState == null && handleStartIntent(intent)) {
            return
        }
        val endedAt = Prefs.getSessionEnd(this)
        when {
            Prefs.pendingBreakPlan(this) != null -> showSessionDonePrompt()
            endedAt in 1L..System.currentTimeMillis() -> completeSessionAndBreak(alert = true)
            Prefs.isBreakActive(this) -> showBreakScreen()
            Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) -> renderActive()
            else -> renderSetup()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        captureCustomInput()
        outState.putInt(STATE_MINUTES, chosenMinutes)
        outState.putBoolean(STATE_CUSTOM, showCustomInput)
        outState.putString(STATE_CUSTOM_TEXT, customInputText)
        outState.putBoolean(STATE_FOCUS, focusMode)
    }

    /** الدوس على إشعار نهاية الجلسة بيرجّع الشاشة للحالة الحقيقية: استراحة معلّقة أو جلسة. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleStartIntent(intent)) return
        refreshScreen()
    }

    /** بيبدأ جلسة قادمة من تاب Focus جوه SessionActivity عشان إذن الإشعارات ودليل الأذونات يشتغلوا من مكان واحد. */
    private fun handleStartIntent(intent: Intent?): Boolean {
        if (intent == null || !intent.hasExtra(EXTRA_START_MINUTES)) return false
        val minutes = intent.getIntExtra(EXTRA_START_MINUTES, 0)
        intent.removeExtra(EXTRA_START_MINUTES)
        if (minutes !in 1..600) return false
        if (Prefs.pendingBreakPlan(this) != null ||
            Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis() ||
            Prefs.isBreakActive(this) ||
            Prefs.isSessionActive(this) ||
            Prefs.isSessionPaused(this)
        ) {
            return false
        }
        startSessionMinutes(minutes)
        return true
    }

    private fun refreshScreen() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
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
            breakOverlay != null -> finishBreak()
            donePromptVisible -> renderSetup()
            Prefs.isSessionActive(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    sceneView?.startAnimating()
                    sceneView?.setPaused(false)
                    SessionSound.start(this, Prefs.sessionSound(this))
                    handler.post(tick)
                }
            }
            Prefs.isSessionPaused(this) -> {
                if (countdownTv == null) {
                    renderActive()
                } else {
                    sceneView?.startAnimating()
                    sceneView?.setPaused(true)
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
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(recapRunnable)
        SessionSound.stop()
        sceneView?.stopAnimating()
        super.onPause()
    }

    private fun captureCustomInput() {
        customInputView?.let { customInputText = it.text.toString() }
    }

    private fun setupHeroDuration(rawCustom: String): String {
        val parsed = if (showCustomInput) rawCustom.trim().toIntOrNull() else null
        return Ui.formatDuration(if (parsed != null && parsed in 1..600) parsed else chosenMinutes)
    }

    private fun renderSetup() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        captureCustomInput()
        SessionSound.stop()
        keepScreenOn(false)
        breakOverlay = null
        donePromptVisible = false
        countdownTv = null
        subtitleTv = null
        barFill = null
        topSpacerLp = null
        exitFocusMode()
        val scene = SessionSceneView(this)
        val root = if (isLandscape()) buildSetupLandscape(scene) else buildSetupPortrait(scene)
        // شاشة الإعداد فيها خانة الدقايق المخصصة، فالكيبورد بياخد بادينج تحت للكونتينر ده.
        presentScene(root, scene, padForIme = true)
    }

    private fun buildSetupPortrait(scene: SessionSceneView): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 28))
        }

        // العنوان بياخد حقه الأول؛ لو الشيبسين وزرار الإغلاق مش كفاية معاه في سطر،
        // بينزلوا سطر لوحدهم بدل ما يعصروه ويكسّروا كلمة "Focus Session".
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
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 24))
        })

        // صف أطوال الجلسة بيلفّ سطر تاني لو المكان ضاق، فـ"Custom" بيفضل على سطر واحد.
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
            topMargin = Ui.dp(this@SessionActivity, 14)
        })
        buildExactAlarmNotice()?.let { notice ->
            root.addView(notice, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 18)
        })
        root.addView(Ui.creamButton(this, "Start Session", IconKind.PLAY) {
            startSessionFrom(customInput)
        })

        return root
    }

    private fun renderActive() {
        barTotalWidthPx = Ui.dp(this, 168)
        customInputView = null
        keepScreenOn(true)
        breakOverlay = null
        donePromptVisible = false
        chromeViews.clear()
        val scene = SessionSceneView(this)
        val root = if (isLandscape()) buildActiveLandscape(scene) else buildActivePortrait(scene)
        presentScene(root, scene)
        if (focusMode) applyFocusMode(true)
        if (Prefs.isSessionActive(this)) SessionSound.start(this, Prefs.sessionSound(this))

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
        // كلمة "Session" مبتتكسرش: عنوانها بياخد عرضه الأول، والشيبسين وزرارين صغيرين
        // بينزلوا سطر تحت لو مش لاقيين مكان جنبه.
        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 29f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Regular \u00B7 ${Ui.formatDuration(totalMin)}"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#C2CABA"))
                }))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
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
        val pill = buildAppsPill()
        val controls = buildSessionControls()

        root.addView(countdownTv)
        root.addView(subtitleTv)
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 3)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 18)
        })

        root.addView(controls)
        chromeViews.add(track)
        chromeViews.add(pill)
        chromeViews.add(controls)

        return root
    }

    /** زرار التوقف/الكمل، نفس الشكل في الوضعين. */
    private fun buildPauseButton(): FrameLayout {
        val pauseIcon = VectorIconView(
            this,
            if (Prefs.isSessionPaused(this)) IconKind.PLAY else IconKind.PAUSE,
            Ui.TEXT,
            filled = true
        )
        val pauseBtn = FrameLayout(this).apply {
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
                            SessionSound.start(this@SessionActivity, Prefs.sessionSound(this@SessionActivity))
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
                            SessionSound.pause()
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
        return pauseBtn
    }

    /** زرار الإنهاء البدري، نفس الشكل في الوضعين. */
    private fun buildEndEarlyButton(): TextView {
        val endEarlyBtn = Ui.singleLineEllipsize(TextView(this).apply {
            text = "End early"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(
                Color.parseColor("#DA161D17"),
                Ui.dpf(this@SessionActivity, 26f),
                Color.parseColor("#33F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                if (Prefs.getSessionEnd(this@SessionActivity) in 1L..System.currentTimeMillis()) {
                    completeSessionAndBreak(alert = true)
                    return@setOnClickListener
                }
                if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                    refreshScreen()
                    return@setOnClickListener
                }
                isEnabled = false
                val total = Prefs.getSessionMinutes(this@SessionActivity).coerceAtLeast(1)
                val left = if (Prefs.isSessionPaused(this@SessionActivity)) {
                    Prefs.pausedLeftMs(this@SessionActivity)
                } else {
                    Prefs.sessionLeftMs(this@SessionActivity)
                }
                val totalMs = total * 60_000L
                val elapsed = ((totalMs - left).coerceAtLeast(0L) / 60_000L).toInt()
                Prefs.setPendingMinutes(this@SessionActivity, elapsed)
                SessionAlarm.cancel(this@SessionActivity)
                SessionSound.stop()
                Prefs.endSession(this@SessionActivity)
                Prefs.settleSession(this@SessionActivity)
                val back = Intent(this@SessionActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(back)
                finish()
            }
        })

        return endEarlyBtn
    }

    /** صف التحكم في الوضع الرأسي: وقفة + إنهاء بدري. */
    private fun buildSessionControls(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 12)
            })
            addView(buildEndEarlyButton(), LinearLayout.LayoutParams(0, Ui.dp(this@SessionActivity, 52), 1f))
        }
    }

    // ---------- خلفية الجلسة المتحركة ----------

    /** بتتحط شاشة الجلسة فوق الخلفية المتحركة، والخلفية بتفضل ورا كل حاجة. */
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

    // ---------- وضع التركيز: يخفي كل حاجة ما عدا العدّاد والرسمة ----------

    /** زرار صغير في الهيدر: بيخفي الشريط والأزرار كلها، والعدّاد والرسمة بيفضلوا شغالين. */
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

    /**
     * بيخفي عناصر الشاشة (العنوان، الشيبسين، الإغلاق، شريط التقدّم، شريحة التطبيقات،
     * التوقف والإنهاء البدري) وبيسيب العدّاد والرسمة بس. أي لمسة على الشاشة بترجّعهم.
     */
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

    /** خروج من وضع التركيز من غير لمس (شاشة استراحة أو إعداد جديدة بتبدأ بـchrome ظاهر). */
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

    /** مساحة فوق العدّاد: في سلك أعلى شوية عشان الموج، وفي التانيين التلت العلوي. */
    private fun topSpaceWeight(style: SessionSceneStyle): Float = when (style) {
        SessionSceneStyle.SILK -> 0.36f
        else -> 0.30f
    }

    /** شريحة صغيرة بتقول اسم الخلفية الحالية، والضغط عليها بينقّل للتانية. */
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

    // ---------- الوضع الأفقي ----------

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** شريط التقدّم، مشترك بين الوضعين. */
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

    /**
     * سطر هادي وقت الإعداد لما إذن المنبّهات الدقيقة يكون مقفول: تنبيه نهاية الجلسة
     * ممكن ميصحيش موبايل نايم. الضغط عليه بيفتح الإعداد، ومفيش أي طلب متكرر.
     */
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
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                    )
                } catch (_: Throwable) {
                    try {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    /** بيبدأ الجلسة من الطول اللي في الشاشة، في الوضعين. */
    private fun startSessionFrom(input: EditText) {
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
        startSessionMinutes(minutes)
    }

    private fun startSessionMinutes(minutes: Int) {
        val askedRuntime = askNotificationPermissionIfNeeded()
        Prefs.clearPendingBreak(this)
        SessionAlarm.schedule(this, Prefs.startSession(this, minutes))
        renderActive()
        // دليل الأذونات: بعد ما الجلسة تبدأ، مرة واحدة بس في عمر التثبيت، ومش بيمنع البدء.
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

    /**
     * دليل الأذونات اللي المستخدم مش لاقي ليها سويتش: بيظهر مرة واحدة بس في عمر
     * التثبيت لو الإشعارات أو المنبّهات الدقيقة ناقصة، وبيودّي على قسم الأذونات
     * في شاشة إعدادات التطبيق. مش بيمنع بدء الجلسة ولا بيوقف حاجة شغالة.
     */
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
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        handler.removeCallbacks(recapRunnable)
        super.onDestroy()
    }

    /** شاشة إعداد الجلسة في الوضع الأفقي: الطول والشيبس على الشمال، والبدء على اليمين. */
    private fun buildSetupLandscape(scene: SessionSceneView): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 16))
        }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // نفس قاعدة الوضع الرأسي: العنوان الأول، والكنترولات تنزل سطر لو المكان ضاق.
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
            textSize = 52f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, 0)
            Ui.noBreak(this)
        }
        left.addView(heroTv)
        left.addView(TextView(this).apply {
            text = "Protected apps stay locked until time ends"
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Color.parseColor("#CBD3C4"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 2), 0, Ui.dp(this@SessionActivity, 10))
        })

        // صف أطوال الجلسة بيلفّ سطر تاني لو المكان ضاق، فـ"Custom" بيفضل على سطر واحد.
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
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 10), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 10))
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
                setPadding(Ui.dp(this@SessionActivity, 15), Ui.dp(this@SessionActivity, 8), Ui.dp(this@SessionActivity, 15), Ui.dp(this@SessionActivity, 8))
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
        left.addView(customInput, LinearLayout.LayoutParams(Ui.dp(this, 170), Ui.dp(this, 42)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@SessionActivity, 8)
        })
        buildExactAlarmNotice()?.let { notice -> left.addView(notice) }
        left.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        right.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@SessionActivity, 12)
        })
        right.addView(Ui.creamButton(this, "Start Session", IconKind.PLAY) {
            startSessionFrom(customInput)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)))

        root.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        root.addView(right, LinearLayout.LayoutParams(Ui.dp(this, 230), LinearLayout.LayoutParams.MATCH_PARENT).apply {
            marginStart = Ui.dp(this@SessionActivity, 20)
        })
        return root
    }

    /**
     * شاشة الجلسة في الوضع الأفقي: العنوان والشيبسين فوق، العدّاد في وسط المساحة الفاضلة،
     * وتحتهم صف واحد فيه التطبيقات المقفولة مع أزرار التوقف والإنهاء.
     */
    private fun buildActiveLandscape(scene: SessionSceneView): View {
        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 28), Ui.dp(this@SessionActivity, 16))
        }

        // فوق: عنوان الجلسة على الشمال، والشيبسين وزرار الإغلاق على اليمين.
        val header = TitleHeaderRow(this, Ui.dp(this, 10), Ui.dp(this, 8)).apply {
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 24f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(this@SessionActivity).apply {
                    text = "Regular \u00B7 ${Ui.formatDuration(totalMin)}"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(Color.parseColor("#C2CABA"))
                }))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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

        // العدّاد على الشمال (بعيد عن نص الشاشة) وكبير، والوصف وشريط التقدّم تحته على نفس الحيطة.
        topSpacerLp = null
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(countdownTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(subtitleTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val track = buildTrack()
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 3)))
        chromeViews.add(track)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        // تحت: صف واحد، التطبيقات المقفولة على أول الصف من الشمال، والتوقف والإنهاء البدري مع بعض على اليمين.
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(buildAppsPill())
            addView(View(this@SessionActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(buildPauseButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 12)
            })
            addView(buildEndEarlyButton(), LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 150), Ui.dp(this@SessionActivity, 52)).apply {
                marginStart = Ui.dp(this@SessionActivity, 10)
            })
        }
        root.addView(bottomRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        chromeViews.add(bottomRow)

        return root
    }

    /** شريحة صوت الخلفية: Off ← Rain ← Morning، بنفس شكل شريحة الستايل. */
    private fun buildSoundChip(): TextView {
        return Ui.noBreak(TextView(this).apply {
            text = SessionSound.label(Prefs.sessionSound(this@SessionActivity))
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
                val next = SessionSound.next(Prefs.sessionSound(this@SessionActivity))
                Prefs.setSessionSound(this@SessionActivity, next)
                text = SessionSound.label(next)
                if (Prefs.isSessionActive(this@SessionActivity)) {
                    SessionSound.start(this@SessionActivity, next)
                } else {
                    SessionSound.stop()
                }
            }
        })
    }

    // ---------- الاستراحة اللي بعد الجلسة ----------

    private val breakTick = object : Runnable {
        override fun run() {
            val view = breakOverlay ?: return
            val left = Prefs.breakLeftMs(this@SessionActivity)
            if (left <= 0L) {
                finishBreak()
                return
            }
            view.setLeft(left)
            handler.postDelayed(this, left.coerceIn(50L, 1000L))
        }
    }

    /**
     * الجلسة خلصت لآخرها: تنبيه، تسجيل الجلسة، وبعدها شاشة "خلصت الجلسة" اللي بتسأل
     * المستخدم يبدأ الاستراحة ولا يتخطاها. الاستراحة نفسها مبقتش بتبدأ لوحدها من 2.9.
     */
    private fun completeSessionAndBreak(alert: Boolean) {
        handler.removeCallbacks(tick)
        SessionSound.stop()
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

    /** شاشة صغيرة بعد الجلسة: "خلصت الجلسة" + طول الاستراحة + زرار يبدأها وزرار يتخطاها. */
    private fun showSessionDonePrompt() {
        val plan = Prefs.pendingBreakPlan(this)
        if (plan == null) {
            renderSetup()
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        keepScreenOn(false)
        SessionSound.stop()
        sceneView?.stopAnimating()
        sceneView = null
        breakOverlay = null
        countdownTv = null
        subtitleTv = null
        barFill = null
        topSpacerLp = null
        customInputView = null
        exitFocusMode()
        donePromptVisible = true
        var handled = false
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
                Prefs.startBreak(this, plan.minutes, plan.isLong)
                showBreakScreen()
            },
            onSkip = {
                if (handled) return@SessionDoneView
                handled = true
                Prefs.clearPendingBreak(this)
                renderSetup()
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

    /** شاشة الاستراحة بتتحط فوق شاشة الجلسة، والعدّاد بيمشي عليها لوحده. */
    private fun showBreakScreen() {
        if (!Prefs.isBreakActive(this)) {
            finishBreak()
            return
        }
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        keepScreenOn(false)
        donePromptVisible = false
        countdownTv = null
        subtitleTv = null
        barFill = null
        topSpacerLp = null
        customInputView = null
        exitFocusMode()
        // الخلفية المتحركة مش بتفضل شغالة ورا شاشة الاستراحة.
        SessionSound.stop()
        sceneView?.stopAnimating()
        sceneView = null
        val host = FrameLayout(this)
        host.background = SessionBackdropDrawable()
        val view = BreakView(
            this,
            Prefs.breakMinutes(this).coerceAtLeast(1),
            Prefs.isLongBreak(this)
        ) { finishBreak() }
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

    /** تخطي الاستراحة أو خلوصها: الشاشة بتتشال والجلسة بترجع لإعداد جلسة جديدة. */
    private fun finishBreak() {
        handler.removeCallbacks(breakTick)
        SessionAlarm.cancel(this)
        Prefs.endBreak(this)
        breakOverlay?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
        breakOverlay = null
        renderSetup()
    }

    /** الشاشة بتفضل صاحية طول الجلسة (شغالة أو متوقفة)، وبتترجع عادي وقت الاستراحة. */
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

    /** طلب إذن الإشعارات وقت بدء الجلسة، مرة واحدة، ومن غير ما يمنع بدء الجلسة. بيرجّع هل طلب فعلًا. */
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
        private const val REQ_NOTIFICATIONS = 4201
        private const val STATE_MINUTES = "session_chosen_minutes"
        private const val STATE_CUSTOM = "session_custom_open"
        private const val STATE_CUSTOM_TEXT = "session_custom_text"
        private const val STATE_FOCUS = "session_focus_mode"
    }

    private fun buildAppsPill(): LinearLayout {
        val blocked = Prefs.getBlockedPackages(this).toList()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                Color.parseColor("#B816180F"),
                Ui.dpf(this@SessionActivity, 22f),
                Color.parseColor("#18F2F1E8"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 7))
            blocked.take(3).forEachIndexed { idx, pkg ->
                val iv = ImageView(this@SessionActivity).apply {
                    setImageDrawable(Ui.safeAppIcon(this@SessionActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(iv, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 19), Ui.dp(this@SessionActivity, 19)).apply {
                    if (idx > 0) marginStart = Ui.dp(this@SessionActivity, -4)
                })
            }
            addView(Ui.noBreak(TextView(this@SessionActivity).apply {
                text = if (blocked.isEmpty()) "No apps selected" else "${blocked.size} apps selected"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@SessionActivity, 8), 0, 0, 0)
            }))
        }
    }
}
