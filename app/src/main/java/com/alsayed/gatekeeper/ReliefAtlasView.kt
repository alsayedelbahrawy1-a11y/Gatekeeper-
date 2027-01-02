package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

class ReliefAtlasView(context: Context) : View(context) {

    private var currentRelief: WeeklyRelief? = null

    fun setRelief(relief: WeeklyRelief) {
        currentRelief = relief
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = currentRelief ?: return
        drawRelief(canvas, r, width.toFloat(), height.toFloat(), resources.displayMetrics.density)
    }

    companion object {
        fun drawRelief(
            canvas: Canvas,
            relief: WeeklyRelief,
            w: Float,
            h: Float,
            density: Float = 1f
        ) {
            if (w <= 0f || h <= 0f) return
            val d = density.coerceAtLeast(1f)
            val isLight = Ui.isLight
            val isGold = relief.allGoalClean
            val bg = when {
                isGold -> Color.parseColor("#14160E")
                isLight -> Color.parseColor("#FAF8F1")
                else -> Color.parseColor("#10130F")
            }
            val lineCol = when {
                isGold -> Color.parseColor("#E2BE78")
                isLight -> Color.parseColor("#3D5E31")
                else -> Color.parseColor("#C6D5B0")
            }
            val faultCol = Color.parseColor("#D99B66")
            val textCol = when {
                isGold -> Color.argb(190, 226, 190, 120)
                isLight -> Color.argb(160, 22, 24, 15)
                else -> Color.argb(160, 242, 241, 232)
            }

            canvas.drawColor(bg)

            val padX = 14f * d
            val topY = 22f * d
            val botY = h - 24f * d
            val usableW = w - padX * 2f

            val gridP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) Color.argb(18, 22, 24, 15) else Color.argb(18, 242, 241, 232)
                strokeWidth = 0.8f * d
            }
            listOf(0, 6, 12, 18, 23).forEach { hour ->
                val x = padX + (hour / 23f) * usableW
                canvas.drawLine(x, topY, x, botY, gridP)
            }

            val maxFocus = relief.focusByHour.maxOrNull()?.toFloat()?.coerceAtLeast(30f) ?: 30f
            val smooth = FloatArray(24) { i ->
                val p = relief.focusByHour[(i + 23) % 24].toFloat()
                val c = relief.focusByHour[i].toFloat()
                val n = relief.focusByHour[(i + 1) % 24].toFloat()
                (p * 0.22f + c * 0.56f + n * 0.22f) / maxFocus
            }

            val layers = 9
            val p = Path()
            val contourP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            for (l in 0 until layers) {
                val f = l / (layers - 1f)
                val baseElevation = botY - f * (botY - topY) * 0.22f
                val amplitude = (botY - topY) * 0.68f * (0.35f + 0.65f * sin(f * PI.toFloat()))
                p.reset()
                for (hour in 0 until 24) {
                    val x = padX + (hour / 23f) * usableW
                    val y = baseElevation - smooth[hour] * amplitude
                    if (hour == 0) p.moveTo(x, y)
                    else {
                        val px = padX + ((hour - 1) / 23f) * usableW
                        val py = baseElevation - smooth[hour - 1] * amplitude
                        val mx = (px + x) * 0.5f
                        p.cubicTo(mx, py, mx, y, x, y)
                    }
                }
                contourP.color = lineCol
                contourP.strokeWidth = (if (l == layers - 1) 1.6f else 0.85f) * d
                contourP.alpha = if (l == layers - 1) 235 else (40 + f * 155f).toInt()
                canvas.drawPath(p, contourP)
            }

            // Drift faults where passes occurred
            val faultP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = faultCol
                strokeWidth = 1.6f * d
            }
            relief.driftByHour.forEachIndexed { hour, driftCount ->
                if (driftCount > 0) {
                    val x = padX + (hour / 23f) * usableW
                    val barH = (driftCount * 7f * d).coerceAtMost((botY - topY) * 0.35f)
                    canvas.drawLine(x, botY, x, botY - barH, faultP)
                }
            }

            val monoText = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = textCol
                typeface = Ui.MONO
                textSize = 9.5f * d
            }
            val leftStr = "${relief.weekId} \u00B7 ${relief.dateRange.uppercase(java.util.Locale.US)}"
            val passTag = if (relief.passesTotal == 0) "0 PASSES" else "${relief.passesTotal} PASSES"
            val rightStr = "${relief.focusTotalDuration} \u00B7 $passTag"
            val availHeaderW = (w - padX * 2f - 8f * d).coerceAtLeast(1f)
            val combinedW = monoText.measureText(leftStr) + monoText.measureText(rightStr)
            if (combinedW > availHeaderW && combinedW > 0f) {
                monoText.textSize = (9.5f * d * (availHeaderW / combinedW)).coerceAtLeast(7.2f * d)
            }
            monoText.textAlign = Paint.Align.LEFT
            canvas.drawText(leftStr, padX, 15f * d, monoText)
            monoText.textAlign = Paint.Align.RIGHT
            canvas.drawText(rightStr, w - padX, 15f * d, monoText)
            monoText.textSize = 9.5f * d

            monoText.textAlign = Paint.Align.CENTER
            listOf(0 to "00", 6 to "06", 12 to "12", 18 to "18", 23 to "24").forEach { (hr, lbl) ->
                val x = padX + (hr / 23f) * usableW
                canvas.drawText(lbl, x, h - 7f * d, monoText)
            }
        }
    }
}
