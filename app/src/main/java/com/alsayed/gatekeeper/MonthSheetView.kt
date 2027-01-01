package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import java.util.Locale

/**
 * لوحة الشهر: ٣١ يوم × ٢٤ ساعة، كل جلسة حقيقية خط في خليتها.
 * الضغط على أي خط بيرجّع الجلسة نفسها لصاحبها.
 */
class MonthSheetView(context: Context) : View(context) {

    data class Mark(
        val sessionId: String,
        val day: Int,
        val hour: Int,
        val minutes: Int,
        val holds: Int,
        val passes: Int,
        val partial: Boolean,
        val task: String
    )

    private var marks: List<Mark> = emptyList()
    private var monthLabel: String = ""
    var onMark: ((Mark) -> Unit)? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1AFFFFFF
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 0.75f).coerceAtLeast(1f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF6E6A61.toInt()
        textSize = Ui.dpf(context, 11f)
        typeface = android.graphics.Typeface.MONOSPACE
    }

    fun setMonth(context: Context, monthKey: String) {
        monthLabel = monthKey
        marks = load(context, monthKey)
        invalidate()
    }

    private fun load(context: Context, monthKey: String): List<Mark> {
        val cal = Calendar.getInstance()
        val parsed = try {
            java.text.SimpleDateFormat("yyyy-MM", Locale.US).parse(monthKey)
        } catch (_: Throwable) {
            null
        } ?: return emptyList()
        cal.time = parsed
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val dates = HashSet<String>(days)
        for (d in 1..days) dates.add(String.format(Locale.US, "%s-%02d", monthKey, d))
        val prevCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        val checkDates = HashSet<String>(dates.size + 1).apply {
            addAll(dates)
            add(java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(prevCal.time))
        }
        val sessions = try {
            HistoryStore.sessionsForDates(context, dates)
        } catch (_: Throwable) {
            return emptyList()
        }
        if (sessions.isEmpty()) return emptyList()
        val allChecks = try {
            HistoryStore.checkInsForDates(context, checkDates)
        } catch (_: Throwable) {
            emptyList()
        }
        val out = ArrayList<Mark>(sessions.size)
        for (s in sessions) {
            if (s.minutes <= 0) continue
            val endMs = s.timestamp
            val startMs = endMs - s.minutes * 60_000L
            var holds = 0
            var passes = 0
            for (c in allChecks) {
                if (c.timestamp < startMs || c.timestamp > endMs) continue
                if (c.decision == "YES") passes++ else holds++
            }
            val sc = Calendar.getInstance().apply { timeInMillis = startMs }
            val day = sc.get(Calendar.DAY_OF_MONTH)
            val hour = sc.get(Calendar.HOUR_OF_DAY)
            out.add(Mark(s.id, day, hour, s.minutes, holds, passes, s.partial, s.task))
        }
        return out
    }

    private fun cellW(w: Float): Float = w / DAYS
    private fun cellH(w: Float): Float = (w / DAYS) * 0.94f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        if (w <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val h = (cellH(w.toFloat()) * HOURS).toInt() + 2
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val cw = cellW(w)
        val ch = cellH(w)
        val gridTop = 0f
        canvas.drawColor(0xFF0B0B0C.toInt())
        for (d in 0..DAYS) {
            val x = d * cw
            canvas.drawLine(x, gridTop, x, gridTop + ch * HOURS, gridPaint)
        }
        for (h in 0..HOURS) {
            val y = gridTop + h * ch
            canvas.drawLine(0f, y, cw * DAYS, y, gridPaint)
        }
        val rect = RectF()
        for (m in marks) {
            if (m.day < 1 || m.day > DAYS || m.hour < 0 || m.hour >= HOURS) continue
            barPaint.color = when {
                m.passes > 0 -> 0xFF8E8878.toInt()
                m.holds >= 2 -> 0xFFC9A24A.toInt()
                else -> 0xFF9FB6A0.toInt()
            }
            val left = (m.day - 1) * cw + cw * 0.18f
            val top = gridTop + m.hour * ch + ch * 0.18f
            rect.set(left, top, left + cw * 0.64f, top + ch * 0.64f)
            canvas.drawRoundRect(rect, cw * 0.16f, cw * 0.16f, barPaint)
        }
        if (marks.isEmpty()) {
            labelPaint.textSize = (cw * 1.6f).coerceIn(16f, 26f)
            canvas.drawText("no sessions in $monthLabel", cw * 0.6f, ch * HOURS / 2f, labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val cw = cellW(width.toFloat())
        val ch = cellH(width.toFloat())
        val day = (event.x / cw).toInt() + 1
        val hour = (event.y / ch).toInt()
        if (day < 1 || day > DAYS || hour < 0 || hour >= HOURS) return true
        val hit = marks.firstOrNull { it.day == day && it.hour == hour }
        if (hit != null) {
            onMark?.invoke(hit)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    companion object {
        private const val DAYS = 31
        private const val HOURS = 24
    }
}
