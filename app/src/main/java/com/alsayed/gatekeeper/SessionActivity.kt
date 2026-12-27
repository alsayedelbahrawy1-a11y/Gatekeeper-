package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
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

    private val tick = object : Runnable {
        override fun run() {
            if (!Prefs.isSessionActive(this@SessionActivity) && !Prefs.isSessionPaused(this@SessionActivity)) {
                renderSetup()
                return
            }
            val active = Prefs.isSessionActive(this@SessionActivity)
            val leftMs = if (active) Prefs.sessionLeftMs(this@SessionActivity) else Prefs.pausedLeftMs(this@SessionActivity)

            if (active && leftMs <= 0L) {
                Prefs.endSession(this@SessionActivity)
                Prefs.settleSession(this@SessionActivity)
                Toast.makeText(this@SessionActivity, "أحسنت! خلصت جلسة التركيز", Toast.LENGTH_LONG).show()
                finish()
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
        Ui.applyDarkWindow(this, Color.parseColor("#131C16"), Color.parseColor("#0F1714"))
        if (Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)) {
            renderActive()
        } else {
            renderSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.isSessionActive(this)) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun renderSetup() {
        handler.removeCallbacks(tick)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = SessionBackdropDrawable()
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 28))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@SessionActivity).apply {
                text = "جلسة تركيز"
                typeface = Ui.SERIF
                textSize = 26f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@SessionActivity).apply {
                text = "×"
                typeface = Ui.SANS_MEDIUM
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Ui.TEXT)
                background = Ui.roundRect(Color.parseColor("#33FFFFFF"), Ui.dpf(this@SessionActivity, 20f))
                isClickable = true
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 40), Ui.dp(this@SessionActivity, 40)))
        }
        root.addView(topBar)

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val heroTv = TextView(this).apply {
            text = "${chosenMinutes}m"
            typeface = Ui.SERIF
            textSize = 62f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
        }
        root.addView(heroTv)
        root.addView(TextView(this).apply {
            text = "التطبيقات المقيدة هتفضل مقفولة بالكامل طول الجلسة"
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Color.parseColor("#CBD3C4"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 24))
        })

        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val customInput = EditText(this).apply {
            hint = "من 1 لـ 600 دقيقة"
            setHintTextColor(Color.parseColor("#9BA194"))
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            visibility = if (showCustomInput) View.VISIBLE else View.GONE
            background = Ui.roundRect(Color.parseColor("#33141713"), Ui.dpf(this@SessionActivity, 18f), Color.parseColor("#55C6D5B0"), Ui.dp(this@SessionActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12))
        }

        val presets = listOf(25, 50, 90)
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
                text = "${m}m"
                typeface = Ui.SANS_MEDIUM
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 10), Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 10))
                isClickable = true
                setOnClickListener {
                    showCustomInput = false
                    chosenMinutes = m
                    heroTv.text = "${m}m"
                    refreshChips()
                }
            }
            chipButtons.add(m to tv)
            chipsRow.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@SessionActivity, 4)
                marginEnd = Ui.dp(this@SessionActivity, 4)
            })
        }

        val customChip = TextView(this).apply {
            text = "مخصص"
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 10), Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 10))
            isClickable = true
            setOnClickListener {
                showCustomInput = true
                refreshChips()
            }
        }
        chipButtons.add(-1 to customChip)
        chipsRow.addView(customChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@SessionActivity, 4)
            marginEnd = Ui.dp(this@SessionActivity, 4)
        })
        refreshChips()

        root.addView(chipsRow)
        root.addView(
            customInput,
            LinearLayout.LayoutParams(Ui.dp(this, 200), Ui.dp(this, 48)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@SessionActivity, 14)
            }
        )

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 16)
        })

        root.addView(Ui.creamButton(this, "ابدأ الجلسة") {
            val minutes = if (showCustomInput) {
                val parsed = customInput.text.toString().trim().toIntOrNull()
                if (parsed == null || parsed !in 1..600) {
                    Toast.makeText(this, "اكتب رقم بين 1 و 600 دقيقة", Toast.LENGTH_SHORT).show()
                    return@creamButton
                }
                parsed
            } else {
                chosenMinutes
            }
            Prefs.startSession(this, minutes)
            renderActive()
        })

        setContentView(root)
    }

    private fun renderActive() {
        barTotalWidthPx = Ui.dp(this, 160)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = SessionBackdropDrawable()
            setPadding(Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 24), Ui.dp(this@SessionActivity, 22), Ui.dp(this@SessionActivity, 30))
        }

        val totalMin = Prefs.getSessionMinutes(this).coerceAtLeast(1)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@SessionActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@SessionActivity).apply {
                    text = "جلسة"
                    typeface = Ui.SERIF
                    textSize = 27f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@SessionActivity).apply {
                    text = "تركيز · $totalMin دقيقة"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#C2CABA"))
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(TextView(this@SessionActivity).apply {
                text = "×"
                typeface = Ui.SANS_MEDIUM
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Ui.TEXT)
                background = Ui.roundRect(Color.parseColor("#2A16180F"), Ui.dpf(this@SessionActivity, 20f))
                isClickable = true
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 40), Ui.dp(this@SessionActivity, 40)))
        }
        root.addView(topRow)

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        countdownTv = TextView(this).apply {
            typeface = Ui.SERIF
            textSize = 62f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
        }
        subtitleTv = TextView(this).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 13f
            setTextColor(Color.parseColor("#D1D8CA"))
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 14))
        }

        val track = FrameLayout(this).apply {
            background = Ui.roundRect(Color.parseColor("#44F2F1E8"), Ui.dpf(this@SessionActivity, 2f))
        }
        barFill = View(this).apply {
            background = Ui.roundRect(Ui.CREAM, Ui.dpf(this@SessionActivity, 2f))
        }
        track.addView(barFill, FrameLayout.LayoutParams(0, Ui.dp(this, 2)))

        root.addView(countdownTv)
        root.addView(subtitleTv)
        root.addView(track, LinearLayout.LayoutParams(barTotalWidthPx, Ui.dp(this, 2)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        root.addView(buildAppsPill(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = Ui.dp(this@SessionActivity, 18)
        })

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val pauseBtn = TextView(this).apply {
            text = if (Prefs.isSessionPaused(this@SessionActivity)) "▶" else "⏸"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Color.parseColor("#D91A221B"), Ui.dpf(this@SessionActivity, 26f), Color.parseColor("#33F2F1E8"), Ui.dp(this@SessionActivity, 1).coerceAtLeast(1))
            isClickable = true
        }
        pauseBtn.setOnClickListener {
            if (Prefs.isSessionPaused(this)) {
                Prefs.resumeSession(this)
                pauseBtn.text = "⏸"
                handler.removeCallbacks(tick)
                handler.post(tick)
            } else {
                Prefs.pauseSession(this)
                pauseBtn.text = "▶"
                handler.removeCallbacks(tick)
                updateActiveDisplay(Prefs.pausedLeftMs(this), false)
            }
        }

        val endEarlyBtn = TextView(this).apply {
            text = "إنهاء بدري"
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Color.parseColor("#D91A221B"), Ui.dpf(this@SessionActivity, 26f), Color.parseColor("#33F2F1E8"), Ui.dp(this@SessionActivity, 1).coerceAtLeast(1))
            isClickable = true
            setOnClickListener {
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

        controls.addView(pauseBtn, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)).apply {
            marginEnd = Ui.dp(this@SessionActivity, 12)
        })
        controls.addView(endEarlyBtn, LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f))
        root.addView(controls)

        setContentView(root)

        val active = Prefs.isSessionActive(this)
        val initialLeft = if (active) Prefs.sessionLeftMs(this) else Prefs.pausedLeftMs(this)
        updateActiveDisplay(initialLeft, active)
        if (active) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    private fun updateActiveDisplay(leftMs: Long, active: Boolean) {
        countdownTv?.text = Ui.formatClock(leftMs)
        subtitleTv?.text = if (active) {
            "فاضل · بتخلص ${Ui.formatEndTime(leftMs)}"
        } else {
            "الجلسة متوقفة مؤقتاً"
        }

        val totalMs = Prefs.getSessionMinutes(this).coerceAtLeast(1) * 60_000L
        val frac = ((totalMs - leftMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        barFill?.let { view ->
            val lp = view.layoutParams
            lp.width = (barTotalWidthPx * frac).toInt().coerceAtLeast(Ui.dp(this, 4))
            view.layoutParams = lp
        }
    }

    private fun buildAppsPill(): LinearLayout {
        val blocked = Prefs.getBlockedPackages(this).toList()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Color.parseColor("#B316180F"), Ui.dpf(this@SessionActivity, 20f))
            setPadding(Ui.dp(this@SessionActivity, 12), Ui.dp(this@SessionActivity, 7), Ui.dp(this@SessionActivity, 14), Ui.dp(this@SessionActivity, 7))
            blocked.take(3).forEach { pkg ->
                val iv = ImageView(this@SessionActivity).apply {
                    setImageDrawable(Ui.safeAppIcon(this@SessionActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(iv, LinearLayout.LayoutParams(Ui.dp(this@SessionActivity, 18), Ui.dp(this@SessionActivity, 18)).apply {
                    marginEnd = Ui.dp(this@SessionActivity, 4)
                })
            }
            addView(TextView(this@SessionActivity).apply {
                text = if (blocked.isEmpty()) "مفيش تطبيقات مختارة" else "${blocked.size} تطبيقات مختارة"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@SessionActivity, 4), 0, 0, 0)
            })
        }
    }
}
