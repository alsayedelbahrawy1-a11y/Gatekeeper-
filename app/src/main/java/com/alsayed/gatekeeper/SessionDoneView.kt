package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * شاشة "خلصت الجلسة": بنفس روح شاشة الفوكس والـ Break في الوضعين الفاتح والغامق.
 */
class SessionDoneView(
    activity: Activity,
    breakMinutes: Int,
    isLongBreak: Boolean,
    onStartBreak: () -> Unit,
    onSkip: () -> Unit,
    sessionTask: String = "",
    initialTaskDone: Boolean = false,
    onTaskDoneChange: ((Boolean) -> Unit)? = null,
    private val darkMode: Boolean = true
) : FrameLayout(activity) {

    private val isLandscape: Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun pillChip(activity: Activity, label: String, sageTint: Boolean = false): TextView {
        val textColor = if (sageTint) Ui.SAGE else if (darkMode) Color.parseColor("#D6DCCD") else Ui.TEXT
        val bgColor = if (darkMode) Color.parseColor("#C416180F") else Color.parseColor("#F2F7F4EA")
        val borderColor = if (darkMode) {
            if (sageTint) Color.parseColor("#44C6D5B0") else Color.parseColor("#26F2F1E8")
        } else {
            if (sageTint) Ui.SAGE_BORDER else Ui.LINE_STRONG
        }
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        return Ui.noBreak(TextView(activity).apply {
            text = label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = Ui.roundRect(bgColor, Ui.dpf(activity, 18f), borderColor, strokePx)
            setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0)
        })
    }

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR

        val backdrop = BreakCalmCanvasView(activity, showBreathRings = false).apply {
            setDarkMode(darkMode)
        }
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val safeMinutes = breakMinutes.coerceAtLeast(1)
        val subColor = if (darkMode) Color.parseColor("#C2CABA") else Ui.MUTED
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)

        val titleView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Session complete"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 24f else 29f
            setTextColor(Ui.TEXT)
        })

        val metadataView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Focus logged \u00B7 Ready when you tap"
            typeface = Ui.SANS_MEDIUM
            textSize = if (isLandscape) 11.5f else 12f
            setTextColor(subColor)
            setPadding(0, Ui.dp(activity, 1), 0, 0)
        })

        val breakChip = pillChip(
            activity,
            if (isLongBreak) "Long break \u00B7 $safeMinutes min" else "Break \u00B7 $safeMinutes min",
            sageTint = true
        )
        val appsChip = pillChip(activity, "Apps locked")

        val chipsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(breakChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)).apply {
                marginEnd = Ui.dp(activity, 8)
            })
            addView(appsChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)))
        }

        val heroTitle = TextView(activity).apply {
            text = "Time for a break"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 32f else 36f
            setTextColor(Ui.TEXT)
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            Ui.noBreak(this)
        }

        val heroSub = TextView(activity).apply {
            text = "Nothing starts automatically. Take a breath or jump right in."
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(subColor)
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            setLineSpacing(Ui.dpf(activity, 2f), 1.15f)
            setPadding(0, Ui.dp(activity, 8), 0, 0)
        }

        val heroBlock = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER_HORIZONTAL
            addView(heroTitle)
            addView(heroSub)
        }

        if (sessionTask.isNotBlank()) {
            var taskDone = initialTaskDone
            val panelBg = if (darkMode) Color.parseColor("#B816180F") else Color.parseColor("#EBFAF8F1")
            val panelBorder = if (darkMode) Color.parseColor("#24F2F1E8") else Ui.LINE_STRONG
            val taskPanel = LinearLayout(activity).apply {
                orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = if (isLandscape) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
                background = Ui.roundRect(panelBg, Ui.dpf(activity, 20f), panelBorder, strokePx)
                setPadding(
                    Ui.dp(activity, if (isLandscape) 14 else 16),
                    Ui.dp(activity, if (isLandscape) 10 else 13),
                    Ui.dp(activity, if (isLandscape) 14 else 16),
                    Ui.dp(activity, if (isLandscape) 10 else 13)
                )
            }

            val taskNameTv = Ui.singleLineEllipsize(TextView(activity).apply {
                text = sessionTask
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.TEXT)
                gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            })

            val inProgBtn = Ui.noBreak(TextView(activity).apply {
                text = "In progress"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6))
                isClickable = true
                isFocusable = true
            })
            val doneBtn = Ui.noBreak(TextView(activity).apply {
                text = "Done \u2713"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6))
                isClickable = true
                isFocusable = true
            })

            fun refreshTaskToggle() {
                inProgBtn.background = if (!taskDone) {
                    Ui.roundRect(if (darkMode) Color.parseColor("#1FF2F1E8") else Ui.SURFACE_3, Ui.dpf(activity, 99f))
                } else null
                inProgBtn.setTextColor(if (!taskDone) Ui.TEXT else Ui.MUTED)

                doneBtn.background = if (taskDone) {
                    Ui.roundRect(
                        if (darkMode) Color.parseColor("#1D2C1B") else Ui.SAGE_SOFT,
                        Ui.dpf(activity, 99f),
                        Ui.GREEN,
                        strokePx
                    )
                } else null
                doneBtn.setTextColor(if (taskDone) Ui.GREEN else Ui.MUTED)
            }

            inProgBtn.setOnClickListener {
                IconAnim.tapBounce(it)
                if (taskDone) {
                    taskDone = false
                    refreshTaskToggle()
                    onTaskDoneChange?.invoke(false)
                }
            }
            doneBtn.setOnClickListener {
                IconAnim.tapBounce(it)
                if (!taskDone) {
                    taskDone = true
                    refreshTaskToggle()
                    onTaskDoneChange?.invoke(true)
                }
            }
            refreshTaskToggle()

            val pillRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = Ui.roundRect(
                    if (darkMode) Color.parseColor("#A60B0D0A") else Ui.SURFACE_2,
                    Ui.dpf(activity, 99f),
                    if (darkMode) Color.parseColor("#1FF2F1E8") else Ui.LINE,
                    strokePx
                )
                setPadding(Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3))
                addView(inProgBtn)
                addView(doneBtn)
            }

            if (isLandscape) {
                taskPanel.addView(taskNameTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = Ui.dp(activity, 12)
                })
                taskPanel.addView(pillRow)
                heroBlock.addView(
                    taskPanel,
                    LinearLayout.LayoutParams(Ui.dp(activity, 440), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 10)
                    }
                )
            } else {
                taskPanel.addView(taskNameTv)
                taskPanel.addView(
                    pillRow,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 10)
                    }
                )
                heroBlock.addView(
                    taskPanel,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 20)
                    }
                )
            }
        }

        val startBtn = Ui.creamButton(activity, "Start break", IconKind.PLAY) { onStartBreak() }
        val skipBtn = Ui.ghostButton(activity, "Skip break", Ui.MUTED) { onSkip() }.apply {
            if (isLandscape) {
                setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), 0)
            } else {
                setPadding(Ui.dp(activity, 16), Ui.dp(activity, 8), Ui.dp(activity, 16), Ui.dp(activity, 4))
            }
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                Ui.dp(activity, if (isLandscape) 28 else 22),
                Ui.dp(activity, if (isLandscape) 12 else 16),
                Ui.dp(activity, if (isLandscape) 28 else 22),
                Ui.dp(activity, if (isLandscape) 16 else 30)
            )
        }

        if (isLandscape) {
            val titleBlock = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(titleView)
                addView(metadataView)
            }
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(titleBlock, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = Ui.dp(activity, 10)
                })
                addView(chipsRow)
            }
            root.addView(header)
            root.addView(View(activity), LinearLayout.LayoutParams(1, 0, 0.55f))
            root.addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            root.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))

            val bottomRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(startBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 50), 1f))
                addView(skipBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 50)).apply {
                    marginStart = Ui.dp(activity, 10)
                })
            }
            root.addView(bottomRow)
        } else {
            root.addView(titleView)
            root.addView(metadataView)
            root.addView(
                chipsRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 10)
                }
            )
            root.addView(View(activity), LinearLayout.LayoutParams(1, 0, 0.34f))
            root.addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            root.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
            root.addView(
                startBtn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 54))
            )
            root.addView(
                skipBtn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 4)
                }
            )
        }

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        Ui.applyStatusBarInset(root)
    }
}
