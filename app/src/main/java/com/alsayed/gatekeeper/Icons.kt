package com.alsayed.gatekeeper

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

enum class IconKind {
    TODAY,
    STATS,
    APPS,
    FOCUS,
    SETTINGS,
    LOCK,
    CLOSE,
    ARROW_RIGHT,
    ARROW_UP,
    PAUSE,
    PLAY,
    CHECK,
    SEARCH,
    SHIELD,
    LAYERS,
    BATTERY,
    KEY,
    FLAME,
    SPARK,
    STAR,
    ROTATE,
    CHEVRON_RIGHT,
    GLOBE,
    CHAT,
    STOPWATCH,
    BELL,
    EYE,
    WAVE,
    SPEAKER,
    SPEAKER_OFF,
    RECEIPT,
    ARCHIVE_BOOK
}

object IconAnim {
    fun tapBounce(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        view.animate().cancel()
        val sx = ObjectAnimator.ofFloat(view, View.SCALE_X, 0.85f, 1.07f, 1f)
        val sy = ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.85f, 1.07f, 1f)
        AnimatorSet().apply {
            playTogether(sx, sy)
            duration = 320L
            interpolator = OvershootInterpolator(1.5f)
            start()
        }
    }
}

class VectorIconView(
    context: Context,
    private var kind: IconKind,
    private var tintColor: Int = Ui.TEXT,
    private var filled: Boolean = false,
    private var strokeDp: Float = 1.8f
) : View(context) {

    private var animProgress = 1f
    private var tabAnimator: ValueAnimator? = null

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val softFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun setState(
        kind: IconKind = this.kind,
        tintColor: Int = this.tintColor,
        filled: Boolean = this.filled,
        strokeDp: Float = this.strokeDp
    ) {
        this.kind = kind
        this.tintColor = tintColor
        this.filled = filled
        this.strokeDp = strokeDp
        invalidate()
    }

    fun playTabAnimation() {
        tabAnimator?.cancel()
        val durationMs = when (kind) {
            IconKind.TODAY -> 580L
            IconKind.STATS -> 540L
            IconKind.APPS -> 440L
            IconKind.FOCUS -> 620L
            IconKind.SETTINGS -> 520L
            else -> 320L
        }
        tabAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                animProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        tabAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun barWaveScale(t: Float, delayFrac: Float): Float {
        val local = ((t - delayFrac) / (1f - delayFrac)).coerceIn(0f, 1f)
        return when {
            local <= 0f || local >= 1f -> 1f
            local < 0.34f -> 1f - (local / 0.34f) * 0.68f
            local < 0.70f -> 0.32f + ((local - 0.34f) / 0.36f) * 0.90f
            else -> 1.22f - ((local - 0.70f) / 0.30f) * 0.22f
        }
    }

    private fun tilePopScale(t: Float, delayFrac: Float): Float {
        val local = ((t - delayFrac) / (1f - delayFrac)).coerceIn(0f, 1f)
        return when {
            local <= 0f || local >= 1f -> 1f
            local < 0.38f -> 1f - (local / 0.38f) * 0.42f
            local < 0.74f -> 0.58f + ((local - 0.38f) / 0.36f) * 0.58f
            else -> 1.16f - ((local - 0.74f) / 0.26f) * 0.16f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = w.coerceAtMost(h)
        if (size <= 0f) return

        val s = size / 24f
        val ox = (w - size) * 0.5f
        val oy = (h - size) * 0.5f
        val t = animProgress

        strokePaint.color = tintColor
        strokePaint.strokeWidth = strokeDp
        fillPaint.color = tintColor
        softFillPaint.color = Color.argb(56, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor))

        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(s, s)

        when (kind) {
            IconKind.TODAY -> {
                val angle = if (t < 1f) {
                    val overshoot = if (t < 0.65f) (t / 0.65f) * 382f else 382f - ((t - 0.65f) / 0.35f) * 22f
                    overshoot
                } else 0f
                val scl = if (t < 1f) {
                    if (t < 0.55f) 0.90f + (t / 0.55f) * 0.16f else 1.06f - ((t - 0.55f) / 0.45f) * 0.06f
                } else 1f
                canvas.save()
                canvas.scale(scl, scl, 12f, 12f)
                canvas.rotate(angle, 12f, 12f)
                if (filled) canvas.drawCircle(12f, 12f, 8.5f, softFillPaint)
                canvas.drawCircle(12f, 12f, 8.5f, strokePaint)
                canvas.drawLine(12f, 3.5f, 12f, 20.5f, strokePaint)
                if (filled) {
                    rect.set(3.5f, 3.5f, 20.5f, 20.5f)
                    canvas.drawArc(rect, 90f, 180f, true, fillPaint)
                }
                canvas.restore()
            }
            IconKind.STATS -> {
                val bars = arrayOf(
                    Triple(4f, 10.5f, 8.5f),
                    Triple(10.4f, 4.5f, 14.5f),
                    Triple(16.8f, 13f, 6f)
                )
                val delays = floatArrayOf(0f, 0.14f, 0.27f)
                for (i in bars.indices) {
                    val (bx, by, bh) = bars[i]
                    val sy = if (t < 1f) barWaveScale(t, delays[i]) else 1f
                    val drawH = (bh * sy).coerceAtLeast(2.2f)
                    val top = 19f - drawH
                    rect.set(bx, top, bx + 3.2f, 19f)
                    canvas.drawRoundRect(rect, 1.6f, 1.6f, fillPaint)
                }
            }
            IconKind.APPS -> {
                val boxes = arrayOf(
                    floatArrayOf(4f, 4f, 10.5f, 10.5f),
                    floatArrayOf(13.5f, 4f, 20f, 10.5f),
                    floatArrayOf(4f, 13.5f, 10.5f, 20f),
                    floatArrayOf(13.5f, 13.5f, 20f, 20f)
                )
                val delays = floatArrayOf(0f, 0.10f, 0.20f, 0.30f)
                for (i in boxes.indices) {
                    val b = boxes[i]
                    val cx = (b[0] + b[2]) * 0.5f
                    val cy = (b[1] + b[3]) * 0.5f
                    val sc = if (t < 1f) tilePopScale(t, delays[i]) else 1f
                    canvas.save()
                    canvas.scale(sc, sc, cx, cy)
                    rect.set(b[0], b[1], b[2], b[3])
                    if (filled) canvas.drawRoundRect(rect, 2f, 2f, softFillPaint)
                    canvas.drawRoundRect(rect, 2f, 2f, strokePaint)
                    canvas.restore()
                }
            }
            IconKind.FOCUS, IconKind.STOPWATCH -> {
                val crownY = if (t < 1f) {
                    if (t < 0.25f) (t / 0.25f) * 1.8f else if (t < 0.5f) (1f - (t - 0.25f) / 0.25f) * 1.8f else 0f
                } else 0f
                val handAngle = if (t < 1f) {
                    if (t < 0.78f) (t / 0.78f) * 380f else 380f - ((t - 0.78f) / 0.22f) * 20f
                } else 0f
                canvas.drawLine(9.5f, 2.5f + crownY, 14.5f, 2.5f + crownY, strokePaint)
                if (filled) canvas.drawCircle(12f, 13f, 7.5f, softFillPaint)
                canvas.drawCircle(12f, 13f, 7.5f, strokePaint)
                canvas.save()
                canvas.rotate(handAngle, 12f, 13f)
                canvas.drawLine(12f, 13f, 12f, 9.1f, strokePaint)
                canvas.drawLine(12f, 13f, 14.6f, 14.5f, strokePaint)
                canvas.restore()
                canvas.drawCircle(12f, 13f, 1.1f, fillPaint)
            }
            IconKind.SETTINGS -> {
                val angle = if (t < 1f) t * 60f else 0f
                canvas.save()
                canvas.rotate(angle, 12f, 12f)
                path.reset()
                path.moveTo(19.4f, 15f)
                path.cubicTo(19.6f, 15.6f, 19.7f, 16.3f, 19.9f, 16.9f)
                path.lineTo(17.1f, 19.7f)
                path.cubicTo(16.5f, 19.4f, 15.8f, 19.2f, 15.2f, 19.4f)
                path.cubicTo(14.5f, 19.7f, 14.1f, 20.3f, 14.0f, 21f)
                path.lineTo(10.0f, 21f)
                path.cubicTo(9.9f, 20.3f, 9.5f, 19.7f, 8.8f, 19.4f)
                path.cubicTo(8.2f, 19.2f, 7.5f, 19.4f, 6.9f, 19.7f)
                path.lineTo(4.1f, 16.9f)
                path.cubicTo(4.4f, 16.3f, 4.6f, 15.6f, 4.4f, 15f)
                path.cubicTo(4.1f, 14.3f, 3.5f, 13.9f, 2.8f, 13.8f)
                path.lineTo(2.8f, 9.8f)
                path.cubicTo(3.5f, 9.7f, 4.1f, 9.3f, 4.4f, 8.6f)
                path.cubicTo(4.6f, 8.0f, 4.4f, 7.3f, 4.1f, 6.7f)
                path.lineTo(6.9f, 3.9f)
                path.cubicTo(7.5f, 4.2f, 8.2f, 4.4f, 8.8f, 4.2f)
                path.cubicTo(9.5f, 3.9f, 9.9f, 3.3f, 10.0f, 2.6f)
                path.lineTo(14.0f, 2.6f)
                path.cubicTo(14.1f, 3.3f, 14.5f, 3.9f, 15.2f, 4.2f)
                path.cubicTo(15.8f, 4.4f, 16.5f, 4.2f, 17.1f, 3.9f)
                path.lineTo(19.9f, 6.7f)
                path.cubicTo(19.6f, 7.3f, 19.4f, 8.0f, 19.6f, 8.6f)
                path.cubicTo(19.9f, 9.3f, 20.5f, 9.7f, 21.2f, 9.8f)
                path.lineTo(21.2f, 13.8f)
                path.cubicTo(20.5f, 13.9f, 19.9f, 14.3f, 19.4f, 15f)
                path.close()
                if (filled) canvas.drawPath(path, softFillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(12f, 11.8f, 3.2f, strokePaint)
                canvas.restore()
            }
            IconKind.LOCK -> {
                rect.set(4.5f, 11f, 19.5f, 20.5f)
                canvas.drawRoundRect(rect, 2f, 2f, strokePaint)
                rect.set(8f, 3.5f, 16f, 12.5f)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
                canvas.drawLine(8f, 8f, 8f, 11f, strokePaint)
                canvas.drawLine(16f, 8f, 16f, 11f, strokePaint)
            }
            IconKind.CLOSE -> {
                canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, strokePaint)
                canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, strokePaint)
            }
            IconKind.ARROW_RIGHT -> {
                canvas.drawLine(5f, 12f, 19f, 12f, strokePaint)
                canvas.drawLine(13f, 6f, 19f, 12f, strokePaint)
                canvas.drawLine(13f, 18f, 19f, 12f, strokePaint)
            }
            IconKind.ARROW_UP -> {
                canvas.drawLine(12f, 19f, 12f, 5f, strokePaint)
                canvas.drawLine(6f, 11f, 12f, 5f, strokePaint)
                canvas.drawLine(18f, 11f, 12f, 5f, strokePaint)
            }
            IconKind.PAUSE -> {
                rect.set(6f, 5f, 10.2f, 19f)
                canvas.drawRoundRect(rect, 1.4f, 1.4f, fillPaint)
                rect.set(13.8f, 5f, 18f, 19f)
                canvas.drawRoundRect(rect, 1.4f, 1.4f, fillPaint)
            }
            IconKind.PLAY -> {
                path.reset()
                path.moveTo(8f, 5.5f)
                path.lineTo(8f, 18.5f)
                path.lineTo(19f, 12f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            IconKind.CHECK -> {
                path.reset()
                path.moveTo(5f, 12.8f)
                path.lineTo(9.5f, 17.2f)
                path.lineTo(19f, 7.2f)
                canvas.drawPath(path, strokePaint)
            }
            IconKind.SEARCH -> {
                canvas.drawCircle(11f, 11f, 6.8f, strokePaint)
                canvas.drawLine(16.2f, 16.2f, 20f, 20f, strokePaint)
            }
            IconKind.SHIELD -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(19f, 6f)
                path.lineTo(19f, 11f)
                path.cubicTo(19f, 15.5f, 16f, 19.2f, 12f, 21f)
                path.cubicTo(8f, 19.2f, 5f, 15.5f, 5f, 11f)
                path.lineTo(5f, 6f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconKind.LAYERS -> {
                path.reset()
                path.moveTo(12f, 4f)
                path.lineTo(20.5f, 8.5f)
                path.lineTo(12f, 13f)
                path.lineTo(3.5f, 8.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(3.5f, 13.5f)
                path.lineTo(12f, 18f)
                path.lineTo(20.5f, 13.5f)
                canvas.drawPath(path, strokePaint)
            }
            IconKind.BATTERY -> {
                rect.set(2.5f, 7f, 19.5f, 17f)
                canvas.drawRoundRect(rect, 2f, 2f, strokePaint)
                canvas.drawLine(22f, 10.5f, 22f, 13.5f, strokePaint)
                canvas.drawLine(6f, 12f, 12f, 12f, strokePaint)
            }
            IconKind.KEY -> {
                canvas.drawCircle(8f, 15f, 4f, strokePaint)
                canvas.drawLine(10.85f, 12.15f, 20f, 3f, strokePaint)
                canvas.drawLine(16f, 7f, 19f, 10f, strokePaint)
            }
            IconKind.FLAME -> {
                path.reset()
                path.moveTo(12f, 2.5f)
                path.cubicTo(12.5f, 6f, 16f, 7.5f, 16f, 11.5f)
                path.cubicTo(16f, 14f, 14.3f, 16f, 12f, 16f)
                path.cubicTo(9.7f, 16f, 8f, 14f, 8f, 11.5f)
                path.cubicTo(8f, 9.5f, 9f, 8f, 10f, 7f)
                path.cubicTo(10.3f, 8.5f, 11.5f, 9f, 12f, 9f)
                path.cubicTo(12f, 6.5f, 11.5f, 4.5f, 12f, 2.5f)
                path.close()
                canvas.save()
                canvas.translate(0f, 3.2f)
                canvas.drawPath(path, strokePaint)
                canvas.restore()
            }
            IconKind.SPARK -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(14f, 9f)
                path.lineTo(20f, 11f)
                path.lineTo(14f, 13f)
                path.lineTo(12f, 19f)
                path.lineTo(10f, 13f)
                path.lineTo(4f, 11f)
                path.lineTo(10f, 9f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconKind.STAR -> {
                path.reset()
                path.moveTo(12f, 3.5f)
                path.lineTo(14.5f, 9f)
                path.lineTo(20.5f, 9.6f)
                path.lineTo(16f, 13.7f)
                path.lineTo(17.3f, 19.6f)
                path.lineTo(12f, 16.5f)
                path.lineTo(6.7f, 19.6f)
                path.lineTo(8f, 13.7f)
                path.lineTo(3.5f, 9.6f)
                path.lineTo(9.5f, 9f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconKind.BELL -> {
                path.reset()
                path.moveTo(5.8f, 17.4f)
                path.cubicTo(7.6f, 16.1f, 7.5f, 13.1f, 7.5f, 11.2f)
                path.cubicTo(7.5f, 8.4f, 9.4f, 6.6f, 12f, 6.6f)
                path.cubicTo(14.6f, 6.6f, 16.5f, 8.4f, 16.5f, 11.2f)
                path.cubicTo(16.5f, 13.1f, 16.4f, 16.1f, 18.2f, 17.4f)
                path.close()
                if (filled) canvas.drawPath(path, softFillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(10.3f, 20f, 13.7f, 20f, strokePaint)
                canvas.drawLine(12f, 3.6f, 12f, 6.6f, strokePaint)
            }
            IconKind.ROTATE -> {
                rect.set(4.5f, 4.5f, 19.5f, 19.5f)
                canvas.drawArc(rect, -60f, 300f, false, strokePaint)
                path.reset()
                path.moveTo(3.5f, 3.5f)
                path.lineTo(3.5f, 8.5f)
                path.lineTo(8.5f, 8.5f)
                canvas.drawPath(path, strokePaint)
            }
            IconKind.CHEVRON_RIGHT -> {
                path.reset()
                path.moveTo(9f, 6f)
                path.lineTo(15f, 12f)
                path.lineTo(9f, 18f)
                canvas.drawPath(path, strokePaint)
            }
            IconKind.GLOBE -> {
                canvas.drawCircle(12f, 12f, 8.5f, strokePaint)
                canvas.drawLine(3.5f, 12f, 20.5f, 12f, strokePaint)
                rect.set(8.3f, 3.5f, 15.7f, 20.5f)
                canvas.drawOval(rect, strokePaint)
            }
            IconKind.CHAT -> {
                path.reset()
                path.moveTo(4f, 5f)
                path.lineTo(20f, 5f)
                path.lineTo(20f, 16f)
                path.lineTo(8f, 16f)
                path.lineTo(4f, 20f)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconKind.EYE -> {
                path.reset()
                path.moveTo(2.6f, 12f)
                path.cubicTo(5.6f, 7.4f, 8.7f, 5.6f, 12f, 5.6f)
                path.cubicTo(15.3f, 5.6f, 18.4f, 7.4f, 21.4f, 12f)
                path.cubicTo(18.4f, 16.6f, 15.3f, 18.4f, 12f, 18.4f)
                path.cubicTo(8.7f, 18.4f, 5.6f, 16.6f, 2.6f, 12f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(12f, 12f, 3.1f, strokePaint)
            }
            IconKind.WAVE -> {
                path.reset()
                path.moveTo(3f, 9.5f)
                path.cubicTo(6f, 6.5f, 9f, 6.5f, 12f, 9.5f)
                path.cubicTo(15f, 12.5f, 18f, 12.5f, 21f, 9.5f)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(3f, 15.2f)
                path.cubicTo(6f, 12.2f, 9f, 12.2f, 12f, 15.2f)
                path.cubicTo(15f, 18.2f, 18f, 18.2f, 21f, 15.2f)
                canvas.drawPath(path, strokePaint)
            }
            IconKind.SPEAKER -> {
                path.reset()
                path.moveTo(4f, 9.5f)
                path.lineTo(8f, 9.5f)
                path.lineTo(12.5f, 5.5f)
                path.lineTo(12.5f, 18.5f)
                path.lineTo(8f, 14.5f)
                path.lineTo(4f, 14.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                rect.set(13.2f, 8.8f, 17.6f, 15.2f)
                canvas.drawArc(rect, -52f, 104f, false, strokePaint)
                rect.set(13.8f, 6.0f, 20.6f, 18.0f)
                canvas.drawArc(rect, -50f, 100f, false, strokePaint)
            }
            IconKind.SPEAKER_OFF -> {
                path.reset()
                path.moveTo(4f, 9.5f)
                path.lineTo(8f, 9.5f)
                path.lineTo(12.5f, 5.5f)
                path.lineTo(12.5f, 18.5f)
                path.lineTo(8f, 14.5f)
                path.lineTo(4f, 14.5f)
                path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(15.5f, 9.5f, 20.5f, 14.5f, strokePaint)
                canvas.drawLine(20.5f, 9.5f, 15.5f, 14.5f, strokePaint)
            }
            IconKind.RECEIPT -> {
                path.reset()
                path.moveTo(6f, 3.2f)
                path.lineTo(18f, 3.2f)
                path.lineTo(18f, 20.6f)
                path.lineTo(15.5f, 18.8f)
                path.lineTo(13.2f, 20.6f)
                path.lineTo(12f, 18.8f)
                path.lineTo(10.8f, 20.6f)
                path.lineTo(8.5f, 18.8f)
                path.lineTo(6f, 20.6f)
                path.close()
                if (filled) canvas.drawPath(path, softFillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(9f, 8.2f, 15f, 8.2f, strokePaint)
                canvas.drawLine(9f, 11.8f, 15f, 11.8f, strokePaint)
                canvas.drawLine(9f, 15.4f, 12.8f, 15.4f, strokePaint)
            }
            IconKind.ARCHIVE_BOOK -> {
                rect.set(5f, 3.2f, 19f, 20.8f)
                if (filled) canvas.drawRoundRect(rect, 2f, 2f, softFillPaint)
                canvas.drawRoundRect(rect, 2f, 2f, strokePaint)
                canvas.drawLine(8.8f, 3.2f, 8.8f, 20.8f, strokePaint)
                canvas.drawLine(11.4f, 8.4f, 16.2f, 8.4f, strokePaint)
                canvas.drawLine(11.4f, 12f, 15.2f, 12f, strokePaint)
            }
        }

        canvas.restore()
    }
}
