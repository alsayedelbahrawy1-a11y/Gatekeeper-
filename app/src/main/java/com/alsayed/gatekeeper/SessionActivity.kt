package com.alsayed.gatekeeper

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    private val handler = Handler(Looper.getMainLooper())

    private var countdownTv: TextView? = null
    private var subtitleTv: TextView? = null
    private var barFill: View? = null
    private var barTotalWidthPx = 0
    private var breakOverlay: BreakView? = null
    private var sceneView: SessionSceneView? = null
    private var topSpacerLp: LinearLayout.LayoutParams? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                if (Prefs.isBreakActive(this@SessionActivity)) showBreakScreen() else renderSetup()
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
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this, Color.parseColor("#131C16"))
        val endedAt = Prefs.getSessionEnd(this)
        when {
            endedAt in 1L until System.currentTimeMillis() -> completeSessionAndBreak(alert = false)
            Prefs.isBreakActive(this) -> showBreakScreen()
            Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) -> renderActive()
            else -> renderSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        when {
            breakOverlay != null -> {
                sceneView?.stopAnimating()
                handler.post(breakTick)
            }
            else -> {
                sceneView?.startAnimating()
                sceneView?.setPaused(Prefs.isSessionPaused(this))
                if (Prefs.isSessionActive(this)) handler.post(tick)
            }
        }
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        sceneView?.stopAnimating()
        super.onPause()
    }

    private fun renderSetup() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        keepScreenOn(false)
        breakOverlay = null
        val scene = SessionSceneView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 28))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@SessionActivity).apply {
                text = "Focus Session"
                typeface = Ui.SERIF
                textSize = 27f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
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
        }
        root.addView(topBar)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val heroTv = TextView(this).apply {
            text = Ui.formatDuration(chosenMinutes)
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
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

        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val customInput = EditText(this).apply {
            hint = "1 to 600 min"
            setHintTextColor(Color.parseColor("#9BA194"))
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            visibility = if (showCustomInput) View.VISIBLE else View.GONE
            background = Ui.roundRect(
                Color.parseColor("#33141713"),
                Ui.dpf(this@SessionActivity, 18f),
                Color.parseColor("#55C6D5B0"),
                Ui.dp(this@SessionActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12))
        }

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
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        showCustomInput = true
                    } else {
                        showCustomInput = false
                        chosenMinutes = m
                        heroTv.text = Ui.formatDuration(m)
                    }
                    refreshChips()
                }
            }
            chipButtons.add(m to tv)
            chipsRow.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@SessionActivity, 4)
                marginEnd = Ui.dp(this@SessionActivity, 4)
            })
        }
        refreshChips()

        root.addView(chipsRow)
        root.addView(customInput, LinearLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@SessionActivity, 14)
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 18)
        })
        root.addView(Ui.creamButton(this, "Start Session", IconKind.PLAY) {
            val minutes = if (showCustomInput) {
                val parsed = customInput.text.toString().trim().toIntOrNull()
                if (parsed == null || parsed !in 1..600) {
                    Toast.makeText(this, "Enter a number from 1 to 600", Toast.LENGTH_SHORT).show()
                    return@creamButton
                }
                parsed
            } else chosenMinutes
            askNotificationPermissionIfNeeded()
            Prefs.startSession(this, minutes)
            renderActive()
        })

        presentScene(root, scene)
    }

    private fun renderActive() {
        barTotalWidthPx = Ui.dp(this, 168)
        keepScreenOn(true)
        breakOverlay = null
        val scene = SessionSceneView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 30))
        }

        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@SessionActivity).apply {
                    text = "Session"
                    typeface = Ui.SERIF
                    textSize = 29f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@SessionActivity).apply {
                    text = "Regular \u00B7 ${Ui.formatDuration(totalMin)}"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#C2CABA"))
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(buildStyleChip(scene), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@SessionActivity, 10)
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

        val topSpace = LinearLayout.LayoutParams(1, 0, topSpaceWeight(scene.getStyle()))
        topSpacerLp = topSpace
        root.addView(View(this), topSpace)

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }
        subtitleTv = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(Color.parseColor("#D1D8CA"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 8), 0, Ui.dp(this@SessionActivity, 14))
        }

        val track = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#44F2F1E8"), Ui.dpf(this@SessionActivity, 2f))
        }
        barFill = View(this).apply {
            background = Ui.roundRect(Ui.CREAM, Ui.dpf(this@SessionActivity, 2f))
        }
        track.addView(barFill, FrameLayout.LayoutParams(0, Ui.dp(this, 3)))

        root.addView(countdownTv)
        root.addView(subtitleTv)
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 3)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 18)
        })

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
                if (Prefs.isSessionPaused(this@SessionActivity)) {
                    Prefs.resumeSession(this@SessionActivity)
                    pauseIcon.setState(IconKind.PAUSE, Ui.TEXT, true)
                    handler.removeCallbacks(tick)
                    handler.post(tick)
                } else {
                    Prefs.pauseSession(this@SessionActivity)
                    pauseIcon.setState(IconKind.PLAY, Ui.TEXT, true)
                    handler.removeCallbacks(tick)
                    updateActiveDisplay(Prefs.pausedLeftMs(this@SessionActivity), false)
                }
            }
        }

        val endEarlyBtn = TextView(this).apply {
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
                val total = Prefs.getSessionMinutes(this@SessionActivity).coerceAtLeast(1)
                val left = if (Prefs.isSessionPaused(this@SessionActivity)) {
                    Prefs.pausedLeftMs(this@SessionActivity)
                } else {
                    Prefs.sessionLeftMs(this@SessionActivity)
                }
                val elapsed = (total - (left / 60_000L).toInt()).coerceAtLeast(0)
                Prefs.setPendingMinutes(this@SessionActivity, elapsed)
                Prefs.endSession(this@SessionActivity)
                Prefs.settleSession(this@SessionActivity)
                val back = Intent(this@SessionActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(back)
                finish()
            }
        }

        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(pauseBtn, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 52), Ui.dp(this@SessionActivity, 52)).apply {
                marginEnd = Ui.dp(this@SessionActivity, 12)
            })
            addView(endEarlyBtn, LinearLayout.LayoutParams(0, Ui.dp(this@SessionActivity, 52), 1f))
        })

        presentScene(root, scene)

        val active = Prefs.isSessionActive(this)
        val initialLeft = if (active) Prefs.sessionLeftMs(this) else Prefs.pausedLeftMs(this)
        updateActiveDisplay(initialLeft, active)
        if (active) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    // ---------- خلفية الجلسة المتحركة ----------

    /** بتتحط شاشة الجلسة فوق الخلفية المتحركة، والخلفية بتفضل ورا كل حاجة. */
    private fun presentScene(content: View, scene: SessionSceneView) {
        sceneView = scene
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
        if (Prefs.isSessionPaused(this)) scene.setPaused(true)
    }

    /** مساحة فوق العدّاد: في سلك أعلى شوية عشان الموج، وفي التانيين التلت العلوي. */
    private fun topSpaceWeight(style: SessionSceneStyle): Float = when (style) {
        SessionSceneStyle.SILK -> 0.36f
        else -> 0.30f
    }

    /** شريحة صغيرة بتقول اسم الخلفية الحالية، والضغط عليها بينقّل للتانية. */
    private fun buildStyleChip(scene: SessionSceneView): TextView {
        return TextView(this).apply {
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
        }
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
            handler.postDelayed(this, 1000L)
        }
    }

    /** الجلسة خلصت لآخرها: تنبيه، تسجيل الجلسة، وبعدها شاشة الاستراحة. */
    private fun completeSessionAndBreak(alert: Boolean) {
        handler.removeCallbacks(tick)
        val endedAt = Prefs.getSessionEnd(this)
        val plan = Prefs.completeSession(this)
        if (plan == null) {
            renderSetup()
            return
        }
        // الخدمة كمان بتراقب آخر الجلسة، فبنسجّل التنبيه قبل ما نطلقه هنا عشان ميلعبش مرتين.
        val alreadyAlerted = endedAt > 0L && Prefs.alertedSessionEnd(this) == endedAt
        Prefs.markSessionEndAlerted(this, endedAt)
        if (alert && !alreadyAlerted) {
            SessionEndAlert.fire(this)
            SessionEndNotifier.post(this, plan.minutes, plan.isLong)
            val label = if (plan.isLong) "Long break" else "Break"
            Toast.makeText(this, "Session complete \u00B7 $label ${plan.minutes} min", Toast.LENGTH_LONG).show()
        }
        showBreakScreen()
    }

    /** شاشة الاستراحة بتتحط فوق شاشة الجلسة، والعدّاد بيمشي عليها لوحده. */
    private fun showBreakScreen() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(breakTick)
        keepScreenOn(false)
        // الخلفية المتحركة مش بتفضل شغالة ورا شاشة الاستراحة.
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

    /** طلب إذن الإشعارات وقت بدء الجلسة، مرة واحدة، ومن غير ما يمنع بدء الجلسة. */
    private fun askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        try {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val REQ_NOTIFICATIONS = 4201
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
            addView(TextView(this@SessionActivity).apply {
                text = if (blocked.isEmpty()) "No apps selected" else "${blocked.size} apps selected"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@SessionActivity, 8), 0, 0, 0)
            })
        }
    }
}
