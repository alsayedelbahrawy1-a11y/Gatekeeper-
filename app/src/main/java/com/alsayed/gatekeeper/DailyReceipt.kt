package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class TimelineEvent(
    val kind: String,
    val startMin: Int,
    val endMin: Int
)

data class ReceiptLine(
    val timestamp: Long,
    val timeText: String,
    val kind: String,
    val label: String,
    val valueText: String,
    val subText: String = "",
    val outcome: String = "",
    val excuse: String = ""
)

data class ReceiptModel(
    val date: String,
    val displayDate: String,
    val focusMinutes: Int,
    val passMinutes: Int,
    val heldCount: Int,
    val passesCount: Int,
    val doneCount: Int,
    val cutoffCount: Int,
    val driftedCount: Int,
    val netMinutes: Int,
    val stampLabel: String,
    val stampTone: String,
    val lines: List<ReceiptLine>,
    val timeline: List<TimelineEvent> = emptyList()
)

object DailyReceipt {

    private data class ReceiptPalette(
        val desk: Int,
        val paper: Int,
        val border: Int,
        val ink: Int,
        val muted: Int,
        val dash: Int,
        val div: Int,
        val foot: Int,
        val excuseBg: Int,
        val excuseTxt: Int,
        val green: Int,
        val steady: Int,
        val quiet: Int,
        val cutoff: Int,
        val terra: Int
    )

