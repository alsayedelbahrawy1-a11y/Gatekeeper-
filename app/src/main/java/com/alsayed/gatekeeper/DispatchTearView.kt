package com.alsayed.gatekeeper

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class DispatchTearView(
    context: Context,
    private val dispatch: PendingDispatch,
    private val ticketHeightDp: Int = 198,
    private val onTearStarted: (() -> Unit)? = null,
    private val onTearComplete: () -> TearResult?
) : FrameLayout(context) {

    private var tearCompleted = false

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        clipChildren = false
        clipToPadding = false
        ArchiveAudio.warmUp(context)
        TicketTearAudio.warmUp()

        val compact = ticketHeightDp <= 165
        val ticketH = Ui.dp(context, ticketHeightDp)
        val notchR = Ui.dpf(context, 9f)
        val outerR = Ui.dpf(context, 22f)
        val strokeW = Ui.dpf(context, 0.9f).coerceAtLeast(1f)
        val isGoldSeal = dispatch.minRarity.rank >= ArchiveRarity.GILDED.rank
        val isBrassSeal = dispatch.minRarity == ArchiveRarity.BRASS
        val sealFill = when {
            isGoldSeal -> Color.parseColor("#C99D3E")
            isBrassSeal -> Color.parseColor("#B0652E")
            else -> Color.parseColor("#8F322A")
        }
        val paperBg = if (Ui.isLight) Color.parseColor("#191D16") else Color.parseColor("#F3EFE2")
        val paperMuted = if (Ui.isLight) Color.parseColor("#A9AFA2") else Color.parseColor("#6E6856")
        val paperDiv = if (Ui.isLight) Color.argb(46, 242, 241, 232) else Color.parseColor("#DDD6C2")
        val pullBg = if (Ui.isLight) Color.parseColor("#F3EFE2") else Color.parseColor("#16180F")
        val pullFg = if (Ui.isLight) Color.parseColor("#16180F") else Color.parseColor("#F3EFE2")

        val revealPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Ui.GOLD_SOFT, outerR, Ui.GOLD_BORDER, strokeW.toInt().coerceAtLeast(1))
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            addView(MeridianMarkView(context, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)))
            addView(Ui.noBreak(TextView(context).apply {
                text = "Breaking seal\u2026"
                typeface = Ui.SERIF
                textSize = 18f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(context, 8), 0, 0)
            }))
        }
        addView(revealPanel, LayoutParams(LayoutParams.MATCH_PARENT, ticketH))

        val ticketRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }

        val mainPart = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = HalfTicketDrawable(true, paperBg, paperDiv, outerR, notchR, strokeW)
            val padV = Ui.dp(context, if (compact) 11 else 18)
            setPadding(Ui.dp(context, 18), padV, Ui.dp(context, 16), padV)
        }
        mainPart.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.capsLabel(context, "Earned Dispatch", paperMuted, 9.5f),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(Ui.noBreak(TextView(context).apply {
                text = if (dispatch.sessionMinutes > 0) "+${dispatch.sessionMinutes}m" else "5/5 HELD"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(paperMuted)
            }))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val sealHost = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(sealFill)
                setStroke(Ui.dp(context, 2), Color.argb(95, 255, 240, 200))
            }
            addView(
                MeridianMarkView(context, MeridianState.IDLE, 1f, MeridianColorMode.CREAM_ON_INK),
                FrameLayout.LayoutParams(Ui.dp(context, if (compact) 23 else 30), Ui.dp(context, if (compact) 23 else 30), Gravity.CENTER)
            )
        }
        mainPart.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        val sealSize = Ui.dp(context, if (compact) 46 else 62)
        mainPart.addView(sealHost, LinearLayout.LayoutParams(sealSize, sealSize))
        mainPart.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))

        mainPart.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.noBreak(TextView(context).apply {
                    text = "DISPATCH \u00B7 OFFICIAL"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(paperMuted)
                }),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(Ui.noBreak(TextView(context).apply {
                text = if (dispatch.cleanSession) "CLEAN" else "SEALED"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(if (isGoldSeal) Ui.GOLD else sealFill)
            }))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val pullCircle = FrameLayout(context).apply {
            background = Ui.roundRect(pullBg, Ui.dpf(context, 22f))
            addView(
                VectorIconView(context, IconKind.ARROW_RIGHT, pullFg, strokeDp = 2.1f),
                FrameLayout.LayoutParams(Ui.dp(context, if (compact) 15 else 17), Ui.dp(context, if (compact) 15 else 17), Gravity.CENTER)
            )
        }
        val pullCircleSize = Ui.dp(context, if (compact) 36 else 44)
        val pullPctTv = Ui.noBreak(TextView(context).apply {
            text = "DRAG"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(paperMuted)
        })
        val stubPart = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = HalfTicketDrawable(false, paperBg, paperDiv, outerR, notchR, strokeW)
            isClickable = true
            isFocusable = true
            addView(Ui.capsLabel(context, "Pull", paperMuted, 9.5f))
            addView(pullCircle, LinearLayout.LayoutParams(pullCircleSize, pullCircleSize).apply {
                topMargin = Ui.dp(context, if (compact) 5 else 8)
                bottomMargin = Ui.dp(context, if (compact) 4 else 6)
            })
            addView(pullPctTv)
        }

        ticketRow.addView(mainPart, LinearLayout.LayoutParams(0, ticketH, 0.72f))
        ticketRow.addView(stubPart, LinearLayout.LayoutParams(0, ticketH, 0.28f))
        addView(ticketRow, LayoutParams(LayoutParams.MATCH_PARENT, ticketH))

        val seamDotCount = if (compact) 9 else 12
        val seamDots = ArrayList<View>(seamDotCount)
        val seamCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        for (i in 0 until seamDotCount) {
            val dot = View(context).apply {
                background = Ui.roundRect(paperDiv, Ui.dpf(context, 3f))
            }
            seamDots.add(dot)
            seamCol.addView(dot, LinearLayout.LayoutParams(Ui.dp(context, 2).coerceAtLeast(2), 0, 1f).apply {
                topMargin = Ui.dp(context, 2)
                bottomMargin = Ui.dp(context, 2)
            })
        }
        addView(seamCol, LayoutParams(Ui.dp(context, 4), ticketH - Ui.dp(context, 24), Gravity.TOP or Gravity.START).apply {
            topMargin = Ui.dp(context, 12)
        })
        post {
            seamCol.translationX = width * 0.72f - seamCol.width * 0.5f
        }

        val maxDragPx = Ui.dpf(context, 108f)
        var startRawX = 0f
        var tearFrac = 0f
        var lastSnapped = 0
        var hit30 = false
        var hit60 = false

        fun applyVisual(f: Float) {
            tearFrac = f.coerceIn(0f, 1f)
            stubPart.translationX = tearFrac * Ui.dpf(context, 78f)
            stubPart.translationY = tearFrac * Ui.dpf(context, 18f)
            stubPart.rotation = tearFrac * 13f
            mainPart.translationX = -tearFrac * Ui.dpf(context, 7f)
            mainPart.rotation = -tearFrac * 1.4f
            pullPctTv.text = if (tearFrac > 0.04f) "${(tearFrac * 100f).toInt()}%" else "DRAG"

            val snapped = (tearFrac * seamDotCount * 1.25f).toInt()
            if (snapped > lastSnapped && !tearCompleted) {
                lastSnapped = snapped
                TicketTearAudio.playFiberTick()
            }
            for (i in 0 until seamDotCount) {
                val gone = i < snapped
                seamDots[i].alpha = if (gone) 0f else 1f
                seamDots[i].scaleY = if (gone) 0.2f else 1f
            }
            if (tearFrac >= 0.30f && !hit30) {
                hit30 = true
                ArchiveAudio.playWaxCrack(context)
                stubPart.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            if (tearFrac >= 0.60f && !hit60) {
                hit60 = true
                stubPart.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
        }

        fun resetVisual() {
            lastSnapped = 0
            hit30 = false
            hit60 = false
            tearFrac = 0f
            stubPart.animate().translationX(0f).translationY(0f).rotation(0f).setDuration(280L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            mainPart.animate().translationX(0f).rotation(0f).setDuration(280L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            for (dot in seamDots) dot.animate().alpha(1f).scaleY(1f).setDuration(200L).start()
            pullPctTv.text = "DRAG"
        }

        fun finishTear() {
            if (tearCompleted) return
            tearCompleted = true
            onTearStarted?.invoke()
            TicketTearAudio.playPaperRip()
            stubPart.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            pullPctTv.text = "OPEN"
            for (dot in seamDots) dot.alpha = 0f
            stubPart.animate().translationX(Ui.dpf(context, 145f)).translationY(Ui.dpf(context, 48f)).rotation(25f).alpha(0f).setDuration(360L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            mainPart.animate().translationX(-Ui.dpf(context, 24f)).rotation(-3f).alpha(0f).setDuration(340L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            revealPanel.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(100L).setDuration(260L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
            postDelayed({
                val res = onTearComplete()
                if (res != null) {
                    if ((res.spec?.grade ?: 0) >= 5) {
                        ArchiveAudio.playBrassChime(context)
                    } else {
                        ArchiveAudio.playStampThud(context)
                    }
                }
            }, 440L)
        }

        var nudge: ObjectAnimator? = null
        pullCircle.postDelayed({
            if (!tearCompleted && tearFrac == 0f) {
                nudge = ObjectAnimator.ofFloat(pullCircle, View.TRANSLATION_X, 0f, Ui.dpf(context, 7f), Ui.dpf(context, 2f), Ui.dpf(context, 5f), 0f).apply {
                    duration = 950L
                    interpolator = Ui.SMOOTH_INTERPOLATOR
                    start()
                }
            }
        }, 380L)

        stubPart.setOnTouchListener { v, event ->
            if (tearCompleted) return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    nudge?.cancel()
                    pullCircle.translationX = 0f
                    startRawX = event.rawX
                    stubPart.animate().cancel()
                    mainPart.animate().cancel()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    applyVisual((event.rawX - startRawX).coerceAtLeast(0f) / maxDragPx)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (tearFrac >= 0.72f) {
                        finishTear()
                    } else if (abs(event.rawX - startRawX) < Ui.dpf(context, 10f)) {
                        IconAnim.tapBounce(pullCircle)
                        v.performClick()
                    } else {
                        resetVisual()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private class HalfTicketDrawable(
        private val isLeft: Boolean,
        fillColor: Int,
        strokeColor: Int,
        private val outerR: Float,
        private val notchR: Float,
        strokeW: Float
    ) : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            color = strokeColor
        }
        private val p = Path()
        private val arc = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val l = b.left.toFloat()
            val t = b.top.toFloat()
            val r = b.right.toFloat()
            val bt = b.bottom.toFloat()
            p.reset()
            if (isLeft) {
                p.moveTo(l + outerR, t)
                p.lineTo(r - notchR, t)
                arc.set(r - notchR, t - notchR, r + notchR, t + notchR)
                p.arcTo(arc, 180f, -90f, false)
                p.lineTo(r, bt - notchR)
                arc.set(r - notchR, bt - notchR, r + notchR, bt + notchR)
                p.arcTo(arc, -90f, -90f, false)
                p.lineTo(l + outerR, bt)
                p.quadTo(l, bt, l, bt - outerR)
                p.lineTo(l, t + outerR)
                p.quadTo(l, t, l + outerR, t)
            } else {
                p.moveTo(l + notchR, t)
                p.lineTo(r - outerR, t)
                p.quadTo(r, t, r, t + outerR)
                p.lineTo(r, bt - outerR)
                p.quadTo(r, bt, r - outerR, bt)
                p.lineTo(l + notchR, bt)
                arc.set(l - notchR, bt - notchR, l + notchR, bt + notchR)
                p.arcTo(arc, 0f, -90f, false)
                p.lineTo(l, t + notchR)
                arc.set(l - notchR, t - notchR, l + notchR, t + notchR)
                p.arcTo(arc, 90f, -90f, false)
            }
            p.close()
            canvas.drawPath(p, fillPaint)
            canvas.drawPath(p, strokePaint)
        }

        override fun setAlpha(alpha: Int) { fillPaint.alpha = alpha; strokePaint.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { fillPaint.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
