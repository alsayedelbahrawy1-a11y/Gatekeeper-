package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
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
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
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
    val timeline: List<TimelineEvent> = emptyList(),
    val paperKey: String = "cream",
    val paperName: String = "Ledger Cream",
    val goalPct: Int = 0,
    val dayStamp: StampSpec? = null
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

    private fun paperTierForPct(pct: Int): Pair<String, String> = when {
        pct <= 0 -> "ash" to "Ash Vellum"
        pct < 50 -> "cream" to "Ledger Cream"
        pct < 100 -> "parchment" to "Aged Parchment"
        pct < 150 -> "indigo" to "Celestial Indigo"
        else -> "gilt" to "Obsidian Gilt"
    }

    /** Automatic paper palette strictly determined by percentage of dailyGoalMinutes (never manual). */
    private fun paletteForKey(paperKey: String): ReceiptPalette = when (paperKey) {
        "ash" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#E2E0D8"),
            border = Color.parseColor("#C5C2B8"),
            ink = Color.parseColor("#343730"),
            muted = Color.parseColor("#6A6C64"),
            dash = Color.parseColor("#B5B2A8"),
            div = Color.parseColor("#C9C6BC"),
            foot = Color.parseColor("#6A6C64"),
            excuseBg = Color.argb(14, 52, 55, 48),
            excuseTxt = Color.parseColor("#4B5046"),
            green = Color.parseColor("#5B6656"),
            steady = Color.parseColor("#6E6856"),
            quiet = Color.parseColor("#4B5046"),
            cutoff = Color.parseColor("#6E624E"),
            terra = Color.parseColor("#8A544E")
        )
        "parchment" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#EBDDC0"),
            border = Color.parseColor("#BFA97A"),
            ink = Color.parseColor("#2A2114"),
            muted = Color.parseColor("#6E5C42"),
            dash = Color.parseColor("#B6A276"),
            div = Color.parseColor("#CDB990"),
            foot = Color.parseColor("#7D6B4F"),
            excuseBg = Color.argb(16, 42, 33, 20),
            excuseTxt = Color.parseColor("#4D3E2B"),
            green = Color.parseColor("#2F6B28"),
            steady = Color.parseColor("#8F6424"),
            quiet = Color.parseColor("#4A677D"),
            cutoff = Color.parseColor("#8F6424"),
            terra = Color.parseColor("#9C4C42")
        )
        "indigo" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#101829"),
            border = Color.argb(107, 148, 180, 204),
            ink = Color.parseColor("#EEF1F7"),
            muted = Color.parseColor("#9CB2C9"),
            dash = Color.parseColor("#3B4E68"),
            div = Color.parseColor("#26354B"),
            foot = Color.parseColor("#7E95B0"),
            excuseBg = Color.argb(24, 238, 241, 247),
            excuseTxt = Color.parseColor("#C8D4E3"),
            green = Color.parseColor("#9AD47E"),
            steady = Color.parseColor("#E8BF6E"),
            quiet = Color.parseColor("#94B4CC"),
            cutoff = Color.parseColor("#E2BE78"),
            terra = Color.parseColor("#D4887F")
        )
        "gilt" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#14120D"),
            border = Color.argb(140, 226, 190, 120),
            ink = Color.parseColor("#F5E2B2"),
            muted = Color.parseColor("#BFA876"),
            dash = Color.parseColor("#574A2D"),
            div = Color.parseColor("#3B321E"),
            foot = Color.parseColor("#998456"),
            excuseBg = Color.argb(24, 245, 226, 178),
            excuseTxt = Color.parseColor("#DFCA95"),
            green = Color.parseColor("#E2BE78"),
            steady = Color.parseColor("#E2BE78"),
            quiet = Color.parseColor("#BFA876"),
            cutoff = Color.parseColor("#E2BE78"),
            terra = Color.parseColor("#D49E7A")
        )
        else -> ReceiptPalette( // "cream"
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
            steady = Color.parseColor("#8F6424"),
            quiet = Color.parseColor("#4A677D"),
            cutoff = Color.parseColor("#8F6424"),
            terra = Color.parseColor("#9C4C42")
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
            val label = if (task.isNotEmpty()) "FOCUS \u00B7 $task" else "FOCUS SESSION"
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
                        excuse = ""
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
                        excuse = ""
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

        val goalPct = if (goalMin > 0) ((focusMin * 100f) / goalMin.toFloat()).roundToInt() else 0
        val (paperKey, paperName) = paperTierForPct(goalPct)

        // Reuse Batch 4's StampSpecs.monthSpecs() verbatim so grades, check-ins, and motifs never diverge.
        val monthKey = date.take(7)
        val targetDm = StampSpecs.dayMonthLabel(date)
        val targetYr = StampSpecs.yearLabel(date)
        val bestStamp = if (focusMin > 0 && monthKey.length == 7) {
            try {
                StampSpecs.monthSpecs(context, monthKey)
                    .filter { it.dayMonthLabel == targetDm && it.yearLabel == targetYr }
                    .sortedWith(
                        compareByDescending<StampSpec> { it.grade }
                            .thenByDescending { it.minutes }
                            .thenByDescending { it.endMinuteOfDay }
                    )
                    .firstOrNull()
            } catch (_: Throwable) {
                null
            }
        } else null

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
            timeline = timeline,
            paperKey = paperKey,
            paperName = paperName,
            goalPct = goalPct,
            dayStamp = bestStamp
        )
    }

    private fun drawReceiptMark(canvas: Canvas, cx: Float, cy: Float, scale: Float, ink: Int) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = ink
        }
        val ms = 0.28f * scale
        val left = ShieldPaths.createLeftBlade()
        val right = ShieldPaths.createRightBlade()
        val torso = ShieldPaths.createTorso()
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
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = Ui.MONO
            textSize = 8.4f * scale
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

    private const val PREVIEW_SCALE = 3.5f
    private const val EXPORT_SCALE = 5.0f
    private const val MAX_PREVIEW_HEIGHT_PX = 4096
    private const val MAX_EXPORT_HEIGHT_PX = 10000

    fun renderBitmap(
        context: Context,
        model: ReceiptModel,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight,
        forExport: Boolean = false
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteForKey(model.paperKey)
        val logW = 360f
        val maxH = if (forExport) MAX_EXPORT_HEIGHT_PX else MAX_PREVIEW_HEIGHT_PX
        val hasStampTotals = showStamps && (model.doneCount + model.cutoffCount + model.driftedCount > 0)
        val daySpec = model.dayStamp
        val stampLogW = when (daySpec?.format) {
            StampFormat.LANDSCAPE -> 86f
            StampFormat.WIDE -> 92f
            else -> 62f
        }
        val stampLogH = if (daySpec != null) stampLogW * SessionStamp.aspect(daySpec.format) else 0f
        val stampZoneLogH = if (daySpec != null) maxOf(98f, stampLogH + 30f) else 62f

        var scale = if (forExport) EXPORT_SCALE else PREVIEW_SCALE
        var px = 0f
        var py = 0f
        var pw = 0f
        var contentLeft = 0f
        var contentRight = 0f
        var labelLeft = 0f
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

            var linesHeight = 0f
            if (model.lines.isEmpty()) {
                linesHeight = 46f * scale
            } else {
                for (item in model.lines) {
                    var rowH = 22f * scale
                    val hasSub = item.subText.isNotBlank() || (showStamps && item.outcome.isNotBlank())
                    if (hasSub) rowH += 14f * scale
                    rowH += 7f * scale
                    linesHeight += rowH
                }
            }

            val headerHeight = 98f * scale
            timelineBlockHeight = 58f * scale
            notchY = py + headerHeight + linesHeight + timelineBlockHeight + 12f * scale
            val stubHeight = ((if (hasStampTotals) 128f else 110f) + stampZoneLogH) * scale
            paperBottom = notchY + stubHeight
            val bottomMargin = 16f * scale
            totalW = (logW * scale).roundToInt().coerceAtLeast(1)
            totalH = (paperBottom + bottomMargin).roundToInt().coerceAtLeast(1)

            if (totalH <= maxH || scale <= 0.6f) break
            val shrink = (maxH * 0.96f) / totalH.toFloat()
            scale = (scale * shrink).coerceAtLeast(0.6f)
        }
        totalH = totalH.coerceAtMost(maxH)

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

        val isDarkPaper = model.paperKey == "indigo" || model.paperKey == "gilt"
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.paper
            setShadowLayer(8f * scale, 0f, 3f * scale, Color.argb(if (isDarkPaper) 115 else 90, 0, 0, 0))
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.border
            style = Paint.Style.STROKE
            strokeWidth = 1.0f * scale
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        drawReceiptMark(canvas, totalW * 0.5f, py + 24f * scale, 1.0f * scale, pal.ink)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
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
        textPaint.typeface = Ui.MONO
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
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 10.8f * scale
            textPaint.color = pal.muted
            canvas.drawText("No activity recorded on this day.", totalW * 0.5f, y + 8f * scale, textPaint)
        } else {
            for (item in model.lines) {
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.typeface = Ui.MONO
                textPaint.textSize = 10f * scale
                textPaint.color = pal.muted
                canvas.drawText(item.timeText, contentLeft, y, textPaint)

                val hasArabicLabel = Ui.containsArabic(item.label)
                textPaint.textSize = (if (hasArabicLabel) 11.5f else 11f) * scale
                textPaint.typeface = if (hasArabicLabel) Ui.ARABIC_SERIF else Typeface.create(Ui.MONO, Typeface.BOLD)
                textPaint.color = pal.ink
                val maxLabelW = (contentRight - labelLeft - 62f * scale).coerceAtLeast(40f)
                val drawLabel = if (hasArabicLabel && item.label.startsWith("FOCUS \u00B7 ")) {
                    item.label.removePrefix("FOCUS \u00B7 ")
                } else {
                    item.label
                }
                canvas.drawText(ellipsize(drawLabel, textPaint, maxLabelW), labelLeft, y, textPaint)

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
                        textPaint.typeface = Ui.MONO
                        textPaint.textSize = 9.4f * scale
                        textPaint.color = pal.muted
                        canvas.drawText(item.subText, labelLeft, y, textPaint)
                    }
                    if (showStamps && item.outcome.isNotBlank()) {
                        textPaint.textAlign = Paint.Align.RIGHT
                        textPaint.typeface = Typeface.create(Ui.MONO, Typeface.BOLD)
                        textPaint.textSize = 9.4f * scale
                        textPaint.color = when (item.outcome) {
                            HistoryStore.OUTCOME_DONE -> pal.green
                            HistoryStore.OUTCOME_CUTOFF -> pal.cutoff
                            else -> pal.terra
                        }
                        canvas.drawText("[${item.outcome}]", contentRight, y, textPaint)
                    }
                }

                y += 22f * scale
            }
        }

        val timelineTop = notchY - timelineBlockHeight - 2f * scale
        drawDayTimelineLedger(canvas, contentLeft, contentRight, timelineTop, scale, pal, model.timeline)

        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        y = notchY + 26f * scale

        fun totalRow(k: String, v: String, bold: Boolean = false) {
            textPaint.typeface = if (bold) Typeface.create(Ui.MONO, Typeface.BOLD) else Ui.MONO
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
            totalRow("OUTCOMES (D / C / X)", "${model.doneCount} / ${model.cutoffCount} / ${model.driftedCount}")
        }

        canvas.drawLine(contentLeft, y - 9f * scale, contentRight, y - 9f * scale, divPaint)
        y += 6f * scale
        val netPrefix = if (model.netMinutes >= 0) "+" else "-"
        totalRow("NET TIME SAVED", "$netPrefix${Ui.formatDuration(abs(model.netMinutes))}", bold = true)

        val footerBaseY = paperBottom - 16f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 7.6f * scale
        textPaint.color = pal.foot
        canvas.drawText("PAPER \u00B7 ${model.paperName.uppercase(Locale.US)}", contentLeft, footerBaseY - 22f * scale, textPaint)
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, footerBaseY - 11f * scale, textPaint)
        canvas.drawText("AWARENESS " + Ui.appVersionName(context), contentLeft, footerBaseY, textPaint)

        val stampColor = when (model.stampTone) {
            "CLEAN" -> pal.green
            "STEADY" -> pal.steady
            "QUIET" -> pal.quiet
            else -> pal.terra
        }
        textPaint.typeface = Typeface.create(Ui.MONO, Typeface.BOLD)
        textPaint.textSize = 8.4f * scale
        textPaint.letterSpacing = 0.12f
        val measuredCancelW = textPaint.measureText(model.stampLabel)
        val boxW = maxOf(76f * scale, measuredCancelW + 18f * scale)
        val boxH = 22f * scale
        val cancelRotDeg = -10f
        val cRad = Math.toRadians(abs(cancelRotDeg).toDouble())
        val cRotHalfW = (boxW * 0.5f * cos(cRad) + boxH * 0.5f * sin(cRad)).toFloat()
        val cRotHalfH = (boxW * 0.5f * sin(cRad) + boxH * 0.5f * cos(cRad)).toFloat()

        val cancelCx: Float
        val cancelCy: Float
        if (daySpec != null) {
            val sw = stampLogW * scale
            val sh = stampLogH * scale
            val hHash = abs(model.date.hashCode())
            val stampTiltDeg = (if (hHash % 2 == 0) 1f else -1f) * (3.2f + ((hHash / 2) % 3) * 0.7f)
            val sRad = Math.toRadians(abs(stampTiltDeg).toDouble())
            val sRotHalfW = (sw * 0.5f * cos(sRad) + sh * 0.5f * sin(sRad)).toFloat()
            val sRotHalfH = (sw * 0.5f * sin(sRad) + sh * 0.5f * cos(sRad)).toFloat()
            val stampCx = contentRight - sRotHalfW - 4f * scale
            val stampCy = paperBottom - 16f * scale - sRotHalfH

            // Glued small postage stamp with minimal paper contact shadow; Batch 4 clips perforations & strokes dark/gilt rims.
            canvas.save()
            canvas.translate(stampCx, stampCy)
            canvas.rotate(stampTiltDeg)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (model.paperKey == "gilt" || model.paperKey == "indigo") 115 else 66, 0, 0, 0)
            }
            canvas.drawRect(
                -sw * 0.5f + 1.3f * scale, -sh * 0.5f + 1.7f * scale,
                sw * 0.5f + 1.3f * scale, sh * 0.5f + 1.7f * scale,
                shadowPaint
            )
            canvas.translate(-sw * 0.5f, -sh * 0.5f)
            SessionStamp.draw(canvas, daySpec, sw, sh)
            canvas.restore()

            // Clerk cancel overlaps ~22% of the stamp's left margin while staying strictly INSIDE the receipt paper bounds.
            val overlap = sw * 0.22f
            val desiredCx = (stampCx - sRotHalfW + overlap) - cRotHalfW
            cancelCx = desiredCx.coerceIn(contentLeft + cRotHalfW + 1f * scale, contentRight - cRotHalfW - 1f * scale)
            val desiredCy = stampCy + sRotHalfH * 0.28f
            cancelCy = desiredCy.coerceIn(notchY + cRotHalfH + 8f * scale, paperBottom - cRotHalfH - 12f * scale)
        } else {
            cancelCx = contentRight - cRotHalfW - 2f * scale
            cancelCy = (footerBaseY - 12f * scale).coerceIn(notchY + cRotHalfH + 8f * scale, paperBottom - cRotHalfH - 12f * scale)
        }

        val fm = textPaint.fontMetrics
        val textBaselineY = -(fm.descent + fm.ascent) * 0.5f
        canvas.save()
        canvas.translate(cancelCx, cancelCy)
        canvas.rotate(cancelRotDeg)
        val stampStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stampColor
            style = Paint.Style.STROKE
            strokeWidth = 1.9f * scale
            alpha = 228
        }
        val stampRect = RectF(-boxW * 0.5f, -boxH * 0.5f, boxW * 0.5f, boxH * 0.5f)
        canvas.drawRoundRect(stampRect, 3f * scale, 3f * scale, stampStroke)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = stampColor
        textPaint.alpha = 228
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
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ): Result<Unit> = TicketShare.savePngToUri(context, uri, "Could not save receipt.") {
        renderBitmap(context, model, showStamps, darkTicket, forExport = true)
    }

    fun shareReceipt(
        activity: Activity,
        model: ReceiptModel,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ) {
        val safeDate = Ui.safeFileToken(model.date, "receipt")
        TicketShare.sharePng(
            activity,
            fileName = "awareness-receipt-$safeDate.png",
            clipLabel = "Awareness Receipt",
            chooserTitle = "Share Daily Receipt",
            errorFallback = "Could not share receipt"
        ) { ctx -> renderBitmap(ctx, model, showStamps, darkTicket, forExport = true) }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showPreviewDialog(
        activity: Activity,
        date: String,
        onRequestSaveWeekly: ((WeeklyDigestModel, Boolean) -> Unit)? = null,
        onPriorityChanged: (() -> Unit)? = null,
        onDismissed: (() -> Unit)? = null,
        onRequestSave: (ReceiptModel, Boolean, Boolean) -> Unit
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val appCtx = activity.applicationContext
        var darkTicket = Ui.isLight
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        var currentDate = if (Ui.isValidDateKey(date) && date <= todayKey) date else todayKey
        var showStamps = true
        var loadedModel: ReceiptModel? = null
        var dailyLoading = false
        var shownBitmap: Bitmap? = null
        var renderToken = 0
        var showingWeekly = false
        var loadedWeeklyModel: WeeklyDigestModel? = null
        var loadedWeeklyAnchor: String? = null
        var weeklyLoading = false
        var weeklyToken = 0
        var sealCardRef: View? = null

        fun refreshSealVisibility() {
            sealCardRef?.visibility = if (!showingWeekly && currentDate == todayKey) View.VISIBLE else View.GONE
        }
        var exportBtnRef: View? = null
        var exportDialog: Dialog? = null

        fun refreshActionAvailability() {
            val ready = if (showingWeekly) {
                loadedWeeklyModel != null && !weeklyLoading
            } else {
                loadedModel != null && !dailyLoading
            }
            val a = if (ready) 1f else 0.45f
            exportBtnRef?.isEnabled = ready
            exportBtnRef?.alpha = a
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
            if (showingWeekly) {
                prevDayBtn.visibility = View.INVISIBLE
                nextDayBtn.visibility = View.INVISIBLE
                dateChipTv.text = loadedWeeklyModel?.displayRange ?: "Loading week\u2026"
                return
            }
            prevDayBtn.visibility = View.VISIBLE
            nextDayBtn.visibility = View.VISIBLE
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
            val shSt = showStamps
            Thread {
                val bmp = try {
                    renderBitmap(appCtx, m, shSt, darkTicket, forExport = false)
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
            if (!Ui.isValidDateKey(targetDate) || targetDate > todayKey) return
            currentDate = targetDate
            loadedModel = null
            dailyLoading = true
            updateNavLabels()
            refreshSealVisibility()
            refreshActionAvailability()
            val token = ++renderToken
            Thread {
                val model = try {
                    buildModel(appCtx, targetDate)
                } catch (_: Throwable) {
                    null
                }
                activity.runOnUiThread {
                    if (!dialog.isShowing || token != renderToken) return@runOnUiThread
                    dailyLoading = false
                    if (model != null) {
                        loadedModel = model
                    } else {
                        Toast.makeText(activity, "Could not load receipt for this day", Toast.LENGTH_SHORT).show()
                    }
                    updateNavLabels()
                    refreshActionAvailability()
                    if (model != null && !showingWeekly) {
                        rerender(slideDir)
                    }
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
        val stampRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
        }
        val stampLbl = TextView(activity).apply {
            text = "Show outcomes"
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
                    WeeklyDigest.renderBitmap(appCtx, wm, darkTicket, forExport = false)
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

        val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        val swipeThreshold = Ui.dpf(activity, 56f)
        var downX = 0f
        var downY = 0f
        var trackingHorizontal = false

        val scroller = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            background = Ui.roundRect(Color.parseColor("#0B0D0A"), Ui.dpf(activity, 16f), Ui.LINE, strokePx)
            setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6))
        }

        val priorityCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(activity, Ui.SAGE_SOFT, 18, Ui.SAGE_BORDER)
            setPadding(Ui.dp(activity, 14), Ui.dp(activity, 11), Ui.dp(activity, 14), Ui.dp(activity, 11))
            val statusTv = Ui.noBreak(TextView(activity).apply {
                text = if (Prefs.tomorrowPriority(activity).isNotBlank()) "Saved" else "Auto-fills Focus"
                typeface = Ui.SANS_MEDIUM
                textSize = 10.5f
                setTextColor(Ui.SAGE)
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(activity, 6))
                addView(Ui.capsLabel(activity, "Tomorrow\u2019s Priority", Ui.SAGE, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(statusTv)
            })
            addView(EditText(activity).apply {
                hint = "Anchor tomorrow\u2019s first focus task..."
                setHintTextColor(Ui.DIM)
                setTextColor(Ui.TEXT)
                typeface = Ui.SANS
                textSize = 13f
                isSingleLine = true
                setText(Prefs.tomorrowPriority(activity))
                setSelection(text.length)
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(activity, 12f), Ui.SAGE_BORDER, strokePx)
                setPadding(Ui.dp(activity, 12), Ui.dp(activity, 9), Ui.dp(activity, 12), Ui.dp(activity, 9))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val v = s?.toString() ?: ""
                        Prefs.setTomorrowPriority(activity, v)
                        statusTv.text = if (v.trim().isNotEmpty()) "Saved" else "Auto-fills Focus"
                        onPriorityChanged?.invoke()
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val modeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 2))
        }
        val dwSeg = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(activity, 99f), Ui.LINE, strokePx)
            setPadding(Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3))
        }
        val daySegBtn = Ui.noBreak(TextView(activity).apply {
            text = "Day"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setPadding(Ui.dp(activity, 13), Ui.dp(activity, 5), Ui.dp(activity, 13), Ui.dp(activity, 5))
            isClickable = true
        })
        val weekSegBtn = Ui.noBreak(TextView(activity).apply {
            text = "Week"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setPadding(Ui.dp(activity, 13), Ui.dp(activity, 5), Ui.dp(activity, 13), Ui.dp(activity, 5))
            isClickable = true
        })
        fun styleDwSeg() {
            daySegBtn.background = if (!showingWeekly) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(activity, 99f)) else null
            daySegBtn.setTextColor(if (!showingWeekly) Ui.TEXT else Ui.MUTED)
            weekSegBtn.background = if (showingWeekly) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(activity, 99f)) else null
            weekSegBtn.setTextColor(if (showingWeekly) Ui.TEXT else Ui.MUTED)
        }
        styleDwSeg()
        dwSeg.addView(daySegBtn)
        dwSeg.addView(weekSegBtn)

        val autoPaperLbl = Ui.noBreak(TextView(activity).apply {
            text = "Auto paper \u00B7 % of goal"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.MUTED)
        })

        modeRow.addView(dwSeg)
        modeRow.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        modeRow.addView(autoPaperLbl)
        card.addView(modeRow, 1)

        daySegBtn.setOnClickListener {
            if (!showingWeekly) return@setOnClickListener
            IconAnim.tapBounce(daySegBtn)
            showingWeekly = false
            styleDwSeg()
            titleTv.text = "Daily Receipt"
            dateNavRow.visibility = View.VISIBLE
            toggles.visibility = View.VISIBLE
            priorityCard.visibility = View.VISIBLE
            updateNavLabels()
            refreshSealVisibility()
            refreshActionAvailability()
            if (loadedModel != null) rerender() else loadDate(currentDate, slideDir = 0)
        }
        weekSegBtn.setOnClickListener {
            if (showingWeekly) return@setOnClickListener
            IconAnim.tapBounce(weekSegBtn)
            showingWeekly = true
            dailyLoading = false
            renderToken++
            styleDwSeg()
            titleTv.text = "Weekly Digest"
            dateNavRow.visibility = View.VISIBLE
            toggles.visibility = View.GONE
            priorityCard.visibility = View.GONE
            refreshSealVisibility()
            refreshActionAvailability()
            val anchor = currentDate
            if (loadedWeeklyModel != null && loadedWeeklyAnchor == anchor) {
                updateNavLabels()
                renderWeekly()
            } else {
                loadedWeeklyModel = null
                loadedWeeklyAnchor = null
                weeklyLoading = true
                val myWeeklyToken = ++weeklyToken
                updateNavLabels()
                refreshActionAvailability()
                Thread {
                    val wm = try {
                        WeeklyDigest.buildModel(appCtx, anchor)
                    } catch (_: Throwable) {
                        null
                    }
                    activity.runOnUiThread {
                        if (myWeeklyToken != weeklyToken) return@runOnUiThread
                        weeklyLoading = false
                        if (wm != null) {
                            loadedWeeklyModel = wm
                            loadedWeeklyAnchor = anchor
                        } else if (dialog.isShowing && showingWeekly) {
                            Toast.makeText(activity, "Could not load weekly digest", Toast.LENGTH_SHORT).show()
                        }
                        if (dialog.isShowing) {
                            updateNavLabels()
                            refreshActionAvailability()
                            if (showingWeekly && loadedWeeklyModel != null) renderWeekly()
                        }
                    }
                }.start()
            }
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

        val maxScrollH = (Ui.usableHeightPx(activity) * 0.40f).roundToInt()
        card.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxScrollH))

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(activity, 12), 0, 0)
        }
        fun showExportSheet() {
            val sheet = Dialog(activity)
            sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
            sheet.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val sheetCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                background = Ui.cardBg(activity, Ui.BG, 22, Ui.LINE_STRONG)
                setPadding(Ui.dp(activity, 18), Ui.dp(activity, 16), Ui.dp(activity, 18), Ui.dp(activity, 14))
                addView(Ui.capsLabel(activity, if (showingWeekly) "Export Weekly Digest" else "Export Daily Receipt", Ui.MUTED, 9.5f))
                addView(Ui.creamButton(activity, "Save PNG") {
                    sheet.dismiss()
                    if (showingWeekly) {
                        val wm = loadedWeeklyModel ?: return@creamButton
                        if (onRequestSaveWeekly != null) {
                            onRequestSaveWeekly(wm, darkTicket)
                        } else {
                            WeeklyDigest.shareDigest(activity, wm, darkTicket)
                        }
                    } else {
                        val m = loadedModel ?: return@creamButton
                        onRequestSave(m, showStamps, darkTicket)
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 48)).apply {
                    topMargin = Ui.dp(activity, 12)
                })
                addView(Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                    sheet.dismiss()
                    if (showingWeekly) {
                        val wm = loadedWeeklyModel ?: return@pillAction
                        WeeklyDigest.shareDigest(activity, wm, darkTicket)
                    } else {
                        val m = loadedModel ?: return@pillAction
                        shareReceipt(activity, m, showStamps, darkTicket)
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 46)).apply {
                    topMargin = Ui.dp(activity, 8)
                })
                addView(Ui.ghostButton(activity, "Cancel", Ui.MUTED) { sheet.dismiss() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 4)
                })
            }
            val sheetFrame = FrameLayout(activity).apply {
                setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), 0)
                addView(sheetCard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            }
            sheet.setContentView(sheetFrame)
            sheet.setOnDismissListener { if (exportDialog === sheet) exportDialog = null }
            exportDialog = sheet
            sheet.show()
            Ui.applyDialogSafeArea(activity, sheet, sheetFrame, sheetCard, 18, 12)
        }
        val exportBtn = Ui.pillAction(activity, "Export", Ui.CTA_BG, Ui.CTA_FG, null) {
            // لسه بيرسم: بنقول للمستخدم بدل ما الزرار يسكت من غير أي رد فعل.
            if ((showingWeekly && loadedWeeklyModel == null) || (!showingWeekly && loadedModel == null)) {
                Toast.makeText(activity, "Still rendering \u00B7 one moment", Toast.LENGTH_SHORT).show()
                return@pillAction
            }
            showExportSheet()
        }
        exportBtnRef = exportBtn
        actionRow.addView(exportBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 46)))
        refreshActionAvailability()
        card.addView(actionRow)


        val sealedAlready = ArchiveStore.isDaySealed(activity, todayKey)
        val sealHintTv = TextView(activity).apply {
            text = if (sealedAlready) {
                "Today sealed"
            } else {
                "Tap to seal today\u2019s ledger"
            }
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(if (sealedAlready) Ui.GOLD else Ui.MUTED)
        }
        val sealCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(activity, if (sealedAlready) Ui.GOLD_SOFT else Ui.SURFACE_2, 16, if (sealedAlready) Ui.GOLD_BORDER else Ui.LINE)
            setPadding(Ui.dp(activity, 14), Ui.dp(activity, 10), Ui.dp(activity, 14), Ui.dp(activity, 10))
            isClickable = !sealedAlready
            addView(sealHintTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val sealBtn = Ui.noBreak(TextView(activity).apply {
                text = if (sealedAlready) "SEALED \u2713" else "Seal today"
                typeface = Ui.MONO
                textSize = 10.5f
                setTextColor(if (sealedAlready) Ui.GOLD else Ui.CTA_FG)
                background = Ui.roundRect(if (sealedAlready) Color.TRANSPARENT else Ui.CTA_BG, Ui.dpf(activity, 99f))
                setPadding(Ui.dp(activity, 11), Ui.dp(activity, 6), Ui.dp(activity, 11), Ui.dp(activity, 6))
            })
            addView(sealBtn)
            setOnClickListener {
                if (ArchiveStore.isDaySealed(activity, todayKey)) return@setOnClickListener
                ArchiveStore.sealDay(activity, todayKey)
                ArchiveAudio.playStampThud(activity)
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                sealBtn.text = "SEALED \u2713"
                sealBtn.setTextColor(Ui.GOLD)
                sealBtn.background = null
                sealHintTv.text = "Today sealed"
                sealHintTv.setTextColor(Ui.GOLD)
                background = Ui.cardBg(activity, Ui.GOLD_SOFT, 16, Ui.GOLD_BORDER)
                isClickable = false
            }
        }
        sealCardRef = sealCard
        refreshSealVisibility()
        card.addView(sealCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(activity, 10)
        })

        card.addView(priorityCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(activity, 10)
        })

        val dialogScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val frame = FrameLayout(activity).apply {
            setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
        }
        frame.addView(dialogScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        dialog.setContentView(frame)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setOnDismissListener {
            renderToken++
            exportDialog?.dismiss()
            exportDialog = null
            previewImg.animate().cancel()
            previewImg.setImageDrawable(null)
            val old = shownBitmap
            shownBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
            onDismissed?.invoke()
        }
        dialog.show()
        Ui.applyDialogSafeArea(activity, dialog, frame, dialogScroll, 14, 12)

        loadDate(currentDate, slideDir = 0)
        return dialog
    }
}
