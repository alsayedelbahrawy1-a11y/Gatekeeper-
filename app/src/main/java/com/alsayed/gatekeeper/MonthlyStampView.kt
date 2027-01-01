package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class MonthlyStampView(context: Context) : View(context) {

    private var currentStamp: MonthlyStamp? = null
    private var currentMonth: MonthLedger? = null

    fun setStamp(stamp: MonthlyStamp, month: MonthLedger) {
        currentStamp = stamp
        currentMonth = month
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val st = currentStamp ?: return
        val mo = currentMonth ?: return
        drawStamp(canvas, st, mo, width.toFloat(), height.toFloat())
    }

    companion object {
        fun drawStamp(
            canvas: Canvas,
            stamp: MonthlyStamp,
            month: MonthLedger,
            w: Float,
            h: Float
        ) {
            if (w <= 0f || h <= 0f) return
            val tier = stamp.tier
            val scale = (w / 180f).coerceAtLeast(0.4f)

            if (tier == null) {
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = Ui.dpf(context, 1.2f) * scale
                    color = if (Ui.isLight) Color.parseColor("#2616180F") else Color.parseColor("#26F2F1E8")
                    pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * scale, 5f * scale), 0f)
                }
                val inset = 10f * scale
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, 12f * scale, 12f * scale, linePaint)
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    typeface = Ui.MONO
                    textSize = 12f * scale
                    color = if (Ui.isLight) Color.parseColor("#8016180F") else Color.parseColor("#60F2F1E8")
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(stamp.requirementTag.uppercase(java.util.Locale.US), w * 0.5f, h * 0.48f, textPaint)
                textPaint.textSize = 9.5f * scale
                textPaint.typeface = Ui.SANS_MEDIUM
                canvas.drawText(stamp.name.uppercase(java.util.Locale.US), w * 0.5f, h * 0.58f, textPaint)
                return
            }

            val bmp = Bitmap.createBitmap(w.roundToInt(), h.roundToInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)

            val px = 8f * scale
            val py = 8f * scale
            val pw = w - px * 2f
            val ph = h - py * 2f

            val palette = when (tier) {
                ArchiveRarity.GILDED -> StampPalette(
                    Color.parseColor("#151711"), Color.parseColor("#0C0E0A"),
                    Color.parseColor("#E2BE78"), Color.parseColor("#A69672"),
                    Color.argb(165, 226, 190, 120), Color.argb(165, 226, 190, 120),
                    Color.argb(46, 226, 190, 120)
                )
                ArchiveRarity.SAGE -> StampPalette(
                    Color.parseColor("#DFE7D4"), Color.parseColor("#CCD8BC"),
                    Color.parseColor("#23361D"), Color.parseColor("#4D6642"),
                    Color.argb(110, 35, 54, 29), Color.argb(140, 47, 84, 38),
                    Color.argb(42, 35, 54, 29)
                )
                else -> StampPalette(
                    Color.parseColor("#F3EFE2"), Color.parseColor("#E5DFC9"),
                    Color.parseColor("#1D1F16"), Color.parseColor("#6B6554"),
                    Color.argb(90, 29, 31, 22), Color.argb(140, 162, 62, 52),
                    Color.argb(36, 29, 31, 22)
                )
            }
            val bg0 = palette.bg0
            val bg1 = palette.bg1
            val inkCol = palette.inkCol
            val subCol = palette.subCol
            val frameCol = palette.frameCol
            val postmarkCol = palette.postmarkCol
            val dimCol = palette.dimCol

            val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(px, py, px + pw, py + ph, bg0, bg1, Shader.TileMode.CLAMP)
            }
            c.drawRect(px, py, px + pw, py + ph, paperPaint)

            val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until 120) {
                fiberPaint.color = if (i % 2 == 0) Color.argb(8, 255, 255, 255) else Color.argb(10, 0, 0, 0)
                c.drawRect(px + ((i * 67) % pw.toInt()), py + ((i * 131) % ph.toInt()), 1.2f * scale, 1.2f * scale, fiberPaint)
            }

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = frameCol
                strokeWidth = 1.1f * scale
            }
            c.drawRect(px + 8f * scale, py + 8f * scale, px + pw - 8f * scale, py + ph - 8f * scale, borderPaint)
            borderPaint.strokeWidth = 0.6f * scale
            c.drawRect(px + 12f * scale, py + 12f * scale, px + pw - 12f * scale, py + ph - 12f * scale, borderPaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
            textPaint.color = subCol
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 8.5f * scale
            textPaint.textAlign = Paint.Align.LEFT
            c.drawText(month.roman, px + 16f * scale, py + 24f * scale, textPaint)

            textPaint.color = inkCol
            textPaint.typeface = Ui.SERIF
            textPaint.textSize = 16f * scale
            textPaint.textAlign = Paint.Align.RIGHT
            c.drawText(stamp.denomination, px + pw - 16f * scale, py + 28f * scale, textPaint)

            val cx = w * 0.5f
            val cy = py + ph * 0.50f
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkCol
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            when (stamp.id) {
                "depth" -> {
                    val arcs = (month.depthMinutes / 15).coerceIn(1, 6)
                    for (i in 1..6) {
                        val r = (10f + i * 6.5f) * scale
                        drawPaint.strokeWidth = (if (i <= arcs) 2.0f else 0.7f) * scale
                        drawPaint.color = if (i <= arcs) inkCol else dimCol
                        val rf = android.graphics.RectF(cx - r, cy - r, cx + r, cy + r)
                        c.drawArc(rf, -140f, 280f, false, drawPaint)
                    }
                    textPaint.color = inkCol
                    textPaint.typeface = Ui.MONO
                    textPaint.textSize = 11f * scale
                    textPaint.textAlign = Paint.Align.CENTER
                    c.drawText("${month.depthMinutes}m", cx, cy + 4f * scale, textPaint)
                }
                "goal" -> {
                    val cols = 7
                    val cell = 9.5f * scale
                    val gap = 3.0f * scale
                    val matrixW = cols * cell + (cols - 1) * gap
                    val startX = cx - matrixW * 0.5f
                    val startY = cy - 24f * scale
                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkCol; style = Paint.Style.FILL }
                    val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dimCol; style = Paint.Style.STROKE; strokeWidth = 0.8f * scale }
                    for (d in 1..month.daysInMonth) {
                        val colIdx = (d - 1) % cols
                        val rowIdx = (d - 1) / cols
                        val rx = startX + colIdx * (cell + gap)
                        val ry = startY + rowIdx * (cell + gap)
                        if (d in month.goalDays) {
                            c.drawRect(rx, ry, rx + cell, ry + cell, fillP)
                        } else {
                            c.drawRect(rx, ry, rx + cell, ry + cell, strokeP)
                        }
                    }
                }
                "cadence" -> {
                    val cols = 7
                    val cw = 11f * scale
                    val ch = 9.5f * scale
                    val gap = 3.2f * scale
                    val matrixW = cols * cw + (cols - 1) * gap
                    val startX = cx - matrixW * 0.5f
                    val startY = cy - 20f * scale
                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkCol; style = Paint.Style.FILL }
                    val dimP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dimCol; style = Paint.Style.FILL }
                    val activeCount = month.streakPeak.coerceIn(0, 28)
                    for (i in 0 until 28) {
                        val colIdx = i % cols
                        val rowIdx = i / cols
                        val rx = startX + colIdx * (cw + gap)
                        val ry = startY + rowIdx * (ch + gap)
                        if (i < activeCount) {
                            c.drawRect(rx, ry + 2.5f * scale, rx + cw, ry + 6f * scale, fillP)
                            if (colIdx < cols - 1 && i + 1 < activeCount) {
                                c.drawRect(rx + cw, ry + 3.5f * scale, rx + cw + gap, ry + 5f * scale, fillP)
                            }
                        } else {
                            c.drawRect(rx + cw * 0.5f - 1f * scale, ry + 3.5f * scale, rx + cw * 0.5f + 1f * scale, ry + 5.5f * scale, dimP)
                        }
                    }
                }
                "restraint" -> {
                    val cleanDays = month.cleanGoalDaysCount
                    val passDays = month.passDaysCount
                    val totalBars = (cleanDays + passDays).coerceIn(4, 18)
                    val bw = 3.2f * scale
                    val bgap = 2.4f * scale
                    val barBlockW = totalBars * bw + (totalBars - 1) * bgap
                    val startX = cx - barBlockW * 0.5f
                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkCol; style = Paint.Style.FILL }
                    val hollowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = subCol; style = Paint.Style.STROKE; strokeWidth = 0.9f * scale }
                    for (i in 0 until totalBars) {
                        val bx = startX + i * (bw + bgap)
                        if (i < cleanDays) {
                            c.drawRect(bx, cy - 22f * scale, bx + bw, cy + 22f * scale, fillP)
                        } else {
                            c.drawRect(bx, cy + 8f * scale, bx + bw, cy + 22f * scale, hollowP)
                        }
                    }
                }
                "dawn" -> {
                    drawPaint.color = dimCol
                    drawPaint.strokeWidth = 0.9f * scale
                    c.drawLine(px + 20f * scale, cy + 12f * scale, px + pw - 20f * scale, cy + 12f * scale, drawPaint)
                    val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkCol; style = Paint.Style.FILL }
                    val count = month.dawnCount.coerceIn(1, 12)
                    for (i in 0 until count) {
                        val ang = PI + (i.toFloat() / (count - 1).coerceAtLeast(1)) * PI
                        val r = 28f * scale
                        c.drawCircle(cx + cos(ang).toFloat() * r, cy + 12f * scale + sin(ang).toFloat() * r, 2.0f * scale, dotP)
                    }
                    drawPaint.color = inkCol
                    drawPaint.strokeWidth = 1.4f * scale
                    val sunR = android.graphics.RectF(cx - 14f * scale, cy - 2f * scale, cx + 14f * scale, cy + 26f * scale)
                    c.drawArc(sunR, 180f, 180f, false, drawPaint)
                    textPaint.color = inkCol
                    textPaint.typeface = Ui.MONO
                    textPaint.textSize = 9.5f * scale
                    textPaint.textAlign = Paint.Align.CENTER
                    c.drawText(stamp.denomination, cx, cy + 26f * scale, textPaint)
                }
                "rebound" -> {
                    val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = dimCol
                        style = Paint.Style.STROKE
                        strokeWidth = 1.0f * scale
                        pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f * scale, 3f * scale), 0f)
                    }
                    c.drawRect(cx - 26f * scale, cy - 8f * scale, cx - 16f * scale, cy + 20f * scale, strokeP)
                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkCol; style = Paint.Style.FILL }
                    c.drawRect(cx + 16f * scale, cy - 16f * scale, cx + 26f * scale, cy + 20f * scale, fillP)
                    val bridgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = inkCol
                        style = Paint.Style.STROKE
                        strokeWidth = 1.5f * scale
                    }
                    val arcR = android.graphics.RectF(cx - 22f * scale, cy - 14f * scale, cx + 22f * scale, cy + 18f * scale)
                    c.drawArc(arcR, 195f, 150f, false, bridgeP)
                }
            }

            textPaint.color = inkCol
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 9.5f * scale
            textPaint.textAlign = Paint.Align.LEFT
            c.drawText(stamp.name.uppercase(java.util.Locale.US), px + 16f * scale, py + ph - 16f * scale, textPaint)

            // Postmark stamp
            c.save()
            c.translate(px + pw - 34f * scale, py + ph - 34f * scale)
            c.rotate(-13f)
            val postPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = postmarkCol
                strokeWidth = 1.0f * scale
            }
            c.drawCircle(0f, 0f, 21f * scale, postPaint)
            c.drawCircle(0f, 0f, 15f * scale, postPaint)
            textPaint.color = postmarkCol
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 5.8f * scale
            textPaint.textAlign = Paint.Align.CENTER
            c.drawText(stamp.dateEarned.ifBlank { month.roman }, 0f, 2.0f * scale, textPaint)
            c.restore()

            // Perforation holes
            val perfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            val holeR = 2.8f * scale
            val step = 8.2f * scale
            var hx = px + 4f * scale
            while (hx <= px + pw - 4f * scale) {
                c.drawCircle(hx, py, holeR, perfPaint)
                c.drawCircle(hx, py + ph, holeR, perfPaint)
                hx += step
            }
            var hy = py + 4f * scale
            while (hy <= py + ph - 4f * scale) {
                c.drawCircle(px, hy, holeR, perfPaint)
                c.drawCircle(px + pw, hy, holeR, perfPaint)
                hy += step
            }

            canvas.drawBitmap(bmp, 0f, 0f, null)
            bmp.recycle()
        }
    }
}

private data class StampPalette(
    val bg0: Int,
    val bg1: Int,
    val inkCol: Int,
    val subCol: Int,
    val frameCol: Int,
    val postmarkCol: Int,
    val dimCol: Int
)
