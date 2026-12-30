package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class MeridianState {
    IDLE,
    PROGRESS,
    ACTIVE,
    PAUSED,
    BREAK,
    COMPLETE,
    HOLD,
    FLOW
}

enum class MeridianColorMode {
    AUTO,
    DARK,
    LIGHT,
    INK_ON_CREAM,
    CREAM_ON_INK
}

/**
 * شعار Meridian v4 الجديد — بديل الساعة الرملية في كل التطبيق وعلى الإيصال.
 * في وضع Flow: كل نصف دايرة ليه نبضة ضوء مقفولة جواه بس (68°->-68° يمين و112°->248° شمال)
 * وتتلاشى بنعومة قبل الفتحتين — مستحيل تعبر الفراغ أو توصل النصين ببعض.
 */
class MeridianMarkView(
    context: Context,
    private var state: MeridianState = MeridianState.IDLE,
    private var progress: Float = 0.72f,
    private var colorMode: MeridianColorMode = MeridianColorMode.AUTO,
    private var cutoutColorOverride: Int? = null
) : View(context) {

    private var simTime = 0f
    private var lastFrameMs = 0L
    private var frameScheduled = false
    private var isWindowVisible = true

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!isAttachedToWindow || !isWindowVisible || !needsAnimation()) return
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                simTime += ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
            }
            lastFrameMs = now
            invalidate()
            scheduleNext()
        }
    }

    private fun needsAnimation(): Boolean = when (state) {
        MeridianState.ACTIVE,
        MeridianState.BREAK,
        MeridianState.COMPLETE,
        MeridianState.FLOW -> true
        else -> false
    }

    private fun scheduleNext() {
        if (frameScheduled || !isAttachedToWindow || !isWindowVisible || !needsAnimation()) return
        frameScheduled = true
        if (lastFrameMs == 0L) lastFrameMs = SystemClock.uptimeMillis()
        postOnAnimation(frameRunnable)
    }

    private fun stopLoop() {
        frameScheduled = false
        removeCallbacks(frameRunnable)
    }

    fun setState(newState: MeridianState) {
        if (state == newState) return
        state = newState
        if (needsAnimation()) {
            lastFrameMs = SystemClock.uptimeMillis()
            scheduleNext()
        } else {
            stopLoop()
        }
        invalidate()
    }

    fun setProgress(value: Float) {
        val c = value.coerceIn(0f, 1f)
        if (abs(c - progress) < 0.002f) return
        progress = c
        invalidate()
    }

    fun setColorMode(mode: MeridianColorMode, cutoutOverride: Int? = cutoutColorOverride) {
        colorMode = mode
        cutoutColorOverride = cutoutOverride
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (needsAnimation()) {
            lastFrameMs = SystemClock.uptimeMillis()
            scheduleNext()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        isWindowVisible = visibility == VISIBLE
        if (isWindowVisible && needsAnimation()) {
            lastFrameMs = SystemClock.uptimeMillis()
            scheduleNext()
        } else {
            stopLoop()
        }
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val ox = (width - size) * 0.5f
        val oy = (height - size) * 0.5f
        val resolvedMode = when (colorMode) {
            MeridianColorMode.AUTO -> if (Ui.isLight) MeridianColorMode.LIGHT else MeridianColorMode.DARK
            else -> colorMode
        }
        val cutout = cutoutColorOverride ?: when (resolvedMode) {
            MeridianColorMode.INK_ON_CREAM -> Color.parseColor("#F3EFE2")
            MeridianColorMode.CREAM_ON_INK -> Color.parseColor("#191D16")
            MeridianColorMode.LIGHT -> Ui.SURFACE
            else -> Ui.SURFACE
        }
        canvas.save()
        canvas.translate(ox, oy)
        drawMark(canvas, size, progress, simTime, state, resolvedMode, cutout)
        canvas.restore()
    }

    companion object {
        private val oval = RectF()
        private val needlePath = Path()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private data class Pal(
            val track: Int,
            val main: Int,
            val tip: Int,
            val pearl: Int,
            val hi: Int,
            val glow: Int,
            val flowRgb: Triple<Int, Int, Int>,
            val alpha: Float
        )

        private fun palette(state: MeridianState, mode: MeridianColorMode): Pal {
            if (mode == MeridianColorMode.INK_ON_CREAM) {
                return Pal(
                    track = Color.argb(86, 22, 24, 15),
                    main = Color.parseColor("#16180F"),
                    tip = Color.parseColor("#16180F"),
                    pearl = Color.parseColor("#16180F"),
                    hi = Color.argb(0, 0, 0, 0),
                    glow = Color.argb(0, 0, 0, 0),
                    flowRgb = Triple(22, 24, 15),
                    alpha = 1f
                )
            }
            if (mode == MeridianColorMode.CREAM_ON_INK) {
                return Pal(
                    track = Color.argb(86, 243, 239, 226),
                    main = Color.parseColor("#F3EFE2"),
                    tip = Color.parseColor("#F3EFE2"),
                    pearl = Color.parseColor("#F3EFE2"),
                    hi = Color.argb(0, 0, 0, 0),
                    glow = Color.argb(0, 0, 0, 0),
                    flowRgb = Triple(243, 239, 226),
                    alpha = 1f
                )
            }
            val light = mode == MeridianColorMode.LIGHT
            if (state == MeridianState.HOLD) {
                return if (light) {
                    Pal(
                        Color.argb(72, 181, 84, 74), Color.parseColor("#B5544A"), Color.parseColor("#8C352C"),
                        Color.parseColor("#B5544A"), Color.argb(88, 255, 255, 255), Color.argb(60, 181, 84, 74),
                        Triple(181, 84, 74), 1f
                    )
                } else {
                    Pal(
                        Color.argb(76, 217, 117, 107), Color.parseColor("#E0877D"), Color.parseColor("#B5544A"),
                        Color.parseColor("#EEDAD6"), Color.argb(115, 255, 255, 255), Color.argb(92, 217, 117, 107),
                        Triple(217, 117, 107), 1f
                    )
                }
            }
            if (state == MeridianState.PAUSED) {
                return if (light) {
                    Pal(
                        Color.argb(56, 83, 89, 76), Color.parseColor("#757B6D"), Color.parseColor("#53594C"),
                        Color.parseColor("#53594C"), Color.argb(50, 255, 255, 255), Color.argb(0, 0, 0, 0),
                        Triple(83, 89, 76), 0.72f
                    )
                } else {
                    Pal(
                        Color.argb(56, 168, 174, 162), Color.parseColor("#9AA391"), Color.parseColor("#6E7767"),
                        Color.parseColor("#D2D3C8"), Color.argb(65, 255, 255, 255), Color.argb(0, 0, 0, 0),
                        Triple(168, 174, 162), 0.72f
                    )
                }
            }
            return if (light) {
                Pal(
                    Color.argb(56, 70, 101, 57), Color.parseColor("#466539"), Color.parseColor("#16180F"),
                    Color.parseColor("#16180F"), Color.argb(95, 243, 239, 226), Color.argb(72, 105, 138, 84),
                    Triple(22, 24, 15), 1f
                )
            } else {
                Pal(
                    Color.argb(72, 198, 213, 176), Color.parseColor("#C6D5B0"), Color.parseColor("#F3EFE2"),
                    Color.parseColor("#F3EFE2"), Color.argb(132, 255, 255, 255), Color.argb(92, 243, 239, 226),
                    Triple(243, 239, 226), 1f
                )
            }
        }

        /** يرسم نبضة ضوء مقفولة بدقة داخل نصف دائرة واحد (startDeg -> endDeg) بدون أي عبور للفتحتين. */
        private fun drawClampedArcPulse(
            canvas: Canvas,
            startDeg: Float,
            endDeg: Float,
            phase: Float,
            rgb: Triple<Int, Int, Int>,
            width: Float
        ) {
            val dir = if (endDeg >= startDeg) 1f else -1f
            val total = abs(endDeg - startDeg)
            val segLen = total * 0.45f
            val head = -segLen + phase * (total + segLen * 2f)
            val tail = head - segLen
            val cTail = max(0f, min(total, tail))
            val cHead = max(0f, min(total, head))
            if (cHead - cTail <= 0.6f) return

            val steps = 14
            strokePaint.strokeWidth = width
            strokePaint.shader = null
            for (i in 0 until steps) {
                val f0 = i.toFloat() / steps
                val f1 = (i + 1).toFloat() / steps
                val pos0 = cTail + (cHead - cTail) * f0
                val pos1 = cTail + (cHead - cTail) * f1
                val a0 = startDeg + dir * pos0
                val sweep = dir * (pos1 - pos0)
                val edgeFade = sin(((pos0 / total) * PI).toFloat()).coerceIn(0f, 1f)
                val comet = f0.pow(0.85f)
                val alpha = (comet * edgeFade * 1.15f * 255f).toInt().coerceIn(0, 255)
                if (alpha <= 1) continue
                strokePaint.color = Color.argb(alpha, rgb.first, rgb.second, rgb.third)
                canvas.drawArc(oval, a0, sweep, false, strokePaint)
            }
        }

        fun drawStatic(
            canvas: Canvas,
            sizePx: Float,
            progress: Float,
            mode: MeridianColorMode,
            cutoutColor: Int
        ) {
            drawMark(canvas, sizePx, progress, 0f, MeridianState.IDLE, mode, cutoutColor)
        }

        fun drawMark(
            canvas: Canvas,
            sizePx: Float,
            progress: Float,
            simTime: Float,
            state: MeridianState,
            mode: MeridianColorMode,
            cutoutColor: Int
        ) {
            val pal = palette(state, mode)
            val s = sizePx / 100f
            val p = progress.coerceIn(0f, 1f)
            val br = when (state) {
                MeridianState.PAUSED, MeridianState.IDLE, MeridianState.HOLD -> 0f
                MeridianState.BREAK -> 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))
                else -> 0.5f + 0.5f * sin(simTime * 1.9f)
            }

            canvas.save()
            canvas.scale(s, s)
            oval.set(19f, 19f, 81f, 81f) // مركز (50,50) ونصف قطر 31

            val alphaInt = (pal.alpha * 255f).toInt().coerceIn(0, 255)

            // 1. نصفي الدايرة (فتحتان فارغتان فوق 248..292 وتحت 68..112).
            strokePaint.shader = null
            strokePaint.color = pal.track
            strokePaint.strokeWidth = 4.6f
            strokePaint.alpha = (Color.alpha(pal.track) * pal.alpha).toInt().coerceIn(0, 255)
            canvas.drawArc(oval, -68f, 136f, false, strokePaint)
            canvas.drawArc(oval, 112f, 136f, false, strokePaint)

            // تكات أفقية خفيفة.
            if (mode != MeridianColorMode.INK_ON_CREAM && mode != MeridianColorMode.CREAM_ON_INK) {
                strokePaint.color = pal.main
                strokePaint.alpha = (alphaInt * 0.45f).toInt().coerceIn(0, 255)
                strokePaint.strokeWidth = 2.6f
                canvas.drawLine(13.5f, 50f, 18.5f, 50f, strokePaint)
                canvas.drawLine(81.5f, 50f, 86.5f, 50f, strokePaint)
            }

            // 2. مسار Flow (مقفول جوه كل نصف) أو تقدم الهدف.
            if (state == MeridianState.FLOW) {
                val ph = (simTime * 0.36f) % 1f
                drawClampedArcPulse(canvas, 68f, -68f, ph, pal.flowRgb, 4.9f)
                drawClampedArcPulse(canvas, 112f, 248f, ph, pal.flowRgb, 4.9f)
            } else if (p > 0.01f) {
                val sweep = 136f * p
                strokePaint.shader = LinearGradient(50f, 82f, 50f, 18f, pal.main, pal.tip, Shader.TileMode.CLAMP)
                strokePaint.strokeWidth = 4.8f
                strokePaint.alpha = alphaInt
                canvas.drawArc(oval, 112f, sweep, false, strokePaint)
                canvas.drawArc(oval, 68f, -sweep, false, strokePaint)
                strokePaint.shader = null
            }

            // 3. الإبرة العمودية المدبّبة.
            needlePath.reset()
            needlePath.moveTo(50f, 10f)
            needlePath.quadTo(53.1f, 48f, 50f, 90f)
            needlePath.quadTo(46.9f, 48f, 50f, 10f)
            needlePath.close()
            fillPaint.shader = LinearGradient(50f, 10f, 50f, 90f, pal.tip, pal.main, Shader.TileMode.CLAMP)
            fillPaint.alpha = alphaInt
            canvas.drawPath(needlePath, fillPaint)
            fillPaint.shader = null

            // 4. لؤلؤة الحضور.
            val py = when (state) {
                MeridianState.FLOW -> 50f - sin(simTime * 0.9f) * 10f
                MeridianState.HOLD -> 58f
                else -> 72f - p * 44f
            }

            if (Color.alpha(pal.glow) > 0 && (p > 0.92f || state == MeridianState.ACTIVE || state == MeridianState.BREAK || state == MeridianState.FLOW || state == MeridianState.HOLD)) {
                val hr = (if (p > 0.92f) 21f else 15f) + br * 4.5f
                fillPaint.shader = RadialGradient(50f, py, hr, pal.glow, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                fillPaint.alpha = alphaInt
                canvas.drawCircle(50f, py, hr, fillPaint)
                fillPaint.shader = null
            }

            fillPaint.color = cutoutColor
            fillPaint.alpha = 255
            canvas.drawCircle(50f, py, 10.6f, fillPaint)

            val pr = 7.3f + br * 0.6f
            fillPaint.color = pal.pearl
            fillPaint.alpha = alphaInt
            canvas.drawCircle(50f, py, pr, fillPaint)

            if (Color.alpha(pal.hi) > 0) {
                fillPaint.color = pal.hi
                fillPaint.alpha = (Color.alpha(pal.hi) * pal.alpha).toInt().coerceIn(0, 255)
                canvas.drawCircle(50f - pr * 0.28f, py - pr * 0.28f, pr * 0.27f, fillPaint)
            }

            canvas.restore()
        }
    }
}
