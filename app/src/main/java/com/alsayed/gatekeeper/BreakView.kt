package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class BreakView(
    activity: Activity,
    breakMinutes: Int,
    isLongBreak: Boolean,
    onSkip: () -> Unit,
    private val nextSessionMinutes: Int = 25,
    private val onStartNext: (() -> Unit)? = null
) : FrameLayout(activity) {

    private val safeMinutes: Int = breakMinutes.coerceAtLeast(1)
    private val totalMs: Long = safeMinutes * 60_000L
    private val ringView: RingMeterView
    private val countdownView: TextView
    private val remainingHint: TextView
    private val headerTitle: TextView
    private val lengthSubtitle: TextView
    private val restMessage: TextView
    private val actionButton: LinearLayout
    private val secondaryButton: TextView
    private var lastFormatted: String = ""
    private var lastClockSize: Float = 0f
    private var finished: Boolean = false
    private var finishedUiShown: Boolean = false

    private val isLandscape: Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun clockTextSize(clock: String): Float = if (clock.length > 5) {
        if (isLandscape) 28f else 38f
    } else {
        if (isLandscape) 40f else 52f
    }

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        background = AmbientBackgroundDrawable()

        val ringSize = Ui.dp(activity, if (isLandscape) 150 else 220)

        headerTitle = Ui.capsLabel(
            activity,
            if (isLongBreak) "Long break" else "Break",
            Ui.MUTED,
            11.5f
        ).apply {
            gravity = Gravity.CENTER
        }

        lengthSubtitle = Ui.noBreak(TextView(activity).apply {
            text = "$safeMinutes minute break"
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textSize = 14f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(activity, 6), 0, 0)
        })

        val ringHolder = FrameLayout(activity)

        ringView = RingMeterView(activity)
        ringView.setProgress(1f, false)
        ringHolder.addView(ringView, LayoutParams(ringSize, ringSize, Gravity.CENTER))

        val initialClock = Ui.formatClock(totalMs)
        lastFormatted = initialClock
        lastClockSize = clockTextSize(initialClock)

        countdownView = Ui.noBreak(TextView(activity).apply {
            text = initialClock
            typeface = Typeface.create("serif", Typeface.NORMAL)
            textSize = lastClockSize
            setTextColor(Ui.CREAM)
            gravity = Gravity.CENTER
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        })

        remainingHint = Ui.noBreak(TextView(activity).apply {
            text = "remaining"
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textSize = 12f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(activity, 6), 0, 0)
        })

        val centerStack = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(countdownView)
            addView(remainingHint)
        }

        ringHolder.addView(
            centerStack,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        restMessage = TextView(activity).apply {
            text = if (isLongBreak) {
                "Step away for a bit. Stretch, breathe, and reset."
            } else {
                "Rest your eyes before the next focus block."
            }
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textSize = 13f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
            setLineSpacing(Ui.dpf(activity, 3f), 1.15f)
        }

        actionButton = Ui.sageButton(activity, "Skip break", null) {
            if (finishedUiShown && onStartNext != null) {
                onStartNext.invoke()
            } else {
                onSkip()
            }
        }

        secondaryButton = Ui.ghostButton(activity, "Back to setup", Ui.MUTED) {
            onSkip()
        }.apply {
            visibility = View.GONE
        }

        if (isLandscape) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 12),
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 12)
                )
            }

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.cardBg(activity, Ui.SURFACE, 24, Ui.LINE)
                setPadding(
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 14),
                    Ui.dp(activity, 14)
                )
            }
            card.addView(
                ringHolder,
                LinearLayout.LayoutParams(ringSize, ringSize).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            )
            row.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(activity, 22), 0, 0, 0)
            }
            column.addView(headerTitle)
            column.addView(lengthSubtitle)
            column.addView(
                restMessage,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(activity, 10)
                }
            )
            column.addView(
                actionButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Ui.dp(activity, 50)
                ).apply {
                    topMargin = Ui.dp(activity, 14)
                }
            )
            column.addView(
                secondaryButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(activity, 4)
                }
            )
            row.addView(
                column,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            addView(
                row,
                LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL
                )
            )
            Ui.applyStatusBarInset(this)
        } else {
            val rootColumn = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 28)
                )
            }

            rootColumn.addView(headerTitle)
            rootColumn.addView(lengthSubtitle)
            rootColumn.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.cardBg(activity, Ui.SURFACE, 24, Ui.LINE)
                setPadding(
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 28),
                    Ui.dp(activity, 24),
                    Ui.dp(activity, 22)
                )
            }

            card.addView(
                ringHolder,
                LinearLayout.LayoutParams(ringSize, ringSize).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            )

            card.addView(Ui.divider(activity, 20))
            card.addView(restMessage)

            rootColumn.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            rootColumn.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))

            rootColumn.addView(
                actionButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Ui.dp(activity, 54)
                )
            )
            rootColumn.addView(
                secondaryButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(activity, 4)
                }
            )

            addView(rootColumn, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            Ui.applyStatusBarInset(this)
        }
    }

    fun setLeft(leftMs: Long) {
        if (finished) return
        val clamped = leftMs.coerceAtLeast(0L)
        val formatted = Ui.formatClock(clamped)
        if (formatted != lastFormatted) {
            lastFormatted = formatted
            val size = clockTextSize(formatted)
            if (size != lastClockSize) {
                lastClockSize = size
                countdownView.textSize = size
            }
            countdownView.text = formatted
        }
        val frac = (clamped.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        ringView.setProgress(frac, false)
        if (clamped == 0L) {
            finished = true
        }
    }

    fun showFinished() {
        if (finishedUiShown) return
        finished = true
        finishedUiShown = true
        headerTitle.text = "BREAK COMPLETE"
        headerTitle.setTextColor(Ui.SAGE)
        lengthSubtitle.text = "Ready for the next focus block"
        countdownView.text = "00:00"
        remainingHint.text = "done"
        ringView.setProgress(0f, false)
        restMessage.text = "Nice rest. Jump back into focus whenever you\u2019re ready."
        if (onStartNext != null) {
            actionButton.background = Ui.roundRect(Ui.CREAM, Ui.dpf(context, 28f))
            (actionButton.getChildAt(0) as? TextView)?.text =
                "Start next session (${Ui.formatDuration(nextSessionMinutes)})"
            secondaryButton.visibility = View.VISIBLE
        } else {
            (actionButton.getChildAt(0) as? TextView)?.text = "Back to setup"
        }
    }
}
