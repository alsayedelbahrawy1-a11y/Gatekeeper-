package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * سماء النجوم: نقط ذهبية هندسية على خلفية غامقة، من غير أي رسم توضيحي.
 * كل نجمة ليها موقع ثابت، ولمعانها بيتنفّس ببطء، والنجمة الجديدة بتعمل نبضة ذهبية أول ما تتولد.
 */
class SkyView(context: Context) : View(context) {

    private val stars = ArrayList<SkyStar>()
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1.1f)
    }

    /** اللمعان المستمر: بيتقفل في المعاينات الصغيرة عشان البطارية. */
    var animateTwinkle: Boolean = true

    private var pulseStarId: String? = null
    private var pulseStartAt = 0L
    private val pulseDurationMs = 2600L

    fun setStars(list: List<SkyStar>, pulseNewest: Boolean = false) {
        stars.clear()
        stars.addAll(list)
        val newest = list.maxByOrNull { it.timestamp }
        if (pulseNewest && newest != null) {
            pulseStarId = newest.id
            pulseStartAt = SystemClock.uptimeMillis()
        }
        invalidate()
    }

    private fun phaseOf(id: String): Float {
        var h = 7
        for (ch in id) h = (h * 31 + ch.code) and 0x7fffffff
        return (h % 628) / 100f
    }

    private fun radiusPx(minutes: Int): Float {
        val extra = (minutes.coerceIn(1, 90) / 90f) * Ui.dpf(context, 1.5f)
        return Ui.dpf(context, 1.7f) + extra
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (stars.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val gold = if (Ui.isLight) Color.parseColor("#8A6A2A") else Ui.GOLD

        for (s in stars) {
            val cx = s.x * w
            val cy = s.y * h
            val r = radiusPx(s.minutes)
            val twinkle = if (animateTwinkle) {
                val ph = phaseOf(s.id) + now / 900f
                (0.78f + 0.22f * sin(ph)).coerceIn(0.5f, 1f)
            } else {
                0.9f
            }

            val gr = Color.red(gold)
            val gg = Color.green(gold)
            val gb = Color.blue(gold)
            haloPaint.color = Color.argb((22 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r * 3.6f, haloPaint)
            haloPaint.color = Color.argb((42 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r * 2.1f, haloPaint)

            corePaint.color = Color.argb((235 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r, corePaint)
            corePaint.color = Color.argb((150 * twinkle).toInt(), 255, 250, 232)
            canvas.drawCircle(cx, cy, r * 0.45f, corePaint)
        }

        val pulseId = pulseStarId
        if (pulseId != null) {
            val target = stars.firstOrNull { it.id == pulseId }
            val elapsed = now - pulseStartAt
            if (target == null || elapsed > pulseDurationMs) {
                pulseStarId = null
            } else {
                val frac = (elapsed.toFloat() / pulseDurationMs.toFloat()).coerceIn(0f, 1f)
                val cx = target.x * w
                val cy = target.y * h
                val ringR = radiusPx(target.minutes) * (1f + frac * 9f)
                val alpha = ((1f - frac) * 190f).toInt().coerceIn(0, 255)
                pulsePaint.color = Color.argb(alpha, Color.red(gold), Color.green(gold), Color.blue(gold))
                canvas.drawCircle(cx, cy, ringR, pulsePaint)
            }
        }

        if (animateTwinkle || pulseStarId != null) {
            postInvalidateDelayed(90L)
        }
    }
}
