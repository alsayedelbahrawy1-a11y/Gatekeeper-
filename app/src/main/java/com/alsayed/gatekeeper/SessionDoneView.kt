package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * شاشة "خلصت الجلسة": بتقترح الاستراحة بطولها، ولو المستخدم كان كاتب تاسك للجلسة
 * بتسأله بهدوء بالإنجليزي: In progress (افتراضي) ولا Done ✓.
 */
class SessionDoneView(
    activity: Activity,
    breakMinutes: Int,
    isLongBreak: Boolean,
    onStartBreak: () -> Unit,
    onSkip: () -> Unit,
    sessionTask: String = "",
    initialTaskDone: Boolean = false,
    onTaskDoneChange: ((Boolean) -> Unit)? = null
) : FrameLayout(activity) {

    private val isLandscape: Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        background = SessionBackdropDrawable()

        val safeMinutes = breakMinutes.coerceAtLeast(1)

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardBg(activity, Ui.SURFACE, 24, Ui.LINE)
            setPadding(
                Ui.dp(activity, if (isLandscape) 22 else 24),
                Ui.dp(activity, if (isLandscape) 16 else 24),
                Ui.dp(activity, if (isLandscape) 22 else 24),
                Ui.dp(activity, if (isLandscape) 16 else 20)
            )
        }

        card.addView(Ui.capsLabel(activity, "Session complete", Ui.SAGE, 11.5f).apply {
            gravity = Gravity.CENTER
        })

        card.addView(Ui.noBreak(TextView(activity).apply {
            text = "Time for a break"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 25f else 30f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(activity, 8), 0, 0)
        }))

        card.addView(TextView(activity).apply {
            text = "Your session is done. Nothing starts until you tap."
            typeface = Ui.SANS
            textSize = if (isLandscape) 12.5f else 13f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(activity, 8), 0, 0)
        })

        if (sessionTask.isNotBlank()) {
            var taskDone = initialTaskDone
            val taskBox = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.cardBg(activity, Ui.SURFACE_2, 16, Ui.LINE)
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 11), Ui.dp(activity, 14), Ui.dp(activity, 11))
            }
            taskBox.addView(Ui.singleLineEllipsize(TextView(activity).apply {
                text = sessionTask
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
            }))

            val inProgBtn = Ui.noBreak(TextView(activity).apply {
                text = "In progress"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 7), Ui.dp(activity, 14), Ui.dp(activity, 7))
                isClickable = true
                isFocusable = true
            })
            val doneBtn = Ui.noBreak(TextView(activity).apply {
                text = "Done \u2713"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 7), Ui.dp(activity, 14), Ui.dp(activity, 7))
                isClickable = true
                isFocusable = true
            })

            fun refreshTaskToggle() {
                inProgBtn.background = if (!taskDone) {
                    Ui.roundRect(Ui.SURFACE_3, Ui.dpf(activity, 99f), Ui.LINE_STRONG, Ui.dp(activity, 1).coerceAtLeast(1))
                } else null
                inProgBtn.setTextColor(if (!taskDone) Ui.TEXT else Ui.MUTED)

                doneBtn.background = if (taskDone) {
                    Ui.roundRect(Color.parseColor("#1D2C1B"), Ui.dpf(activity, 99f), Ui.GREEN, Ui.dp(activity, 1).coerceAtLeast(1))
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
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(activity, 99f), Ui.LINE, Ui.dp(activity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3))
                addView(inProgBtn)
                addView(doneBtn)
            }
            taskBox.addView(
                pillRow,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(activity, 9)
                }
            )
            card.addView(
                taskBox,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(activity, 14)
                }
            )
        }

        card.addView(
            Ui.noBreak(TextView(activity).apply {
                text = if (isLongBreak) "Long break \u00B7 $safeMinutes min" else "Break \u00B7 $safeMinutes min"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.CREAM)
                gravity = Gravity.CENTER
                background = Ui.roundRect(
                    Color.parseColor("#22F2F1E8"),
                    Ui.dpf(activity, 18f),
                    Color.parseColor("#33F2F1E8"),
                    Ui.dp(activity, 1).coerceAtLeast(1)
                )
                setPadding(
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 8),
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 8)
                )
            }),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(activity, 14)
            }
        )

        card.addView(
            Ui.creamButton(activity, "Start break", IconKind.PLAY) { onStartBreak() },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(activity, 50)
            ).apply {
                topMargin = Ui.dp(activity, 16)
            }
        )

        card.addView(
            Ui.ghostButton(activity, "Skip break", Ui.MUTED) { onSkip() },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(activity, 4)
            }
        )

        val outer = FrameLayout(activity).apply {
            setPadding(
                Ui.dp(activity, if (isLandscape) 44 else 22),
                0,
                Ui.dp(activity, if (isLandscape) 44 else 22),
                0
            )
        }
        outer.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        addView(
            outer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        Ui.applyStatusBarInset(this)
    }
}
