package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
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
 * Sovereign Shield (1B) mark supporting all 8 states:
 * IDLE / PROGRESS / ACTIVE / PAUSED / FLOW (organic traveling comet locked inside each blade) /
 * BREAK (8s breathing shield expansion) / HOLD (terracotta red) / COMPLETE (green aura).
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

    /**
     * كاش للتدرّجات الثابتة (الشعار مرسوم بإحداثيات ثابتة والتكبير على الكانفس)،
     * بدل ما نبني كائن جديد كل فريم.
     */
    private val gradCache = HashMap<String, Shader>()

    private fun cachedLinear(key: String, top: Int, bottom: Int): Shader {
        gradCache[key]?.let { return it }
        if (gradCache.size > 32) gradCache.clear()
        val g = LinearGradient(50f, 15.5f, 50f, 77f, top, bottom, Shader.TileMode.CLAMP)
        gradCache[key] = g
        return g
    }

    private fun cachedRadial(key: String, cx: Float, cy: Float, r: Float, colors: IntArray, stops: FloatArray?): Shader {
        gradCache[key]?.let { return it }
        if (gradCache.size > 32) gradCache.clear()
        val g = RadialGradient(cx, cy, r.coerceAtLeast(1f), colors, stops, Shader.TileMode.CLAMP)
        gradCache[key] = g
        return g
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
        canvas.save()
        canvas.translate(ox, oy)
        drawMark(canvas, size, progress, simTime, state, resolvedMode)
        canvas.restore()
    }

    companion object {
        private val leftPath = Path().apply {
            moveTo(42.0f, 76.5f)
            cubicTo(16.5f, 62.0f, 16.5f, 30.0f, 42.0f, 15.5f)
            cubicTo(26.5f, 31.5f, 26.5f, 60.5f, 42.0f, 76.5f)
            close()
        }
        private val rightPath = Path().apply {
            moveTo(58.0f, 76.5f)
            cubicTo(83.5f, 62.0f, 83.5f, 30.0f, 58.0f, 15.5f)
            cubicTo(73.5f, 31.5f, 73.5f, 60.5f, 58.0f, 76.5f)
            close()
        }
        private val torsoPath = Path().apply {
            moveTo(50f, 43.0f)
            cubicTo(57.4f, 46.2f, 56.6f, 61.0f, 50f, 77.0f)
            cubicTo(43.4f, 61.0f, 42.6f, 46.2f, 50f, 43.0f)
            close()
        }

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val cometPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        private fun cubic(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
            val u = 1f - t
            return u * u * u * p0 + 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t * p3
        }

        /** Centerline point along the left crescent blade for t in [0..1] (bottom tip -> top tip). */
        private fun leftBladeCenterX(t: Float): Float =
            0.5f * (cubic(42.0f, 16.5f, 16.5f, 42.0f, t) + cubic(42.0f, 26.5f, 26.5f, 42.0f, t))

        private fun leftBladeCenterY(t: Float): Float =
            0.5f * (cubic(76.5f, 62.0f, 30.0f, 15.5f, t) + cubic(76.5f, 60.5f, 31.5f, 15.5f, t))

        private data class Pal(
            val topCol: Int,
            val botCol: Int,
            val pearl: Int,
            val glow: Int,
            val flowCore: Int,
            val flowEdge: Int,
            val alpha: Float
        )

        private fun palette(state: MeridianState, mode: MeridianColorMode): Pal {
            if (mode == MeridianColorMode.INK_ON_CREAM) {
                val ink = Color.parseColor("#16180F")
                return Pal(ink, ink, ink, Color.TRANSPARENT, ink, ink, 1f)
            }
            if (mode == MeridianColorMode.CREAM_ON_INK) {
                val cream = Color.parseColor("#F3EFE2")
                return Pal(cream, cream, cream, Color.TRANSPARENT, cream, cream, 1f)
            }
            val light = mode == MeridianColorMode.LIGHT
            if (state == MeridianState.HOLD) {
                return if (light) {
                    Pal(
                        Color.parseColor("#C46358"), Color.parseColor("#B5544A"),
                        Color.parseColor("#B5544A"), Color.argb(66, 181, 84, 74),
                        Color.parseColor("#B5544A"), Color.TRANSPARENT, 1f
                    )
                } else {
                    Pal(
                        Color.parseColor("#E0877D"), Color.parseColor("#B5544A"),
                        Color.parseColor("#F2DAD7"), Color.argb(92, 224, 135, 125),
                        Color.parseColor("#F2DAD7"), Color.TRANSPARENT, 1f
                    )
                }
            }
            if (state == MeridianState.COMPLETE) {
                return if (light) {
                    Pal(
                        Color.parseColor("#4C7534"), Color.parseColor("#2F5220"),
                        Color.parseColor("#3D6B2A"), Color.argb(92, 76, 117, 52),
                        Color.parseColor("#4C7534"), Color.TRANSPARENT, 1f
                    )
                } else {
                    Pal(
                        Color.parseColor("#DCEFD0"), Color.parseColor("#8FB56A"),
                        Color.parseColor("#F5FBF0"), Color.argb(122, 143, 181, 106),
                        Color.parseColor("#F5FBF0"), Color.TRANSPARENT, 1f
                    )
                }
            }
            if (state == MeridianState.PAUSED) {
                return if (light) {
                    Pal(
                        Color.parseColor("#6B7264"), Color.parseColor("#53594C"),
                        Color.parseColor("#53594C"), Color.TRANSPARENT,
                        Color.parseColor("#53594C"), Color.TRANSPARENT, 0.72f
                    )
                } else {
                    Pal(
                        Color.parseColor("#959E8E"), Color.parseColor("#757E6F"),
                        Color.parseColor("#CBD0C6"), Color.TRANSPARENT,
                        Color.parseColor("#CBD0C6"), Color.TRANSPARENT, 0.72f
                    )
                }
            }
            return if (light) {
                Pal(
                    Color.parseColor("#3B5730"), Color.parseColor("#24381C"),
                    Color.parseColor("#446437"), Color.argb(64, 68, 100, 55),
                    Color.parseColor("#648F4E"), Color.argb(0, 68, 100, 55), 1f
                )
            } else {
                Pal(
                    Color.parseColor("#E4EED5"), Color.parseColor("#8FA87A"),
                    Color.parseColor("#F3EFE2"), Color.argb(96, 243, 239, 226),
                    Color.parseColor("#FFFEF6"), Color.argb(0, 198, 213, 176), 1f
                )
            }
        }

        fun drawStatic(
            canvas: Canvas,
            sizePx: Float,
            progress: Float,
            mode: MeridianColorMode,
            @Suppress("UNUSED_PARAMETER") cutoutColor: Int = Color.TRANSPARENT
        ) {
            drawMark(canvas, sizePx, progress, 0f, MeridianState.IDLE, mode)
        }

        fun drawMark(
            canvas: Canvas,
            sizePx: Float,
            progress: Float,
            simTime: Float,
            state: MeridianState,
            mode: MeridianColorMode,
            @Suppress("UNUSED_PARAMETER") cutoutColor: Int = Color.TRANSPARENT
        ) {
            val pal = palette(state, mode)
            val s = sizePx / 100f
            val p = progress.coerceIn(0f, 1f)

            canvas.save()
            canvas.scale(s, s)
            canvas.translate(50f, 50f)
            canvas.scale(0.92f, 0.92f)
            canvas.translate(-50f, -46f)

            val baseAlpha = (pal.alpha * 255f).toInt().coerceIn(0, 255)
            val shieldSpread = when (state) {
                MeridianState.BREAK -> {
                    val b = 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))
                    1.6f + b * 1.4f
                }
                MeridianState.HOLD -> -1.4f
                else -> 0f
            }

            val pearlY = if (state == MeridianState.FLOW) {
                32.0f + sin(simTime * 1.2f) * 2.0f
            } else {
                32.0f
            }

            val showAura = Color.alpha(pal.glow) > 0 && (
                state == MeridianState.ACTIVE ||
                    state == MeridianState.BREAK ||
                    state == MeridianState.FLOW ||
                    state == MeridianState.HOLD ||
                    state == MeridianState.COMPLETE ||
                    p >= 0.90f
                )
            if (showAura) {
                val (haloR, haloAlpha) = when (state) {
                    MeridianState.BREAK -> {
                        val b = 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))
                        (14f + b * 9f) to (0.16f + b * 0.18f)
                    }
                    MeridianState.COMPLETE -> {
                        val b = 0.5f + 0.5f * sin(simTime * 1.6f)
                        (16f + b * 9f) to (0.24f + b * 0.16f)
                    }
                    MeridianState.HOLD -> {
                        val b = 0.5f + 0.5f * sin(simTime * 1.4f)
                        (13f + b * 3f) to (0.18f + b * 0.09f)
                    }
                    else -> {
                        val b = 0.5f + 0.5f * sin(simTime * 2.1f)
                        (13f + b * 7f) to (0.15f + b * 0.15f)
                    }
                }
                haloPaint.shader = cachedRadial(
                    "halo:$state:${(haloR * 2f).roundToInt()}:${pearlY.roundToInt()}",
                    50f, pearlY, haloR,
                    intArrayOf(pal.glow, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                haloPaint.alpha = (haloAlpha * pal.alpha * 255f).toInt().coerceIn(0, 255)
                canvas.drawCircle(50f, pearlY, haloR, haloPaint)
                haloPaint.shader = null
            }

            fillPaint.shader = cachedLinear("shield:${pal.topCol}:${pal.botCol}", pal.topCol, pal.botCol)
            val shieldAlpha = if (state == MeridianState.FLOW) {
                (baseAlpha * 0.42f).toInt().coerceIn(0, 255)
            } else {
                baseAlpha
            }
            fillPaint.alpha = shieldAlpha

            val phase = (simTime * 0.42f) % 1f
            val cometFade = sin(phase * PI.toFloat()).coerceIn(0f, 1f)
            val cometAlpha = (baseAlpha * cometFade).toInt().coerceIn(0, 255)

            // Left blade
            canvas.save()
            if (shieldSpread != 0f) canvas.translate(-shieldSpread, 0f)
            canvas.drawPath(leftPath, fillPaint)
            if (state == MeridianState.FLOW && cometAlpha > 1) {
                val cxL = leftBladeCenterX(phase)
                val cyL = leftBladeCenterY(phase)
                canvas.save()
                canvas.clipPath(leftPath)
                cometPaint.shader = RadialGradient(
                    cxL, cyL, 19f,
                    intArrayOf(pal.flowCore, pal.flowEdge),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                cometPaint.alpha = cometAlpha
                canvas.drawCircle(cxL, cyL, 19f, cometPaint)
                canvas.restore()
            }
            canvas.restore()

            // Right blade (symmetrical opposite arc travel)
            canvas.save()
            if (shieldSpread != 0f) canvas.translate(shieldSpread, 0f)
            canvas.drawPath(rightPath, fillPaint)
            if (state == MeridianState.FLOW && cometAlpha > 1) {
                val tR = 1f - phase
                val cxR = 100f - leftBladeCenterX(tR)
                val cyR = leftBladeCenterY(tR)
                canvas.save()
                canvas.clipPath(rightPath)
                cometPaint.shader = RadialGradient(
                    cxR, cyR, 19f,
                    intArrayOf(pal.flowCore, pal.flowEdge),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                cometPaint.alpha = cometAlpha
                canvas.drawCircle(cxR, cyR, 19f, cometPaint)
                canvas.restore()
            }
            canvas.restore()
            cometPaint.shader = null

            // Central Precision Monolith torso & porcelain pearl
            fillPaint.alpha = baseAlpha
            val figShiftY = if (state == MeridianState.FLOW) sin(simTime * 1.2f) * 2.0f else 0f
            canvas.save()
            if (figShiftY != 0f) canvas.translate(0f, figShiftY)
            canvas.drawPath(torsoPath, fillPaint)
            fillPaint.shader = null
            fillPaint.color = pal.pearl
            fillPaint.alpha = baseAlpha
            canvas.drawCircle(50f, 32.0f, 7.0f, fillPaint)
            canvas.restore()

            canvas.restore()
        }
    }
}
