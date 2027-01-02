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
import kotlin.math.roundToInt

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
    val dayStamp: StampSpec? = null,
    val dayStampCount: Int = 0,
    val serialLabel: String = "",
    val streakDays: Int = 0
)

object DailyReceipt {

    private data class ReceiptPalette(
        val desk: Int,
        val paper: Int,
        val mat: Int,
        val border: Int,
        val ink: Int,
        val muted: Int,
        val dash: Int,
        val div: Int,
        val foot: Int,
        val barEmpty: Int,
        val green: Int,
        val steady: Int,
        val quiet: Int,
        val terra: Int
    )

    private fun paperTierForPct(pct: Int): Pair<String, String> = when {
        pct <= 0 -> "ash" to "Ash Vellum"
        pct < 50 -> "cream" to "Ledger Cream"
        pct < 100 -> "parchment" to "Aged Parchment"
        pct < 150 -> "indigo" to "Celestial Indigo"
        else -> "gilt" to "Obsidian Gilt"
    }

    private fun paletteForKey(paperKey: String): ReceiptPalette = when (paperKey) {
        "ash" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#E2E0D8"),
            mat = Color.parseColor("#D3D0C6"),
            border = Color.parseColor("#C5C2B8"),
            ink = Color.parseColor("#343730"),
            muted = Color.parseColor("#6A6C64"),
            dash = Color.parseColor("#B5B2A8"),
            div = Color.parseColor("#C9C6BC"),
            foot = Color.parseColor("#6A6C64"),
            barEmpty = Color.parseColor("#CBC8BE"),
            green = Color.parseColor("#5B6656"),
            steady = Color.parseColor("#6E6856"),
            quiet = Color.parseColor("#4B5046"),
            terra = Color.parseColor("#8A544E")
        )
        "parchment" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#EBDDC0"),
            mat = Color.parseColor("#DECDA9"),
            border = Color.parseColor("#BFA97A"),
            ink = Color.parseColor("#2A2114"),
            muted = Color.parseColor("#6E5C42"),
            dash = Color.parseColor("#B6A276"),
            div = Color.parseColor("#CDB990"),
            foot = Color.parseColor("#7D6B4F"),
            barEmpty = Color.parseColor("#DFCFA8"),
            green = Color.parseColor("#2F6B28"),
            steady = Color.parseColor("#8F6424"),
            quiet = Color.parseColor("#4A677D"),
            terra = Color.parseColor("#9C4C42")
        )
        "indigo" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#101829"),
            mat = Color.parseColor("#243044"),
            border = Color.argb(107, 148, 180, 204),
            ink = Color.parseColor("#EEF1F7"),
            muted = Color.parseColor("#9CB2C9"),
            dash = Color.parseColor("#3B4E68"),
            div = Color.parseColor("#26354B"),
            foot = Color.parseColor("#7E95B0"),
            barEmpty = Color.parseColor("#1D2A3D"),
            green = Color.parseColor("#9AD47E"),
            steady = Color.parseColor("#E8BF6E"),
            quiet = Color.parseColor("#94B4CC"),
            terra = Color.parseColor("#D4887F")
        )
        "gilt" -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#14120D"),
            mat = Color.parseColor("#30291F"),
            border = Color.argb(140, 226, 190, 120),
            ink = Color.parseColor("#F5E2B2"),
            muted = Color.parseColor("#BFA876"),
            dash = Color.parseColor("#574A2D"),
            div = Color.parseColor("#3B321E"),
            foot = Color.parseColor("#998456"),
            barEmpty = Color.parseColor("#2A2416"),
            green = Color.parseColor("#E2BE78"),
            steady = Color.parseColor("#E2BE78"),
            quiet = Color.parseColor("#BFA876"),
            terra = Color.parseColor("#D49E7A")
        )
        else -> ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#F3EFE2"),
            mat = Color.parseColor("#E6E0CE"),
            border = Color.parseColor("#D9D2BE"),
            ink = Color.parseColor("#16180F"),
            muted = Color.parseColor("#6E6856"),
            dash = Color.parseColor("#C2BAA4"),
            div = Color.parseColor("#D9D2BE"),
            foot = Color.parseColor("#847D6A"),
            barEmpty = Color.parseColor("#DDD6C2"),
            green = Color.parseColor("#2F6B28"),
            steady = Color.parseColor("#8F6424"),
            quiet = Color.parseColor("#4A677D"),
            terra = Color.parseColor("#9C4C42")
        )
    }

    private fun matColorForStamp(pal: ReceiptPalette, spec: StampSpec): Int {
        val isDarkReceipt = pal.paper == Color.parseColor("#101829") || pal.paper == Color.parseColor("#14120D")
        return when {
            spec.isImperforate || spec.grade >= 5 -> if (isDarkReceipt) 0xFF342C21.toInt() else pal.mat
            spec.grade == 4 -> if (isDarkReceipt) 0xFF2B3440.toInt() else pal.mat
            else -> pal.mat
        }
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

    fun buildTimelineForDate(context: Context, date: String): List<TimelineEvent> {
        val sessions = HistoryStore.sessionsForDate(context, date).sortedBy { it.timestamp }
        val checkIns = HistoryStore.checkInsForDate(context, date)
        val decisionEvents = checkIns.filter { it.decision != "BLOCK" }
        val out = ArrayList<TimelineEvent>(sessions.size + checkIns.size)
        for (s in sessions) {
            val endMin = minuteOfDay(s.timestamp)
            val startMin = (endMin - s.minutes.coerceAtLeast(1)).coerceIn(0, endMin)
            out.add(TimelineEvent("FOCUS", startMin, endMin.coerceAtLeast(startMin + 1)))
        }
        for (c in checkIns) {
            val m = minuteOfDay(c.timestamp)
            if (c.decision == "BLOCK") {
                val matchedSoon = decisionEvents.any { d ->
                    d.pkg == c.pkg && d.timestamp >= c.timestamp && d.timestamp - c.timestamp <= 5 * 60_000L
                }
                if (matchedSoon) continue
                out.add(TimelineEvent("HELD", m, (m + 1).coerceAtMost(1440)))
            } else if (c.decision == "YES") {
                out.add(TimelineEvent("PASS", m, (m + c.minutes.coerceAtLeast(1)).coerceAtMost(1440)))
            } else {
                out.add(TimelineEvent("HELD", m, (m + 1).coerceAtMost(1440)))
            }
        }
        return out
    }

    fun buildModel(context: Context, date: String): ReceiptModel {
        val dayStats = HistoryStore.dayStatsForDate(context, date)
        val sessions = HistoryStore.sessionsForDate(context, date).sortedBy { it.timestamp }
        val checkIns = HistoryStore.checkInsForDate(context, date)
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val timeline = ArrayList<TimelineEvent>(sessions.size + checkIns.size)
        for (s in sessions) {
            val endMin = minuteOfDay(s.timestamp)
            val startMin = (endMin - s.minutes.coerceAtLeast(1)).coerceIn(0, endMin)
            timeline.add(TimelineEvent("FOCUS", startMin, endMin.coerceAtLeast(startMin + 1)))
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
            } else {
                timeline.add(TimelineEvent("HELD", m, (m + 1).coerceAtMost(1440)))
                deniedCount++
            }
        }

        val focusMin = maxOf(dayStats.focusMinutes, sessions.sumOf { it.minutes })
        val passMin = maxOf(dayStats.passMinutes, passMinSum)
        val heldCount = maxOf(dayStats.blocks, deniedCount)
        val netMin = focusMin - passMin

        val (stampLabel, stampTone) = when {
            focusMin == 0 && heldCount == 0 && passesCount == 0 -> "QUIET DAY" to "QUIET"
            focusMin >= goalMin && driftedCount == 0 -> "CLEAN DAY" to "CLEAN"
            focusMin >= 25 && netMin >= 0 -> "STEADY DAY" to "STEADY"
            else -> "HEAVY DAY" to "HEAVY"
        }

        var serialLabel = ""
        val displayDate = try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
            if (d != null) {
                val cal = Calendar.getInstance().apply { time = d }
                val doy = cal.get(Calendar.DAY_OF_YEAR).toString().padStart(3, '0')
                val maxDoy = cal.getActualMaximum(Calendar.DAY_OF_YEAR)
                serialLabel = "DAY $doy/$maxDoy"
                SimpleDateFormat("EEE \u00B7 MMM d, yyyy", Locale.US).format(d).uppercase(Locale.US)
            } else date
        } catch (_: Throwable) {
            date
        }

        val goalPct = if (goalMin > 0) ((focusMin * 100f) / goalMin.toFloat()).roundToInt() else 0
        val (paperKey, paperName) = paperTierForPct(goalPct)

        val monthKey = date.take(7)
        val targetDm = StampSpecs.dayMonthLabel(date)
        val targetYr = StampSpecs.yearLabel(date)
        val daySpecs = if (focusMin > 0 && monthKey.length == 7) {
            try {
                StampSpecs.monthSpecs(context, monthKey)
                    .filter { it.dayMonthLabel == targetDm && it.yearLabel == targetYr }
                    .sortedWith(
                        compareByDescending<StampSpec> { it.grade }
                            .thenByDescending { it.minutes }
                            .thenByDescending { it.endMinuteOfDay }
                    )
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val streakToday = if (date == todayKey) Prefs.streakCount(context) else 0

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
            lines = emptyList(),
            timeline = timeline,
            paperKey = paperKey,
            paperName = paperName,
            goalPct = goalPct,
            dayStamp = daySpecs.firstOrNull(),
            dayStampCount = daySpecs.size,
            serialLabel = serialLabel,
            streakDays = streakToday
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
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = Ui.MONO
            textSize = 8.0f * scale
            color = pal.muted
            letterSpacing = 0.08f
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 0.8f * scale
        }
        val eventPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val passStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = pal.ink
            strokeWidth = 1.0f * scale
        }

        val w = right - left
        var y = topY
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("DAY TIMELINE", left, y, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("00:00 \u2014 24:00", right, y, labelPaint)
        labelPaint.letterSpacing = 0f

        y += 7f * scale
        val trackTop = y
        val trackH = 16f * scale
        val trackBot = trackTop + trackH

        eventPaint.style = Paint.Style.FILL
        eventPaint.color = pal.barEmpty
        canvas.drawRoundRect(RectF(left, trackTop, right, trackBot), 3f * scale, 3f * scale, eventPaint)

        for (h in 1..23) {
            val x = left + (h.toFloat() / 24f) * w
            canvas.drawLine(x, trackTop, x, trackBot, tickPaint)
        }

        for (ev in events) {
            val x0 = left + (ev.startMin.coerceIn(0, 1440) / 1440f) * w
            val x1 = left + (ev.endMin.coerceIn(0, 1440) / 1440f) * w
            when (ev.kind) {
                "FOCUS" -> {
                    val endX = maxOf(x1, x0 + 3.0f * scale)
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.green
                    eventPaint.alpha = 230
                    canvas.drawRoundRect(
                        RectF(x0, trackTop + 2f * scale, endX, trackBot - 2f * scale),
                        2f * scale, 2f * scale, eventPaint
                    )
                }
                "HELD" -> {
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.terra
                    eventPaint.alpha = 255
                    val hw = 1.1f * scale
                    canvas.drawRect(x0 - hw, trackTop, x0 + hw, trackBot, eventPaint)
                }
                "PASS" -> {
                    val endX = maxOf(x1, x0 + 3.0f * scale)
                    eventPaint.style = Paint.Style.FILL
                    eventPaint.color = pal.paper
                    eventPaint.alpha = 255
                    canvas.drawRect(x0, trackTop + 3f * scale, endX, trackBot - 3f * scale, eventPaint)
                    canvas.drawRect(x0, trackTop + 3f * scale, endX, trackBot - 3f * scale, passStrokePaint)
                }
            }
        }

        y = trackBot + 10.5f * scale
        labelPaint.color = pal.foot
        labelPaint.textSize = 7.4f * scale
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
        return y
    }

    private const val PREVIEW_SCALE = 3.5f
    private const val EXPORT_SCALE = 5.0f

    fun renderBitmap(
        context: Context,
        model: ReceiptModel,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight,
        forExport: Boolean = false,
        hideTask: Boolean = true
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteForKey(model.paperKey)
        val scale = if (forExport) EXPORT_SCALE else PREVIEW_SCALE
        val logW = 360f
        val px = 14f * scale
        val py = 12f * scale
        val pw = (logW - 28f) * scale
        val innerPad = 18f * scale
        val contentLeft = px + innerPad
        val contentRight = px + pw - innerPad
        val contentW = contentRight - contentLeft

        val daySpec = model.dayStamp
        val stampLogW = when (daySpec?.format) {
            StampFormat.LANDSCAPE -> 196f
            StampFormat.WIDE -> 224f
            else -> 114f
        }
        val stampLogH = if (daySpec != null) stampLogW * SessionStamp.aspect(daySpec.format) else 0f
        val extraCountLine = model.dayStampCount > 1
        val stampSectionLogH = if (daySpec != null) {
            stampLogH + 22f + (if (extraCountLine) 18f else 4f)
        } else {
            54f
        }

        val headerLogH = 74f
        val heroLogH = 62f
        val timelineLogH = 54f
        val notchY = py + (headerLogH + heroLogH + timelineLogH + stampSectionLogH + 18f) * scale
        val stubLogH = 82f
        val paperBottom = notchY + stubLogH * scale
        val totalW = (logW * scale).roundToInt().coerceAtLeast(1)
        val totalH = (paperBottom + 12f * scale).roundToInt().coerceAtLeast(1)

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

        drawReceiptMark(canvas, totalW * 0.5f, py + 23f * scale, 0.96f * scale, pal.ink)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 0.9f * scale
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.dash
            strokeWidth = 1.25f * scale
            pathEffect = DashPathEffect(floatArrayOf(4.5f * scale, 4f * scale), 0f)
        }

        var y = py + 52f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.ink
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 18f * scale
        textPaint.letterSpacing = 0.14f
        canvas.drawText("AWARENESS", totalW * 0.5f, y, textPaint)

        y += 14f * scale
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 8.4f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        val dateLine = if (model.serialLabel.isNotBlank()) "${model.displayDate} \u00B7 ${model.serialLabel}" else model.displayDate
        canvas.drawText(dateLine, totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 10f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Hero focus numeral + goal % (+ streak when viewing today)
        y += 38f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = 36f * scale
        textPaint.color = pal.ink
        canvas.drawText(Ui.formatDuration(model.focusMinutes), totalW * 0.5f, y, textPaint)

        y += 14f * scale
        textPaint.typeface = Typeface.create(Ui.MONO, Typeface.BOLD)
        textPaint.textSize = 8.5f * scale
        textPaint.color = if (model.focusMinutes > 0) pal.green else pal.muted
        textPaint.letterSpacing = 0.08f
        val heroMeta = if (model.streakDays > 0) {
            "${model.goalPct}% OF GOAL \u00B7 ${model.streakDays}D STREAK"
        } else {
            "${model.goalPct}% OF GOAL"
        }
        canvas.drawText(heroMeta, totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 10f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // 24h Day Timeline ribbon (no legend per owner choice)
        y += 15f * scale
        y = drawDayTimelineLedger(canvas, contentLeft, contentRight, y, scale, pal, model.timeline)
        y += 10f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Compact Hero Postage Stamp showcase (privacy-safe: task title hidden!)
        y += 12f * scale
        if (daySpec != null) {
            val sw = stampLogW * scale
            val sh = stampLogH * scale
            val matPad = 10f * scale
            val matW = sw + matPad * 2f
            val matH = sh + matPad * 2f
            val matX = (totalW - matW) * 0.5f
            val matRect = RectF(matX, y, matX + matW, y + matH)
            val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = matColorForStamp(pal, daySpec)
            }
            val matBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.85f * scale
                color = if (daySpec.grade >= 5 || daySpec.isImperforate) {
                    Color.argb(110, 226, 190, 120)
                } else {
                    pal.border
                }
            }
            canvas.drawRoundRect(matRect, 10f * scale, 10f * scale, matPaint)
            canvas.drawRoundRect(matRect, 10f * scale, 10f * scale, matBorder)

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDarkPaper) 96 else 56, 0, 0, 0)
            }
            canvas.drawRect(
                matX + matPad + 1.5f * scale, y + matPad + 2f * scale,
                matX + matPad + sw + 1.5f * scale, y + matPad + sh + 2f * scale,
                shadowPaint
            )
            canvas.save()
            canvas.translate(matX + matPad, y + matPad)
            SessionStamp.draw(canvas, daySpec, sw, sh, hideTask = hideTask)
            canvas.restore()

            y += matH + 14f * scale
            if (extraCountLine) {
                val extra = model.dayStampCount - 1
                textPaint.textAlign = Paint.Align.CENTER
                textPaint.typeface = Ui.MONO
                textPaint.textSize = 7.9f * scale
                textPaint.color = pal.muted
                textPaint.letterSpacing = 0.08f
                val plural = if (extra == 1) "STAMP" else "STAMPS"
                canvas.drawText("+$extra MORE $plural TODAY \u00B7 ${model.dayStampCount} BLOCKS", totalW * 0.5f, y, textPaint)
                textPaint.letterSpacing = 0f
            }
        } else {
            val quietRect = RectF(contentLeft, y, contentRight, y + 40f * scale)
            val quietPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.mat }
            canvas.drawRoundRect(quietRect, 10f * scale, 10f * scale, quietPaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 8.4f * scale
            textPaint.color = pal.muted
            textPaint.letterSpacing = 0.08f
            canvas.drawText("QUIET DAY \u00B7 NO STAMP ISSUED", totalW * 0.5f, quietRect.centerY() + 3f * scale, textPaint)
            textPaint.letterSpacing = 0f
        }

        // Perforated tear line
        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        // Clean 3-column summary totals (zero outcomes, zero private names, zero negative "SAVED")
        val colW = contentW / 3f
        val netPrefix = if (model.netMinutes >= 0) "+" else "-"
        val stats = listOf(
            Triple("HELD BACK", "${model.heldCount}", pal.ink),
            Triple("PASSES", "${model.passesCount} \u00B7 ${Ui.formatDuration(model.passMinutes)}", pal.ink),
            Triple("NET FOCUS", "$netPrefix${Ui.formatDuration(abs(model.netMinutes))}", if (model.netMinutes >= 0) pal.green else pal.terra)
        )
        val statTopY = notchY + 23f * scale
        stats.forEachIndexed { i, (k, v, vc) ->
            val cxCol = contentLeft + colW * i + colW * 0.5f
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 7.4f * scale
            textPaint.color = pal.muted
            textPaint.letterSpacing = 0.08f
            canvas.drawText(k, cxCol, statTopY, textPaint)
            textPaint.letterSpacing = 0f
            textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
            textPaint.textSize = 14.5f * scale
            textPaint.color = vc
            canvas.drawText(v, cxCol, statTopY + 18f * scale, textPaint)
            if (i < 2) {
                val dx = contentLeft + colW * (i + 1)
                canvas.drawLine(dx, statTopY - 6f * scale, dx, statTopY + 20f * scale, divPaint)
            }
        }

        val ruleY = notchY + 54f * scale
        canvas.drawLine(contentLeft, ruleY, contentRight, ruleY, divPaint)

        // Minimal single-line footer (no duplicate app name, no redundant cancel stamp)
        val footY = paperBottom - 11f * scale
        val ver = Ui.appVersionName(context)
        val leftFoot = if (ver.isNotBlank()) "AWARENESS \u00B7 v$ver" else "AWARENESS"
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 7.4f * scale
        textPaint.color = pal.foot
        textPaint.letterSpacing = 0.08f
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(leftFoot, contentLeft, footY, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("LOCAL ONLY", contentRight, footY, textPaint)
        textPaint.letterSpacing = 0f

        return bmp
    }

    fun savePngToUri(
        context: Context,
        uri: Uri,
        model: ReceiptModel,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight,
        hideTask: Boolean = true
    ): Result<Unit> = TicketShare.savePngToUri(context, uri, "Could not save receipt.") {
        renderBitmap(context, model, showStamps, darkTicket, forExport = true, hideTask = hideTask)
    }

    fun shareReceipt(
        activity: Activity,
        model: ReceiptModel,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight,
        hideTask: Boolean = true
    ) {
        val safeDate = Ui.safeFileToken(model.date, "receipt")
        TicketShare.sharePng(
            activity,
            fileName = "awareness-receipt-$safeDate.png",
            clipLabel = "Awareness Receipt",
            chooserTitle = "Share Daily Receipt",
            errorFallback = "Could not share receipt"
        ) { ctx -> renderBitmap(ctx, model, showStamps, darkTicket, forExport = true, hideTask = hideTask) }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showPreviewDialog(
        activity: Activity,
        date: String,
        onRequestSaveWeekly: ((WeeklyDigestModel, Boolean, Boolean) -> Unit)? = null,
        onPriorityChanged: (() -> Unit)? = null,
        onDismissed: (() -> Unit)? = null,
        onRequestSave: (ReceiptModel, Boolean, Boolean, Boolean) -> Unit
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val appCtx = activity.applicationContext
        val darkTicket = Ui.isLight
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        var currentDate = if (Ui.isValidDateKey(date) && date <= todayKey) date else todayKey
        val showStamps = false
        var hideTask = true
        var loadedModel: ReceiptModel? = null
        var dailyLoading = false
        var shownBitmap: Bitmap? = null
        var renderToken = 0
        var showingWeekly = false
        var loadedWeeklyModel: WeeklyDigestModel? = null
        var loadedWeeklyAnchor: String? = null
        var weeklyLoading = false
        var weeklyToken = 0
        var exportBtnRef: View? = null
        var exportDialog: Dialog? = null
        var sealCardRef: View? = null

        fun refreshSealVisibility() {
            sealCardRef?.visibility = if (!showingWeekly && currentDate == todayKey) View.VISIBLE else View.GONE
        }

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
        val titleTv = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Daily Receipt"
            typeface = Ui.SERIF
            textSize = 22f
            setTextColor(Ui.TEXT)
        })
        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(Ui.circleIconButton(activity, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        card.addView(headerRow)

        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        val dateNavRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 6))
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
        val dateChipTv = Ui.singleLineEllipsize(TextView(activity).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
        })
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
            prevDayBtn.visibility = View.VISIBLE
            nextDayBtn.visibility = View.VISIBLE
            if (showingWeekly) {
                val isCurrentWk = currentDate >= todayKey
                nextDayBtn.isEnabled = !isCurrentWk
                nextDayBtn.alpha = if (isCurrentWk) 0.35f else 1f
                dateChipTv.text = loadedWeeklyModel?.displayRange ?: "Loading week\u2026"
                return
            }
            val isToday = currentDate >= todayKey
            nextDayBtn.isEnabled = !isToday
            nextDayBtn.alpha = if (isToday) 0.35f else 1f
            dateChipTv.text = if (currentDate == todayKey) {
                if (Prefs.hasSeenReceiptSwipeHint(activity)) "Today" else "Today \u00B7 Swipe right for past days"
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
            Thread {
                val bmp = try {
                    renderBitmap(appCtx, m, showStamps, darkTicket, forExport = false, hideTask = hideTask)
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

        fun renderWeekly() {
            val wm = loadedWeeklyModel ?: return
            val token = ++renderToken
            Thread {
                val bmp = try {
                    WeeklyDigest.renderBitmap(appCtx, wm, darkTicket, forExport = false, hideTask = hideTask)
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

        fun loadWeekAnchor(targetAnchor: String, slideDir: Int) {
            val clamped = if (targetAnchor > todayKey) todayKey else targetAnchor
            currentDate = clamped
            loadedWeeklyModel = null
            loadedWeeklyAnchor = null
            weeklyLoading = true
            val myWeeklyToken = ++weeklyToken
            updateNavLabels()
            refreshActionAvailability()
            Thread {
                val wm = try { WeeklyDigest.buildModel(appCtx, clamped) } catch (_: Throwable) { null }
                activity.runOnUiThread {
                    if (myWeeklyToken != weeklyToken) return@runOnUiThread
                    weeklyLoading = false
                    if (wm != null) {
                        loadedWeeklyModel = wm
                        loadedWeeklyAnchor = clamped
                    }
                    if (dialog.isShowing && showingWeekly) {
                        updateNavLabels()
                        refreshActionAvailability()
                        if (wm != null) {
                            previewImg.animate().cancel()
                            previewImg.alpha = 0f
                            previewImg.translationX = slideDir * Ui.dpf(activity, 24f)
                            previewImg.animate().alpha(1f).translationX(0f).setDuration(220L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                            renderWeekly()
                        }
                    }
                }
            }.start()
        }

        prevDayBtn.setOnClickListener {
            IconAnim.tapBounce(prevDayBtn)
            if (showingWeekly) loadWeekAnchor(shiftDateKey(currentDate, -7), slideDir = -1)
            else loadDate(shiftDateKey(currentDate, -1), slideDir = -1)
        }
        nextDayBtn.setOnClickListener {
            if (currentDate >= todayKey) return@setOnClickListener
            IconAnim.tapBounce(nextDayBtn)
            if (showingWeekly) loadWeekAnchor(shiftDateKey(currentDate, 7), slideDir = 1)
            else loadDate(shiftDateKey(currentDate, 1), slideDir = 1)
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

        val privacyBtn = Ui.noBreak(TextView(activity).apply {
            text = "Task hidden"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(activity, 99f), Ui.SAGE_BORDER, strokePx)
            setPadding(Ui.dp(activity, 10), Ui.dp(activity, 5), Ui.dp(activity, 10), Ui.dp(activity, 5))
            isClickable = true; isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                hideTask = !hideTask
                text = if (hideTask) "Task hidden" else "Task shown"
                setTextColor(if (hideTask) Ui.SAGE else Ui.TEXT)
                background = Ui.roundRect(
                    if (hideTask) Ui.SAGE_SOFT else Ui.SURFACE_2,
                    Ui.dpf(activity, 99f),
                    if (hideTask) Ui.SAGE_BORDER else Ui.LINE_STRONG,
                    strokePx
                )
                if (showingWeekly) renderWeekly() else rerender()
            }
        })

        modeRow.addView(dwSeg)
        modeRow.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        modeRow.addView(privacyBtn)
        card.addView(modeRow, 1)

        daySegBtn.setOnClickListener {
            if (!showingWeekly) return@setOnClickListener
            IconAnim.tapBounce(daySegBtn)
            showingWeekly = false
            styleDwSeg()
            titleTv.text = "Daily Receipt"
            dateNavRow.visibility = View.VISIBLE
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
                            dx < -swipeThreshold && currentDate < todayKey -> {
                                Prefs.markReceiptSwipeHintSeen(activity)
                                loadDate(shiftDateKey(currentDate, 1), slideDir = 1)
                            }
                            dx > swipeThreshold -> {
                                Prefs.markReceiptSwipeHintSeen(activity)
                                loadDate(shiftDateKey(currentDate, -1), slideDir = -1)
                            }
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

        val isLandDlg = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val maxScrollH = (Ui.usableHeightPx(activity) * (if (isLandDlg) 0.66f else 0.48f)).roundToInt()
        var landSideCol: LinearLayout? = null
        if (isLandDlg) {
            card.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(scroller, LinearLayout.LayoutParams(0, maxScrollH, 1.1f).apply { marginEnd = Ui.dp(activity, 14) })
                val sideCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; tag = "dlg_side" }
                landSideCol = sideCol
                addView(sideCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        } else {
            card.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxScrollH))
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
                            onRequestSaveWeekly(wm, darkTicket, hideTask)
                        } else {
                            WeeklyDigest.shareDigest(activity, wm, darkTicket, hideTask)
                        }
                    } else {
                        val m = loadedModel ?: return@creamButton
                        onRequestSave(m, showStamps, darkTicket, hideTask)
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 48)).apply {
                    topMargin = Ui.dp(activity, 12)
                })
                addView(Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                    sheet.dismiss()
                    if (showingWeekly) {
                        val wm = loadedWeeklyModel ?: return@pillAction
                        WeeklyDigest.shareDigest(activity, wm, darkTicket, hideTask)
                    } else {
                        val m = loadedModel ?: return@pillAction
                        shareReceipt(activity, m, showStamps, darkTicket, hideTask)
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
            if ((showingWeekly && loadedWeeklyModel == null) || (!showingWeekly && loadedModel == null)) {
                Toast.makeText(activity, "Still rendering \u00B7 one moment", Toast.LENGTH_SHORT).show()
                return@pillAction
            }
            showExportSheet()
        }
        exportBtnRef = exportBtn
        val actionHost = landSideCol ?: card
        actionHost.addView(exportBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 46)).apply {
            topMargin = Ui.dp(activity, if (landSideCol != null) 0 else 12)
        })
        refreshActionAvailability()

        val sealedAlready = ArchiveStore.isDaySealed(activity, todayKey)
        val sealHintTv = TextView(activity).apply {
            text = if (sealedAlready) "Today sealed" else "Tap to seal today\u2019s ledger"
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
        actionHost.addView(sealCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(activity, 10)
        })

        actionHost.addView(priorityCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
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
        Ui.animateDialogIn(card)

        loadDate(currentDate, slideDir = 0)
        return dialog
    }
}