    private fun paletteFor(darkTicket: Boolean): ReceiptPalette = if (darkTicket) {
        ReceiptPalette(
            desk = Color.parseColor("#E2DDD0"),
            paper = Color.parseColor("#191D16"),
            border = Color.argb(38, 242, 241, 232),
            ink = Color.parseColor("#F3EFE2"),
            muted = Color.parseColor("#A9AFA2"),
            dash = Color.parseColor("#4D5347"),
            div = Color.parseColor("#353B30"),
            foot = Color.parseColor("#7E8577"),
            excuseBg = Color.argb(26, 243, 239, 226),
            excuseTxt = Color.parseColor("#D5D2C6"),
            green = Color.parseColor("#9AD47E"),
            steady = Color.parseColor("#E8BF6E"),
            quiet = Color.parseColor("#94B4CC"),
            cutoff = Color.parseColor("#E2BE78"),
            terra = Color.parseColor("#EA897F")
        )
    } else {
        ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#F3EFE2"),
            border = Color.parseColor("#D9D2BE"),
            ink = Color.parseColor("#16180F"),
            muted = Color.parseColor("#6E6856"),
            dash = Color.parseColor("#C2BAA4"),
            div = Color.parseColor("#D9D2BE"),
            foot = Color.parseColor("#847D6A"),
            excuseBg = Color.argb(15, 22, 24, 15),
            excuseTxt = Color.parseColor("#544F42"),
            green = Color.parseColor("#2F6B28"),
            steady = Color.parseColor("#9A6B1A"),
            quiet = Color.parseColor("#4A677D"),
            cutoff = Color.parseColor("#8F6424"),
            terra = Color.parseColor("#B5443A")
        )
    }

    private fun shiftDateKey(dateStr: String, deltaDays: Int): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = try {
            fmt.parse(dateStr) ?: Date()
        } catch (_: Throwable) {
            Date()
        }
        val cal = Calendar.getInstance().apply {
            time = parsed
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return fmt.format(cal.time)
    }

    private fun minuteOfDay(timestampMs: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        return (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)).coerceIn(0, 1439)
    }

    fun buildModel(context: Context, date: String): ReceiptModel {
        val dayStats = HistoryStore.dayStatsForDate(context, date)
        val sessions = HistoryStore.sessionsForDate(context, date).sortedBy { it.timestamp }
        val checkIns = HistoryStore.checkInsForDate(context, date)
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }

        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val lines = ArrayList<ReceiptLine>(sessions.size + checkIns.size)
        val timeline = ArrayList<TimelineEvent>(sessions.size + checkIns.size)

        for (s in sessions) {
            val endMin = minuteOfDay(s.timestamp)
            val startMin = (endMin - s.minutes.coerceAtLeast(1)).coerceIn(0, endMin)
            timeline.add(TimelineEvent("FOCUS", startMin, endMin.coerceAtLeast(startMin + 1)))

            val task = s.task.trim()
            val label = if (task.isNotEmpty()) "FOCUS \u00B7 ${task.take(20)}" else "FOCUS SESSION"
            val sub = buildString {
                append(if (s.partial) "PARTIAL" else "UNBROKEN")
                if (s.taskDone) append(" \u00B7 DONE")
            }
            lines.add(
                ReceiptLine(
                    timestamp = s.timestamp,
                    timeText = timeFmt.format(Date(s.timestamp)),
                    kind = "FOCUS",
                    label = label,
                    valueText = Ui.formatDuration(s.minutes),
                    subText = sub
                )
            )
        }

        val decisionEvents = checkIns.filter { it.decision != "BLOCK" }
        var doneCount = 0
        var cutoffCount = 0
        var driftedCount = 0
        var deniedCount = 0
        var passesCount = 0
        var passMinSum = 0

        for (c in checkIns) {
            val m = minuteOfDay(c.timestamp)
            if (c.decision == "BLOCK") {
                val matchedSoon = decisionEvents.any { d ->
                    d.pkg == c.pkg && d.timestamp >= c.timestamp && d.timestamp - c.timestamp <= 5 * 60_000L
                }
                if (matchedSoon) continue
                timeline.add(TimelineEvent("HELD", m, (m + 1).coerceAtMost(1440)))
                lines.add(
                    ReceiptLine(
                        timestamp = c.timestamp,
                        timeText = timeFmt.format(Date(c.timestamp)),
                        kind = "HELD",
                        label = c.appLabel.uppercase(Locale.US).take(18),
                        valueText = "HELD",
                        subText = "BLOCKED OPEN"
                    )
                )
            } else if (c.decision == "YES") {
                timeline.add(TimelineEvent("PASS", m, (m + c.minutes.coerceAtLeast(1)).coerceAtMost(1440)))
                passesCount++
                passMinSum += c.minutes
                if (!c.emergency) {
                    when (c.outcome) {
                        HistoryStore.OUTCOME_DONE -> doneCount++
                        HistoryStore.OUTCOME_CUTOFF -> cutoffCount++
                        HistoryStore.OUTCOME_DRIFTED -> driftedCount++
                    }
                }
                val subTxt = when {
                    c.emergency -> "MANUAL CODE"
                    c.minutes in 1..3 -> "QUICK PASS"
                    else -> ""
                }
                lines.add(
                    ReceiptLine(
                        timestamp = c.timestamp,
                        timeText = timeFmt.format(Date(c.timestamp)),
                        kind = if (c.emergency) "EMERGENCY" else "PASS",
                        label = (if (c.emergency) "EMERG \u00B7 " else "") + c.appLabel.uppercase(Locale.US).take(15),
                        valueText = "${c.minutes}m",
                        subText = subTxt,
                        outcome = if (c.emergency) "" else c.outcome,
                        excuse = if (c.emergency) "" else c.reason.trim()
                    )
                )
            } else {
                timeline.add(TimelineEvent("HELD", m, (m + 1).coerceAtMost(1440)))
                deniedCount++
                lines.add(
                    ReceiptLine(
                        timestamp = c.timestamp,
                        timeText = timeFmt.format(Date(c.timestamp)),
                        kind = "DENIED",
                        label = c.appLabel.uppercase(Locale.US).take(18),
                        valueText = "DENIED",
                        excuse = c.reason.trim()
                    )
                )
            }
        }

        lines.sortBy { it.timestamp }

        val focusMin = maxOf(dayStats.focusMinutes, sessions.sumOf { it.minutes })
        val passMin = maxOf(dayStats.passMinutes, passMinSum)
        val heldCount = maxOf(dayStats.blocks, deniedCount)
        val netMin = focusMin - passMin

        val (stampLabel, stampTone) = when {
            focusMin == 0 && heldCount == 0 && passesCount == 0 -> "QUIET DAY" to "QUIET"
            (focusMin >= goalMin || (focusMin >= 60 && passMin <= 15)) && driftedCount == 0 -> "CLEAN DAY" to "CLEAN"
            focusMin >= 25 && netMin >= 0 -> "STEADY DAY" to "STEADY"
            else -> "HEAVY DAY" to "HEAVY"
        }

        val displayDate = try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
            if (d != null) SimpleDateFormat("EEE \u00B7 MMM d, yyyy", Locale.US).format(d).uppercase(Locale.US)
            else date
        } catch (_: Throwable) {
            date
        }

        return ReceiptModel(
            date = date,
            displayDate = displayDate,
            focusMinutes = focusMin,
            passMinutes = passMin,
            heldCount = heldCount,
            passesCount = maxOf(dayStats.passes, passesCount),
            doneCount = doneCount,
            cutoffCount = cutoffCount,
            driftedCount = driftedCount,
            netMinutes = netMin,
            stampLabel = stampLabel,
            stampTone = stampTone,
            lines = lines,
            timeline = timeline
        )
    }

    private fun buildExcuseLayout(text: String, widthPx: Int, paint: TextPaint): StaticLayout {
        val clean = "\u201C${text.trim().take(180)}\u201D"
        return StaticLayout.Builder
            .obtain(clean, 0, clean.length, paint, widthPx.coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setIncludePad(false)
            .setLineSpacing(2f, 1.15f)
            .build()
    }

    private fun drawReceiptMark(canvas: Canvas, cx: Float, cy: Float, scale: Float, ink: Int) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = ink
        }
        val ms = 0.28f * scale
        val left = Path().apply {
            moveTo(42.0f, 76.5f)
            cubicTo(16.5f, 62.0f, 16.5f, 30.0f, 42.0f, 15.5f)
            cubicTo(26.5f, 31.5f, 26.5f, 60.5f, 42.0f, 76.5f)
            close()
        }
        val right = Path().apply {
            moveTo(58.0f, 76.5f)
            cubicTo(83.5f, 62.0f, 83.5f, 30.0f, 58.0f, 15.5f)
            cubicTo(73.5f, 31.5f, 73.5f, 60.5f, 58.0f, 76.5f)
            close()
        }
        val torso = Path().apply {
            moveTo(50f, 43.0f)
            cubicTo(57.4f, 46.2f, 56.6f, 61.0f, 50f, 77.0f)
            cubicTo(43.4f, 61.0f, 42.6f, 46.2f, 50f, 43.0f)
            close()
        }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(ms, ms)
        canvas.translate(-50f, -46f)
        canvas.drawPath(left, fillPaint)
        canvas.drawPath(right, fillPaint)
        canvas.drawPath(torso, fillPaint)
        canvas.drawCircle(50f, 32.0f, 7.0f, fillPaint)
        canvas.restore()
    }

    private fun drawDayTimelineLedger(
        canvas: Canvas,
        left: Float,
        right: Float,
        topY: Float,
        scale: Float,
        pal: ReceiptPalette,
        events: List<TimelineEvent>
    ): Float {
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 1.0f * scale
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = 7.9f * scale
            color = pal.muted
            letterSpacing = 0.08f
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 0.85f * scale
        }
        val eventPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val passStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = pal.ink
            strokeWidth = 1.0f * scale
        }

        val w = right - left
        var y = topY
        canvas.drawLine(left, y, right, y, rulePaint)
        y += 12f * scale

        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("DAY TIMELINE", left, y, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("00:00 \u2014 24:00", right, y, labelPaint)
        labelPaint.letterSpacing = 0f

        y += 6f * scale
        val trackTop = y
        val trackH = 10f * scale
        val trackBot = trackTop + trackH

        for (h in 0..24) {
            val x = left + (h.toFloat() / 24f) * w
            canvas.drawLine(x, trackTop, x, trackBot, tickPaint)
        }

        for (ev in events) {
            val x0 = left + (ev.startMin.coerceIn(0, 1440) / 1440f) * w
            val x1 = left + (ev.endMin.coerceIn(0, 1440) / 1440f) * w
            when (ev.kind) {
                "FOCUS" -> {
                    val endX = maxOf(x1, x0 + 2.5f * scale)
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.green
                    eventPaint.alpha = 216
                    canvas.drawRect(x0, trackTop + 1f * scale, endX, trackBot - 1f * scale, eventPaint)
                }
                "HELD" -> {
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.terra
                    eventPaint.alpha = 255
                    val hw = 1.1f * scale
                    canvas.drawRect(x0 - hw, trackTop, x0 + hw, trackBot, eventPaint)
                }
                "PASS" -> {
                    val endX = maxOf(x1, x0 + 2.6f * scale)
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.paper
                    eventPaint.alpha = 255
                    canvas.drawRect(x0, trackTop + 2f * scale, endX, trackBot - 2f * scale, eventPaint)
                    canvas.drawRect(x0, trackTop + 2f * scale, endX, trackBot - 2f * scale, passStrokePaint)
                }
            }
        }

        y = trackBot + 10.5f * scale
        labelPaint.color = pal.foot
        labelPaint.textSize = 7.6f * scale
        val axisLabels = listOf(0 to "00", 6 to "06", 12 to "12", 18 to "18", 24 to "24")
        for ((h, lbl) in axisLabels) {
            val x = left + (h.toFloat() / 24f) * w
            labelPaint.textAlign = when (h) {
                0 -> Paint.Align.LEFT
                24 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(lbl, x, y, labelPaint)
        }

        y += 6f * scale
        canvas.drawLine(left, y, right, y, rulePaint)
        return y
    }

    private const val BASE_SCALE = 3.5f
    private const val MAX_BITMAP_HEIGHT_PX = 4096

    fun renderBitmap(
        context: Context,
        model: ReceiptModel,
        includeExcuses: Boolean,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteFor(darkTicket)
        val logW = 360f
        val hasStampTotals = showStamps && (model.doneCount + model.cutoffCount + model.driftedCount > 0)

        var scale = BASE_SCALE
        var px = 0f
        var py = 0f
        var pw = 0f
        var contentLeft = 0f
        var contentRight = 0f
        var labelLeft = 0f
        var excuseLayouts = ArrayList<StaticLayout?>(model.lines.size)
        var timelineBlockHeight = 0f
        var notchY = 0f
        var paperBottom = 0f
        var totalW = 1
        var totalH = 1

        for (attempt in 0 until 4) {
            px = 14f * scale
            py = 14f * scale
            pw = (logW - 28f) * scale
            val innerPad = 18f * scale
            contentLeft = px + innerPad
            contentRight = px + pw - innerPad
            val timeColW = 42f * scale
            labelLeft = contentLeft + timeColW
            val excuseWidth = (contentRight - labelLeft - 14f * scale).roundToInt()

            val excusePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = pal.excuseTxt
                textSize = 11.2f * scale
                typeface = Ui.SANS
            }

            excuseLayouts = ArrayList<StaticLayout?>(model.lines.size)
            var linesHeight = 0f
            if (model.lines.isEmpty()) {
                linesHeight = 46f * scale
            } else {
                for (item in model.lines) {
                    var rowH = 22f * scale
                    val hasSub = item.subText.isNotBlank() || (showStamps && item.outcome.isNotBlank())
                    if (hasSub) rowH += 14f * scale
                    if (includeExcuses && item.excuse.isNotBlank()) {
                        val lay = buildExcuseLayout(item.excuse, excuseWidth, excusePaint)
                        excuseLayouts.add(lay)
                        rowH += lay.height + 16f * scale
                    } else {
                        excuseLayouts.add(null)
                    }
                    rowH += 7f * scale
                    linesHeight += rowH
                }
            }

            val headerHeight = 98f * scale
            timelineBlockHeight = 58f * scale
            notchY = py + headerHeight + linesHeight + timelineBlockHeight + 12f * scale
            val stubHeight = (if (hasStampTotals) 178f else 160f) * scale
            paperBottom = notchY + stubHeight
            val bottomMargin = 16f * scale
            totalW = (logW * scale).roundToInt().coerceAtLeast(1)
            totalH = (paperBottom + bottomMargin).roundToInt().coerceAtLeast(1)

            if (totalH <= MAX_BITMAP_HEIGHT_PX || scale <= 0.5f) break
            val shrink = (MAX_BITMAP_HEIGHT_PX * 0.96f) / totalH.toFloat()
            scale = (scale * shrink).coerceAtLeast(0.5f)
        }
        totalH = totalH.coerceAtMost(MAX_BITMAP_HEIGHT_PX)

        val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(pal.desk)

        val radius = 18f * scale
        val notchR = 9f * scale
        val arcRect = RectF()
        val paperPath = Path().apply {
            moveTo(px + radius, py)
            lineTo(px + pw - radius, py)
            quadTo(px + pw, py, px + pw, py + radius)
            lineTo(px + pw, notchY - notchR)
            arcRect.set(px + pw - notchR, notchY - notchR, px + pw + notchR, notchY + notchR)
            arcTo(arcRect, -90f, -180f, false)
            lineTo(px + pw, paperBottom - radius)
            quadTo(px + pw, paperBottom, px + pw - radius, paperBottom)
            lineTo(px + radius, paperBottom)
            quadTo(px, paperBottom, px, paperBottom - radius)
            lineTo(px, notchY + notchR)
            arcRect.set(px - notchR, notchY - notchR, px + notchR, notchY + notchR)
            arcTo(arcRect, 90f, -180f, false)
            lineTo(px, py + radius)
            quadTo(px, py, px + radius, py)
            close()
        }

        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.paper
            setShadowLayer(8f * scale, 0f, 3f * scale, Color.argb(if (darkTicket) 46 else 90, 0, 0, 0))
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.border
            style = Paint.Style.STROKE
            strokeWidth = 1.0f * scale
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        drawReceiptMark(canvas, totalW * 0.5f, py + 24f * scale, 1.0f * scale, pal.ink)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 1f * scale
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.dash
            strokeWidth = 1.35f * scale
            pathEffect = DashPathEffect(floatArrayOf(4.5f * scale, 4f * scale), 0f)
        }

        var y = py + 56f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.ink
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 19f * scale
        textPaint.letterSpacing = 0.14f
        canvas.drawText("AWARENESS", totalW * 0.5f, y, textPaint)

        y += 16f * scale
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.6f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        canvas.drawText("DAILY RECEIPT \u00B7 ${model.displayDate}", totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 12f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)
        y += 22f * scale

        if (model.lines.isEmpty()) {
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Typeface.MONOSPACE
            textPaint.textSize = 10.8f * scale
            textPaint.color = pal.muted
            canvas.drawText("No activity recorded on this day.", totalW * 0.5f, y + 8f * scale, textPaint)
        } else {
            val rect = RectF()
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.excuseBg }
            model.lines.forEachIndexed { idx, item ->
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.typeface = Typeface.MONOSPACE
                textPaint.textSize = 10f * scale
                textPaint.color = pal.muted
                canvas.drawText(item.timeText, contentLeft, y, textPaint)

                textPaint.textSize = 11f * scale
                textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textPaint.color = pal.ink
                val maxLabelW = (contentRight - labelLeft - 62f * scale).coerceAtLeast(40f)
                canvas.drawText(ellipsize(item.label, textPaint, maxLabelW), labelLeft, y, textPaint)

                textPaint.textAlign = Paint.Align.RIGHT
                textPaint.color = when (item.kind) {
                    "DENIED" -> pal.terra
                    "EMERGENCY" -> pal.cutoff
                    "HELD" -> pal.muted
                    else -> pal.ink
                }
                canvas.drawText(item.valueText, contentRight, y, textPaint)

                val hasSub = item.subText.isNotBlank() || (showStamps && item.outcome.isNotBlank())
                if (hasSub) {
                    y += 14f * scale
                    if (item.subText.isNotBlank()) {
                        textPaint.textAlign = Paint.Align.LEFT
                        textPaint.typeface = Typeface.MONOSPACE
                        textPaint.textSize = 9.2f * scale
                        textPaint.color = pal.muted
                        canvas.drawText(item.subText, labelLeft, y, textPaint)
                    }
                    if (showStamps && item.outcome.isNotBlank()) {
                        textPaint.textAlign = Paint.Align.RIGHT
                        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        textPaint.textSize = 9.2f * scale
                        textPaint.color = when (item.outcome) {
                            HistoryStore.OUTCOME_DONE -> pal.green
                            HistoryStore.OUTCOME_CUTOFF -> pal.cutoff
                            else -> pal.terra
                        }
                        canvas.drawText("[${item.outcome}]", contentRight, y, textPaint)
                    }
                }

                val lay = excuseLayouts.getOrNull(idx)
                if (lay != null) {
                    y += 7f * scale
                    rect.set(labelLeft, y, contentRight, y + lay.height + 10f * scale)
                    canvas.drawRoundRect(rect, 6f * scale, 6f * scale, boxPaint)
                    canvas.save()
                    canvas.translate(labelLeft + 7f * scale, y + 5f * scale)
                    lay.draw(canvas)
                    canvas.restore()
                    y += lay.height + 11f * scale
                }

                y += 22f * scale
            }
        }

        val timelineTop = notchY - timelineBlockHeight - 2f * scale
        drawDayTimelineLedger(canvas, contentLeft, contentRight, timelineTop, scale, pal, model.timeline)

        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        y = notchY + 26f * scale

        fun totalRow(k: String, v: String, bold: Boolean = false) {
            textPaint.typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
            textPaint.textSize = (if (bold) 12.2f else 10.6f) * scale
            textPaint.color = if (bold) pal.ink else pal.muted
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(k, contentLeft, y, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(v, contentRight, y, textPaint)
            y += 17f * scale
        }

        totalRow("FOCUS PROTECTED", Ui.formatDuration(model.focusMinutes))
        totalRow("PASSES ALLOWED", Ui.formatDuration(model.passMinutes))
        totalRow("HELD / PASSES", "${model.heldCount} / ${model.passesCount}")
        if (hasStampTotals) {
            totalRow("STAMPS (D / C / X)", "${model.doneCount} / ${model.cutoffCount} / ${model.driftedCount}")
        }

        canvas.drawLine(contentLeft, y - 9f * scale, contentRight, y - 9f * scale, divPaint)
        y += 6f * scale
        val netPrefix = if (model.netMinutes >= 0) "+" else "-"
        totalRow("NET TIME SAVED", "$netPrefix${Ui.formatDuration(abs(model.netMinutes))}", bold = true)

        y += 22f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9f * scale
        textPaint.color = pal.foot
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, y, textPaint)
        canvas.drawText("AWARENESS " + Ui.appVersionName(context), contentLeft, y + 12f * scale, textPaint)

        val stampColor = when (model.stampTone) {
            "CLEAN" -> pal.green
            "STEADY" -> pal.steady
            "QUIET" -> pal.quiet
            else -> pal.terra
        }
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = 10f * scale
        textPaint.letterSpacing = 0.1f
        val measuredStampW = textPaint.measureText(model.stampLabel)
        val boxW = maxOf(88f * scale, measuredStampW + 24f * scale)
        val boxH = 26f * scale
        val rad = Math.toRadians(7.0)
        val rotHalfW = (boxW * 0.5f * cos(rad) + boxH * 0.5f * sin(rad)).toFloat()
        val stampCx = contentRight - rotHalfW - 2f * scale
        val stampCy = y + 4f * scale
        val fm = textPaint.fontMetrics
        val textBaselineY = -(fm.descent + fm.ascent) * 0.5f

        canvas.save()
        canvas.translate(stampCx, stampCy)
        canvas.rotate(-7f)
        val stampStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stampColor
            style = Paint.Style.STROKE
            strokeWidth = 2f * scale
        }
        val stampRect = RectF(-boxW * 0.5f, -boxH * 0.5f, boxW * 0.5f, boxH * 0.5f)
        canvas.drawRoundRect(stampRect, 4f * scale, 4f * scale, stampStroke)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = stampColor
        canvas.drawText(model.stampLabel, 0f, textBaselineY, textPaint)
        textPaint.letterSpacing = 0f
        canvas.restore()

        return bmp
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "\u2026") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "\u2026"
    }

    fun savePngToUri(
        context: Context,
        uri: Uri,
        model: ReceiptModel,
        includeExcuses: Boolean,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ): Result<Unit> {
        var bmp: Bitmap? = null
        return try {
            bmp = renderBitmap(context, model, includeExcuses, showStamps, darkTicket)
            val cr = context.contentResolver
            val stream = try {
                cr.openOutputStream(uri, "wt")
            } catch (_: Throwable) {
                cr.openOutputStream(uri)
            } ?: return Result.failure(IllegalStateException("Could not open file for writing."))
            stream.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: "Could not save receipt."))
        } finally {
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
    }

    fun shareReceipt(
        activity: Activity,
        model: ReceiptModel,
        includeExcuses: Boolean,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ) {
        val appCtx = activity.applicationContext
        Thread {
            var bmp: Bitmap? = null
            try {
                bmp = renderBitmap(appCtx, model, includeExcuses, showStamps, darkTicket)
                val dir = File(appCtx.cacheDir, "receipts").apply { mkdirs() }
                val safeDate = Ui.safeDateKey(model.date) ?: "receipt"
                val file = File(dir, "awareness-receipt-$safeDate.png")
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                }
                val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("Awareness Receipt", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        activity.startActivity(Intent.createChooser(shareIntent, "Share Daily Receipt"))
                    } catch (_: Throwable) {
                        Toast.makeText(activity, "No app available to share image", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Throwable) {
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    Toast.makeText(activity, e.message ?: "Could not share receipt", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (bmp != null && !bmp.isRecycled) bmp.recycle()
            }
        }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showPreviewDialog(
        activity: Activity,
        date: String,
        onRequestSaveWeekly: ((WeeklyDigestModel, Boolean) -> Unit)? = null,
        onRequestSave: (ReceiptModel, Boolean, Boolean, Boolean) -> Unit
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val appCtx = activity.applicationContext
        val darkTicket = Ui.isLight
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        var currentDate = if (Ui.isValidDateKey(date) && date <= todayKey) date else todayKey
        var includeExcuses = false
        var showStamps = true
        var loadedModel: ReceiptModel? = null
        var dailyLoading = false
        var shownBitmap: Bitmap? = null
        var renderToken = 0
        var showingWeekly = false
        var loadedWeeklyModel: WeeklyDigestModel? = null
        var weeklyLoading = false
        var saveBtnRef: View? = null
        var shareBtnRef: View? = null

        fun refreshActionAvailability() {
            val ready = if (showingWeekly) {
                loadedWeeklyModel != null && !weeklyLoading
            } else {
                loadedModel != null && !dailyLoading
            }
            val a = if (ready) 1f else 0.45f
            saveBtnRef?.isEnabled = ready
            saveBtnRef?.alpha = a
            shareBtnRef?.isEnabled = ready
            shareBtnRef?.alpha = a
        }

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(activity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(activity, 18), Ui.dp(activity, 16), Ui.dp(activity, 18), Ui.dp(activity, 16))
        }

        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(activity).apply {
            text = "Daily Receipt"
            typeface = Ui.SERIF
            textSize = 22f
            setTextColor(Ui.TEXT)
        }
        Ui.singleLineEllipsize(titleTv)
        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(Ui.circleIconButton(activity, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        card.addView(headerRow)

        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        val dateNavRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 4))
        }
        val prevDayBtn = TextView(activity).apply {
            text = "\u2039"
            typeface = Ui.SANS_MEDIUM
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(activity, 99f), Ui.LINE, strokePx)
            isClickable = true
            isFocusable = true
        }
        val dateChipTv = TextView(activity).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
        }
        Ui.singleLineEllipsize(dateChipTv)
        val nextDayBtn = TextView(activity).apply {
            text = "\u203A"
            typeface = Ui.SANS_MEDIUM
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(activity, 99f), Ui.LINE, strokePx)
            isClickable = true
            isFocusable = true
        }
        dateNavRow.addView(prevDayBtn, LinearLayout.LayoutParams(Ui.dp(activity, 34), Ui.dp(activity, 30)))
        dateNavRow.addView(dateChipTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        dateNavRow.addView(nextDayBtn, LinearLayout.LayoutParams(Ui.dp(activity, 34), Ui.dp(activity, 30)))
        card.addView(dateNavRow)

        val previewImg = ImageView(activity).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        fun updateNavLabels() {
            val isToday = currentDate >= todayKey
            nextDayBtn.isEnabled = !isToday
            nextDayBtn.alpha = if (isToday) 0.35f else 1f
            dateChipTv.text = if (currentDate == todayKey) {
                "Today \u00B7 Swipe for past days"
            } else {
                try {
                    val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(currentDate)
                    if (d != null) SimpleDateFormat("EEE, MMM d, yyyy", Locale.US).format(d) else currentDate
                } catch (_: Throwable) {
                    currentDate
                }
            }
        }

        fun rerender(slideDir: Int = 0) {
            val m = loadedModel ?: return
            val token = ++renderToken
            val incEx = includeExcuses
            val shSt = showStamps
            Thread {
                val bmp = try {
                    renderBitmap(appCtx, m, incEx, shSt, darkTicket)
                } catch (_: Throwable) {
                    null
                } ?: return@Thread
                activity.runOnUiThread {
                    if (!dialog.isShowing || token != renderToken) {
                        if (!bmp.isRecycled) bmp.recycle()
                        return@runOnUiThread
                    }
                    val old = shownBitmap
                    shownBitmap = bmp
                    previewImg.setImageBitmap(bmp)
                    if (slideDir != 0) {
                        previewImg.animate().cancel()
                        previewImg.alpha = 0f
                        previewImg.translationX = slideDir * Ui.dpf(activity, 28f)
                        previewImg.animate()
                            .alpha(1f)
                            .translationX(0f)
                            .setDuration(240L)
                            .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                            .start()
                    }
                    if (old != null && old !== bmp && !old.isRecycled) old.recycle()
                }
            }.start()
        }

        fun loadDate(targetDate: String, slideDir: Int) {
            if (targetDate > todayKey) return
            currentDate = targetDate
            updateNavLabels()
            val token = ++renderToken
            // بندى الإيصال القديم شفافية خفيفة وبنعطّل أزرار الحفظ لحد ما الجديد يخلص.
            loadedModel = null
            dailyLoading = true
            previewImg.alpha = 0.35f
            dateChipTv.text = "Loading\u2026"
            refreshActionAvailability()
            Thread {
                val model = buildModel(appCtx, targetDate)
                activity.runOnUiThread {
                    if (!dialog.isShowing || token != renderToken) return@runOnUiThread
                    loadedModel = model
                    dailyLoading = false
                    rerender(slideDir)
                    previewImg.alpha = 1f
                    refreshActionAvailability()
                }
            }.start()
        }

        prevDayBtn.setOnClickListener {
            IconAnim.tapBounce(prevDayBtn)
            loadDate(shiftDateKey(currentDate, -1), slideDir = -1)
        }
        nextDayBtn.setOnClickListener {
            if (currentDate >= todayKey) return@setOnClickListener
            IconAnim.tapBounce(nextDayBtn)
            loadDate(shiftDateKey(currentDate, 1), slideDir = 1)
        }

        val toggles = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6))
        }
        val excuseRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
        }
        val excuseLbl = TextView(activity).apply {
            text = "Include excuses"
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.MUTED)
        }
        excuseRow.addView(excuseLbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        excuseRow.addView(Ui.toggleSwitch(activity, includeExcuses) { checked ->
            includeExcuses = checked
            rerender()
        })
        toggles.addView(excuseRow)

        val stampRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
        }
        val stampLbl = TextView(activity).apply {
            text = "Show stamps"
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.MUTED)
        }
        stampRow.addView(stampLbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stampRow.addView(Ui.toggleSwitch(activity, showStamps) { checked ->
            showStamps = checked
            rerender()
        })
        toggles.addView(stampRow)
        card.addView(toggles)

        fun renderWeekly() {
            val wm = loadedWeeklyModel ?: return
            val token = ++renderToken
            Thread {
                val bmp = try {
                    WeeklyDigest.renderBitmap(appCtx, wm, darkTicket)
                } catch (_: Throwable) {
                    null
                } ?: return@Thread
                activity.runOnUiThread {
                    if (!dialog.isShowing || token != renderToken) {
                        if (!bmp.isRecycled) bmp.recycle()
                        return@runOnUiThread
                    }
                    val old = shownBitmap
                    shownBitmap = bmp
                    previewImg.setImageBitmap(bmp)
                    if (old != null && old !== bmp && !old.isRecycled) old.recycle()
                }
            }.start()
        }

        val weekBtn = TextView(activity).apply {
            text = "Weekly"
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(activity, 99f), Ui.LINE, strokePx)
            isClickable = true
            isFocusable = true
            setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6), Ui.dp(activity, 10), Ui.dp(activity, 6))
        }
        headerRow.addView(
            weekBtn,
            1,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = Ui.dp(activity, 8) }
        )
        weekBtn.setOnClickListener {
            IconAnim.tapBounce(weekBtn)
            if (showingWeekly) {
                showingWeekly = false
                weekBtn.text = "Weekly"
                titleTv.text = "Daily Receipt"
                dateNavRow.visibility = View.VISIBLE
                toggles.visibility = View.VISIBLE
                rerender()
            } else {
                showingWeekly = true
                weekBtn.text = "Daily"
                titleTv.text = "Weekly Digest"
                dateNavRow.visibility = View.GONE
                toggles.visibility = View.GONE
                if (loadedWeeklyModel != null) {
                    renderWeekly()
                } else if (weeklyLoading) {
                    previewImg.alpha = 0.35f
                } else if (!weeklyLoading) {
                    weeklyLoading = true
                    refreshActionAvailability()
                    val anchor = currentDate
                    Thread {
                        val wm = try {
                            WeeklyDigest.buildModel(appCtx, anchor)
                        } catch (_: Throwable) {
                            null
                        }
                        activity.runOnUiThread {
                            weeklyLoading = false
                            refreshActionAvailability()
                            if (wm == null) return@runOnUiThread
                            loadedWeeklyModel = wm
                            if (showingWeekly) renderWeekly()
                            previewImg.alpha = 1f
                        }
                    }.start()
                }
            }
        }

        val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        val swipeThreshold = Ui.dpf(activity, 56f)
        var downX = 0f
        var downY = 0f
        var trackingHorizontal = false

        val scroller = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            background = Ui.roundRect(paletteFor(darkTicket).desk, Ui.dpf(activity, 16f), Ui.LINE, strokePx)
            setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6))
        }
        scroller.addView(previewImg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        scroller.setOnTouchListener { _, ev ->
            if (showingWeekly) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    trackingHorizontal = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!trackingHorizontal && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.4f) {
                        trackingHorizontal = true
                    }
                    if (trackingHorizontal) {
                        previewImg.translationX = (dx * 0.35f).coerceIn(-Ui.dpf(activity, 64f), Ui.dpf(activity, 64f))
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (trackingHorizontal) {
                        val dx = ev.rawX - downX
                        trackingHorizontal = false
                        when {
                            dx < -swipeThreshold && currentDate < todayKey -> loadDate(shiftDateKey(currentDate, 1), slideDir = 1)
                            dx > swipeThreshold -> loadDate(shiftDateKey(currentDate, -1), slideDir = -1)
                            else -> previewImg.animate().translationX(0f).setDuration(180L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                        }
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        val maxScrollH = (activity.resources.displayMetrics.heightPixels * 0.48f).roundToInt()
        card.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxScrollH))

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(activity, 12), 0, 0)
        }
        val saveBtn = Ui.pillAction(activity, "Save PNG", Ui.CTA_BG, Ui.CTA_FG, null) {
            // لسه بيرسم: بنقول للمستخدم بدل ما الزرار يسكت من غير أي رد فعل.
            if ((showingWeekly && loadedWeeklyModel == null) || (!showingWeekly && loadedModel == null)) {
                Toast.makeText(activity, "Still rendering \u00B7 one moment", Toast.LENGTH_SHORT).show()
                return@pillAction
            }
            if (showingWeekly) {
                val wm = loadedWeeklyModel ?: return@pillAction
                if (onRequestSaveWeekly != null) {
                    onRequestSaveWeekly(wm, darkTicket)
                } else {
                    WeeklyDigest.shareDigest(activity, wm, darkTicket)
                }
            } else {
                val m = loadedModel ?: return@pillAction
                onRequestSave(m, includeExcuses, showStamps, darkTicket)
            }
        }
        saveBtnRef = saveBtn
        actionRow.addView(saveBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply { marginEnd = Ui.dp(activity, 8) })
        val shareBtn = Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
            if (showingWeekly) {
                val wm = loadedWeeklyModel ?: return@pillAction
                WeeklyDigest.shareDigest(activity, wm, darkTicket)
            } else {
                val m = loadedModel ?: return@pillAction
                shareReceipt(activity, m, includeExcuses, showStamps, darkTicket)
            }
        }
        shareBtnRef = shareBtn
        actionRow.addView(shareBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f))
        refreshActionAvailability()
        card.addView(actionRow)

        val frame = FrameLayout(activity).apply {
            setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
        }
        frame.addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.setOnDismissListener {
            renderToken++
            previewImg.animate().cancel()
            previewImg.setImageDrawable(null)
            val old = shownBitmap
            shownBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
        }
        dialog.show()

        loadDate(currentDate, slideDir = 0)
        return dialog
    }
}
