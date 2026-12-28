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
 * شاشة "خلصت الجلسة" (من 2.9): بتقول لللمستخدم إن الجلسة خلصت وبتقترح الاستراحة بطولها،
 * ومفيش حاجة بتبدأ لوحدها — الاستراحة بتبدأ بس لما يدوس "Start break"، و"Skip break"
 * بيرجّعه لإعداد جلسة جديدة. شاشة الاستراحة نفسها وعملها زي ما هما.
 */
class SessionDoneView(
    activity: Activity,
    breakMinutes: Int,
    isLongBreak: Boolean,
    onStartBreak: () -> Unit,
    onSkip: () -> Unit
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
                topMargin = Ui.dp(activity, 16)
            }
        )

        card.addView(
            Ui.creamButton(activity, "Start break", IconKind.PLAY) { onStartBreak() },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(activity, 50)
            ).apply {
                topMargin = Ui.dp(activity, 18)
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
