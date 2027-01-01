package com.alsayed.gatekeeper

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

class LaunchRitualView(
    context: Context,
    darkMode: Boolean,
    private val onDone: () -> Unit
) : FrameLayout(context) {

    private val finished = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())
    private val captionTv: TextView
    private val ringView: BreathingRingView
    private val shieldView: BreathingShieldView

    private val bgColor = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
    private val textColor = if (darkMode) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
    private val dimColor = if (darkMode) Color.parseColor("#7E8578") else Color.parseColor("#6B7264")
    private val sageColor = if (darkMode) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")

    private class BreathingRingView(context: Context, private val sage: Int) : View(context) {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = Ui.dpf(context, 0.75f).coerceAtLeast(1f)
            color = Color.argb(120, Color.red(sage), Color.green(sage), Color.blue(sage))
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private var lastR = -1f

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val r = min(w, h) * 0.48f
            if (r <= 1f) return
            if (r != lastR) {
                lastR = r
                fillPaint.shader = RadialGradient(
                    w * 0.5f, h * 0.5f, r,
                    intArrayOf(
                        Color.argb(26, Color.red(sage), Color.green(sage), Color.blue(sage)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, fillPaint)
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, strokePaint)
        }
    }

    private class BreathingShieldView(
        context: Context,
        private val bladeColor: Int,
        private val pearlColor: Int
    ) : View(context) {
        private val leftPath = ShieldPaths.createLeftBlade()
        private val rightPath = ShieldPaths.createRightBlade()
        private val torsoPath = ShieldPaths.createTorso()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private var spreadUnits = 0f
        private var spreadAnimator: ValueAnimator? = null

        fun animateSpread(target: Float, durationMs: Long) {
            spreadAnimator?.cancel()
            spreadAnimator = ValueAnimator.ofFloat(spreadUnits, target).apply {
                duration = durationMs
                interpolator = Ui.SMOOTH_INTERPOLATOR
                addUpdateListener {
                    spreadUnits = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            spreadAnimator?.cancel()
            spreadAnimator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val size = min(width, height).toFloat()
            if (size <= 0f) return
            val s = size / 100f
            canvas.save()
            canvas.translate((width - size) * 0.5f, (height - size) * 0.5f)
            canvas.scale(s, s)

            fillPaint.color = bladeColor
            canvas.save()
            canvas.translate(-spreadUnits, 0f)
            canvas.drawPath(leftPath, fillPaint)
            canvas.restore()

            canvas.save()
            canvas.translate(spreadUnits, 0f)
            canvas.drawPath(rightPath, fillPaint)
            canvas.restore()

            canvas.drawPath(torsoPath, fillPaint)
            fillPaint.color = pearlColor
            canvas.drawCircle(50f, 32.0f, 7.0f, fillPaint)
            canvas.restore()
        }
    }

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundColor(bgColor)
        alpha = 0f

        val isLand = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val centerStack = FrameLayout(context)
        ringView = BreathingRingView(context, sageColor).apply {
            scaleX = 0.72f
            scaleY = 0.72f
            alpha = 0f
        }
        shieldView = BreathingShieldView(context, sageColor, textColor).apply {
            scaleX = 0.94f
            scaleY = 0.94f
        }
        val ringDp = if (isLand) 108 else 138
        val shieldDp = if (isLand) 66 else 84
        centerStack.addView(ringView, FrameLayout.LayoutParams(Ui.dp(context, ringDp), Ui.dp(context, ringDp), Gravity.CENTER))
        centerStack.addView(shieldView, FrameLayout.LayoutParams(Ui.dp(context, shieldDp), Ui.dp(context, shieldDp), Gravity.CENTER))

        val caption = TextView(context).apply {
            text = "Breathe in\u2026"
            typeface = Ui.SERIF
            textSize = 20f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            alpha = 0.94f
        }
        Ui.noBreak(caption)
        captionTv = caption

        val skipHint = TextView(context).apply {
            text = "Tap anywhere to skip"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(dimColor)
            gravity = Gravity.CENTER
        }
        Ui.noBreak(skipHint)

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val stackDp = if (isLand) 148 else 196
        col.addView(centerStack, LinearLayout.LayoutParams(Ui.dp(context, stackDp), Ui.dp(context, stackDp)))
        col.addView(captionTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(context, 8)
        })
        col.addView(skipHint, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(context, 8)
        })

        val scroller = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        Ui.applyStatusBarInset(scroller)
        setOnClickListener { completeOnce() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (finished.get()) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            post { finishImmediately() }
            return
        }
        animate()
            .alpha(1f)
            .setDuration(300L)
            .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
            .start()

        handler.postDelayed({
            if (finished.get()) return@postDelayed
            ringView.animate()
                .scaleX(1.36f)
                .scaleY(1.36f)
                .alpha(0.75f)
                .setDuration(1350L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            shieldView.animate()
                .scaleX(1.02f)
                .scaleY(1.02f)
                .setDuration(1350L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            shieldView.animateSpread(4.5f, 1300L)
        }, 60L)

        handler.postDelayed({
            if (finished.get()) return@postDelayed
            captionTv.animate()
                .alpha(0f)
                .setDuration(160L)
                .withEndAction {
                    if (finished.get()) return@withEndAction
                    captionTv.text = "Let go & begin\u2026"
                    captionTv.animate()
                        .alpha(0.94f)
                        .setDuration(260L)
                        .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                        .start()
                }
                .start()
            ringView.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .alpha(0f)
                .setDuration(980L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            shieldView.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .setDuration(980L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
            shieldView.animateSpread(0f, 1020L)
        }, 1450L)

        handler.postDelayed({
            completeOnce()
        }, 2650L)
    }

    fun finishImmediately() {
        completeOnce(immediate = true)
    }

    fun cancel() {
        if (!finished.compareAndSet(false, true)) return
        handler.removeCallbacksAndMessages(null)
        animate().cancel()
        ringView.animate().cancel()
        shieldView.animate().cancel()
        captionTv.animate().cancel()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        animate().cancel()
        ringView.animate().cancel()
        shieldView.animate().cancel()
        captionTv.animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun completeOnce(immediate: Boolean = false) {
        if (!finished.compareAndSet(false, true)) return
        handler.removeCallbacksAndMessages(null)
        if (immediate) {
            onDone()
            return
        }
        animate()
            .alpha(0f)
            .setDuration(200L)
            .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
            .withEndAction { onDone() }
            .start()
    }
}
