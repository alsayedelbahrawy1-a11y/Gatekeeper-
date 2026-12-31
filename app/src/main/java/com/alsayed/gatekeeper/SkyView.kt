package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/** كوكبة على السما: شكلها وموضعها وحجمها وعدد النجوم اللي امتلت. */
class SkyShape(
    val def: ConstellationDef,
    val filled: Int,
    val completed: Boolean,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float
)

/**
 * سماء النجوم: نقط ذهبية هندسية على خلفية غامقة، وخطوط رفيعة للكوكبات.
 * كل نجمة ليها موقع ثابت، ولمعانها بيتنفّس ببطء، والنجمة الجديدة بتعمل نبضة ذهبية أول ما تتولد.
 */
class SkyView(context: Context) : View(context) {

    private val stars = ArrayList<SkyStar>()
    private val shapes = ArrayList<SkyShape>()

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 0.7f)
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1.1f)
    }

    /** اللمعان المستمر: بيتقفل في المعاينات الصغيرة عشان البطارية. */
    var animateTwinkle: Boolean = true

    private var pulseStarId: String? = null
    private var pulseStartAt = 0L
    private val pulseDurationMs = 2600L

    fun setSky(list: List<SkyStar>, constellationShapes: List<SkyShape>, pulseNewest: Boolean = false) {
        stars.clear()
        stars.addAll(list)
        shapes.clear()
        shapes.addAll(constellationShapes)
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

    private fun goldColor(): Int = if (Ui.isLight) Color.parseColor("#8A6A2A") else Ui.GOLD

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (stars.isEmpty() && shapes.isEmpty()) return

        val now = SystemClock.uptimeMillis()
        val gold = goldColor()
        val gr = Color.red(gold)
        val gg = Color.green(gold)
        val gb = Color.blue(gold)

        for (shape in shapes) drawShape(canvas, shape, w, h, gr, gg, gb)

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
            haloPaint.color = Color.argb((18 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r * 3.6f, haloPaint)
            haloPaint.color = Color.argb((34 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r * 2.1f, haloPaint)
            corePaint.color = Color.argb((225 * twinkle).toInt(), gr, gg, gb)
            canvas.drawCircle(cx, cy, r, corePaint)
            corePaint.color = Color.argb((140 * twinkle).toInt(), 255, 250, 232)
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
                pulsePaint.color = Color.argb(alpha, gr, gg, gb)
                canvas.drawCircle(cx, cy, ringR, pulsePaint)
            }
        }

        if (animateTwinkle || pulseStarId != null) {
            postInvalidateDelayed(90L)
        }
    }

    private fun drawShape(canvas: Canvas, shape: SkyShape, w: Float, h: Float, gr: Int, gg: Int, gb: Int) {
        val def = shape.def
        val boxW = shape.w
        val boxH = shape.h
        val points = def.stars.map { (sx, sy) ->
            (shape.cx * w + (sx - 0.5f) * boxW * w) to (shape.cy * h + (sy - 0.5f) * boxH * h)
        }
        val filled = shape.filled.coerceIn(0, def.starCount)
        if (filled <= 0) return
        val lineAlpha = if (shape.completed) 96 else 64
        linePaint.color = Color.argb(lineAlpha, gr, gg, gb)
        for ((a, b) in def.lines) {
            if (a >= filled || b >= filled) continue
            val pa = points[a]
            val pb = points[b]
            canvas.drawLine(pa.first, pa.second, pb.first, pb.second, linePaint)
        }
        for (i in points.indices) {
            val p = points[i]
            val on = i < filled
            val r = if (shape.completed) Ui.dpf(context, 2.6f) else Ui.dpf(context, 2.2f)
            if (on) {
                haloPaint.color = Color.argb(30, gr, gg, gb)
                canvas.drawCircle(p.first, p.second, r * 3.2f, haloPaint)
                corePaint.color = Color.argb(235, gr, gg, gb)
                canvas.drawCircle(p.first, p.second, r, corePaint)
                corePaint.color = Color.argb(150, 255, 250, 232)
                canvas.drawCircle(p.first, p.second, r * 0.42f, corePaint)
            } else {
                corePaint.color = Color.argb(46, gr, gg, gb)
                canvas.drawCircle(p.first, p.second, r * 0.7f, corePaint)
            }
        }
    }
}
