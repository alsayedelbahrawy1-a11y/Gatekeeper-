package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class WeeklyDigestModel(
    val startDate: String,
    val endDate: String,
    val displayRange: String,
    val focusMinutes: Int,
    val prevFocusMinutes: Int,
    val deltaText: String,
    val deltaPositive: Boolean?,
    val heldCount: Int,
    val passesCount: Int,
    val passMinutes: Int,
    val topTemptedApp: String,
    val topTemptedCount: Int,
    val dailyFocus: List<Pair<String, Int>>,
    val stampLabel: String,
    val stampTone: String,
    val paperStyle: String = "standard",
    val paperName: String = "Ledger Cream",
    val topTasks: List<Pair<String, Int>> = emptyList(),
    val weekGoalPct: Int = 0,
    val driftedCount: Int = 0,
    val bestStamp: StampSpec? = null,
    val weekStampCount: Int = 0,
    val serialLabel: String = "",
    val streakDays: Int = 0
)

object WeeklyDigest {

    private data class DigestPalette(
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
        val gold: Int,
        val terra: Int
    )

    private fun paletteFor(paperStyle: String): DigestPalette = when (paperStyle) {
        "ash" -> DigestPalette(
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
            gold = Color.parseColor("#6E6856"),
            terra = Color.parseColor("#8A544E")
        )
        "indigo" -> DigestPalette(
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
            gold = Color.parseColor("#E2BE78"),
            terra = Color.parseColor("#D4887F")
        )
        "obsidian_gold" -> DigestPalette(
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
            gold = Color.parseColor("#D96B62"),
            terra = Color.parseColor("#D49E7A")
        )
        "parchment" -> DigestPalette(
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
            gold = Color.parseColor("#8F6424"),
            terra = Color.parseColor("#9C4C42")
        )
        else -> DigestPalette(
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
            gold = Color.parseColor("#9A6B1A"),
            terra = Color.parseColor("#9C4C42")
        )
    }

    private fun matColorForStamp(pal: DigestPalette, spec: StampSpec): Int {
        val isDarkReceipt = pal.paper == Color.parseColor("#101829") || pal.paper == Color.parseColor("#14120D")
        return when {
            spec.isImperforate || spec.grade >= 5 -> if (isDarkReceipt) 0xFF342C21.toInt() else pal.mat
            spec.grade == 4 -> if (isDarkReceipt) 0xFF2B3440.toInt() else pal.mat
            else -> pal.mat
        }
    }

    private fun dateWindowEnding(anchorDate: String, daysBack: Int, count: Int): List<String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val anchor = try {
            fmt.parse(anchorDate) ?: Date()
        } catch (_: Throwable) {
            Date()
        }
        val cal = Calendar.getInstance().apply {
            time = anchor
            add(Calendar.DAY_OF_YEAR, -daysBack)
        }
        val out = ArrayList<String>(count)
        for (i in 0 until count) {
            out.add(fmt.format(cal.time))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    private fun formatRangeLabel(startDate: String, endDate: String): String {
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outFmt = SimpleDateFormat("MMM d", Locale.US)
        return try {
            val s = inFmt.parse(startDate)
            val e = inFmt.parse(endDate)
            if (s != null && e != null) {
                "${outFmt.format(s)} \u2013 ${outFmt.format(e)}".uppercase(Locale.US)
            } else {
                "$startDate \u2013 $endDate"
            }
        } catch (_: Throwable) {
            "$startDate \u2013 $endDate"
        }
    }

    fun buildModel(context: Context, anchorDate: String): WeeklyDigestModel {
        val currDates = dateWindowEnding(anchorDate, daysBack = 6, count = 7)
        val prevDates = dateWindowEnding(anchorDate, daysBack = 13, count = 7)
        val currSet = currDates.toSet()
        val prevSet = prevDates.toSet()
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val currSessionsByDate = HistoryStore.sessionsForDates(context, currSet).groupBy { it.date }
        val prevSessionsByDate = HistoryStore.sessionsForDates(context, prevSet).groupBy { it.date }

        var currFocusTotal = 0
        var currHeldTotal = 0
        var currPassesTotal = 0
        var currPassMinTotal = 0
        val dailyFocus = ArrayList<Pair<String, Int>>(7)

        val dayStats = HistoryStore.dayStatsForDates(context, currDates + prevDates)

        for (d in currDates) {
            val ds = dayStats[d] ?: DayStats(d, 0, 0, 0, 0)
            val sessSum = currSessionsByDate[d].orEmpty().sumOf { it.minutes }
            val dayFocus = maxOf(ds.focusMinutes, sessSum)
            currFocusTotal += dayFocus
            currHeldTotal += ds.blocks
            currPassesTotal += ds.passes
            currPassMinTotal += ds.passMinutes
            dailyFocus.add(Ui.dayShortLabel(d) to dayFocus)
        }

        var prevFocusTotal = 0
        for (d in prevDates) {
            val ds = dayStats[d] ?: DayStats(d, 0, 0, 0, 0)
            val sessSum = prevSessionsByDate[d].orEmpty().sumOf { it.minutes }
            prevFocusTotal += maxOf(ds.focusMinutes, sessSum)
        }

        val (deltaText, deltaPositive) = when {
            prevFocusTotal == 0 && currFocusTotal == 0 -> "0%" to null
            prevFocusTotal == 0 && currFocusTotal > 0 -> "NEW" to true
            else -> {
                val pct = (((currFocusTotal - prevFocusTotal) * 100f) / prevFocusTotal.toFloat()).roundToInt()
                val sign = if (pct > 0) "+" else ""
                "$sign$pct%" to when {
                    pct > 0 -> true
                    pct < 0 -> false
                    else -> null
                }
            }
        }

        val checkIns = HistoryStore.checkInsForDates(context, currSet)
        val decisionPassSum = checkIns.filter { it.decision == "YES" }.sumOf { it.minutes }
        val decisionPassCnt = checkIns.count { it.decision == "YES" }
        val decisionDeniedCnt = checkIns.count { it.decision == "NO" }
        val driftedCount = checkIns.count { it.decision == "YES" && !it.emergency && it.outcome == HistoryStore.OUTCOME_DRIFTED }
        val finalPasses = maxOf(currPassesTotal, decisionPassCnt)
        val finalPassMin = maxOf(currPassMinTotal, decisionPassSum)
        val finalHeld = maxOf(currHeldTotal, decisionDeniedCnt)

        val weeklyGoal = goalMin * 7
        val weekPct = if (weeklyGoal > 0) ((currFocusTotal * 100f) / weeklyGoal.toFloat()).roundToInt() else 0
        val (paperStyle, paperName) = when {
            weekPct <= 0 -> "ash" to "Ash Vellum"
            weekPct < 50 -> "standard" to "Ledger Cream"
            weekPct < 100 -> "parchment" to "Aged Parchment"
            weekPct < 150 -> "indigo" to "Celestial Indigo"
            else -> "obsidian_gold" to "Obsidian Gilt"
        }

        val (weekStampLabel, stampTone) = when {
            currFocusTotal == 0 && finalHeld == 0 && finalPasses == 0 -> "QUIET WEEK" to "QUIET"
            driftedCount == 0 && currFocusTotal >= goalMin * 4 && currFocusTotal >= finalPassMin * 2 -> "CLEAN WEEK" to "CLEAN"
            currFocusTotal >= 120 && currFocusTotal >= finalPassMin -> "STEADY WEEK" to "STEADY"
            else -> "HEAVY WEEK" to "HEAVY"
        }

        val monthKeys = currDates.map { it.take(7) }.distinct()
        val allowedDates = HashSet<String>(currDates.size)
        for (d in currDates) allowedDates.add("${StampSpecs.dayMonthLabel(d)}|${StampSpecs.yearLabel(d)}")
        val weekSpecs = ArrayList<StampSpec>()
        for (mk in monthKeys) {
            try {
                for (sp in StampSpecs.monthSpecs(context, mk)) {
                    if ("${sp.dayMonthLabel}|${sp.yearLabel}" in allowedDates) {
                        weekSpecs.add(sp)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        weekSpecs.sortWith(
            compareByDescending<StampSpec> { it.grade }
                .thenByDescending { it.minutes }
                .thenByDescending { it.endMinuteOfDay }
        )

        val serialLabel = try {
            val endD = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(currDates.last())
            if (endD != null) {
                val cal = Calendar.getInstance().apply {
                    time = endD
                    firstDayOfWeek = Prefs.weekStartDay(context)
                    minimalDaysInFirstWeek = 4
                }
                "WK ${cal.get(Calendar.WEEK_OF_YEAR).toString().padStart(2, '0')}"
            } else ""
        } catch (_: Throwable) {
            ""
        }

        val streakDays = if (currDates.last() == todayKey) Prefs.streakCount(context) else 0

        return WeeklyDigestModel(
            startDate = currDates.first(),
            endDate = currDates.last(),
            displayRange = formatRangeLabel(currDates.first(), currDates.last()),
            focusMinutes = currFocusTotal,
            prevFocusMinutes = prevFocusTotal,
            deltaText = deltaText,
            deltaPositive = deltaPositive,
            heldCount = finalHeld,
            passesCount = finalPasses,
            passMinutes = finalPassMin,
            topTemptedApp = "",
            topTemptedCount = 0,
            dailyFocus = dailyFocus,
            stampLabel = weekStampLabel,
            stampTone = stampTone,
            paperStyle = paperStyle,
            paperName = paperName,
            topTasks = emptyList(),
            weekGoalPct = weekPct,
            driftedCount = driftedCount,
            bestStamp = weekSpecs.firstOrNull(),
            weekStampCount = weekSpecs.size,
            serialLabel = serialLabel,
            streakDays = streakDays
        )
    }

    private fun drawMark(canvas: Canvas, cx: Float, cy: Float, scale: Float, ink: Int) {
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

    private const val PREVIEW_SCALE = 3.5f
    private const val EXPORT_SCALE = 5.0f

    fun renderBitmap(
        context: Context,
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight,
        forExport: Boolean = false,
        hideTask: Boolean = true
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteFor(model.paperStyle)
        val scale = if (forExport) EXPORT_SCALE else PREVIEW_SCALE
        val logW = 360f
        val px = 14f * scale
        val py = 12f * scale
        val pw = (logW - 28f) * scale
        val innerPad = 18f * scale
        val contentLeft = px + innerPad
        val contentRight = px + pw - innerPad
        val contentW = contentRight - contentLeft

        val bestSpec = model.bestStamp
        val stampLogW = when (bestSpec?.format) {
            StampFormat.LANDSCAPE -> 196f
            StampFormat.WIDE -> 224f
            else -> 114f
        }
        val stampLogH = if (bestSpec != null) stampLogW * SessionStamp.aspect(bestSpec.format) else 0f
        val extraCountLine = model.weekStampCount > 1
        val stampSectionLogH = if (bestSpec != null) {
            stampLogH + 22f + (if (extraCountLine) 18f else 4f)
        } else {
            54f
        }

        val headerLogH = 74f
        val heroLogH = 62f
        val barsLogH = 74f
        val notchY = py + (headerLogH + heroLogH + barsLogH + stampSectionLogH + 18f) * scale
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

        val isDarkPaper = model.paperStyle == "indigo" || model.paperStyle == "obsidian_gold"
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

        drawMark(canvas, totalW * 0.5f, py + 23f * scale, 0.96f * scale, pal.ink)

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
        val rangeLine = if (model.serialLabel.isNotBlank()) "${model.displayRange} \u00B7 ${model.serialLabel}" else model.displayRange
        canvas.drawText(rangeLine, totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 10f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Hero weekly focus total + delta + goal % (+ streak when viewing current week)
        y += 38f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = 36f * scale
        textPaint.color = pal.ink
        canvas.drawText(Ui.formatDuration(model.focusMinutes), totalW * 0.5f, y, textPaint)

        y += 14f * scale
        textPaint.typeface = Typeface.create(Ui.MONO, Typeface.BOLD)
        textPaint.textSize = 8.4f * scale
        textPaint.color = when (model.deltaPositive) {
            true -> pal.green
            false -> pal.terra
            null -> pal.muted
        }
        textPaint.letterSpacing = 0.07f
        val meta = buildString {
            append(model.deltaText).append(" VS PREV WK")
            append(" \u00B7 ").append(model.weekGoalPct).append("% OF GOAL")
            if (model.streakDays > 0) append(" \u00B7 ").append(model.streakDays).append("D")
        }
        canvas.drawText(meta, totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 10f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // 7-day bar rhythm (with gold Best Day)
        y += 15f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 8.0f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        canvas.drawText("7-DAY RHYTHM", contentLeft, y, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("PREV ${Ui.formatDuration(model.prevFocusMinutes)}", contentRight, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 8f * scale
        val bestDayVal = model.dailyFocus.maxOfOrNull { it.second } ?: 0
        val bestDayIdx = if (bestDayVal > 0) model.dailyFocus.indexOfFirst { it.second == bestDayVal } else -1
        val maxDayMin = bestDayVal.coerceAtLeast(30)
        val barAreaH = 38f * scale
        val colW7 = contentW / 7f
        val barW = colW7 * 0.48f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val barRect = RectF()
        model.dailyFocus.forEachIndexed { idx, (lbl, mins) ->
            val isBest = idx == bestDayIdx
            val cx = contentLeft + colW7 * idx + colW7 * 0.5f
            val h = if (mins > 0) ((mins.toFloat() / maxDayMin.toFloat()) * barAreaH).coerceAtLeast(4f * scale) else 3f * scale
            barPaint.color = when {
                isBest -> pal.gold
                mins > 0 -> pal.green
                else -> pal.barEmpty
            }
            barRect.set(cx - barW * 0.5f, y + barAreaH - h, cx + barW * 0.5f, y + barAreaH)
            canvas.drawRoundRect(barRect, 3f * scale, 3f * scale, barPaint)

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Ui.MONO
            textPaint.textSize = 7.8f * scale
            textPaint.color = if (isBest) pal.gold else pal.muted
            canvas.drawText(lbl, cx, y + barAreaH + 11f * scale, textPaint)
        }

        y += barAreaH + 19f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Best Stamp of the Week centerpiece (privacy-safe: task title hidden!)
        y += 12f * scale
        if (bestSpec != null) {
            val sw = stampLogW * scale
            val sh = stampLogH * scale
            val matPad = 10f * scale
            val matW = sw + matPad * 2f
            val matH = sh + matPad * 2f
            val matX = (totalW - matW) * 0.5f
            val matRect = RectF(matX, y, matX + matW, y + matH)
            val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = matColorForStamp(pal, bestSpec)
            }
            val matBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.85f * scale
                color = if (bestSpec.grade >= 5 || bestSpec.isImperforate) {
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
            SessionStamp.draw(canvas, bestSpec, sw, sh, hideTask = hideTask)
            canvas.restore()

            y += matH + 14f * scale
            if (extraCountLine) {
                val extra = model.weekStampCount - 1
                textPaint.textAlign = Paint.Align.CENTER
                textPaint.typeface = Ui.MONO
                textPaint.textSize = 7.9f * scale
                textPaint.color = pal.muted
                textPaint.letterSpacing = 0.08f
                val plural = if (extra == 1) "STAMP" else "STAMPS"
                canvas.drawText("BEST STAMP \u00B7 +$extra MORE $plural THIS WEEK", totalW * 0.5f, y, textPaint)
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
            canvas.drawText("QUIET WEEK \u00B7 NO STAMP ISSUED", totalW * 0.5f, quietRect.centerY() + 3f * scale, textPaint)
            textPaint.letterSpacing = 0f
        }

        // Perforated tear line
        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        // Clean 3-column summary totals (no private apps, no private tasks, no cancel stamp)
        val colW = contentW / 3f
        val netMin = model.focusMinutes - model.passMinutes
        val netPrefix = if (netMin >= 0) "+" else "-"
        val stats = listOf(
            Triple("HELD BACK", "${model.heldCount}", pal.ink),
            Triple("PASSES", "${model.passesCount} \u00B7 ${Ui.formatDuration(model.passMinutes)}", pal.ink),
            Triple("NET FOCUS", "$netPrefix${Ui.formatDuration(abs(netMin))}", if (netMin >= 0) pal.green else pal.terra)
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

        // Minimal single-line footer (no duplicate app name, no cancel stamp)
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
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight,
        hideTask: Boolean = true
    ): Result<Unit> = TicketShare.savePngToUri(context, uri, "Could not save weekly digest.") {
        renderBitmap(context, model, darkTicket, forExport = true, hideTask = hideTask)
    }

    fun shareDigest(
        activity: Activity,
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight,
        hideTask: Boolean = true
    ) {
        val safeDate = Ui.safeFileToken(model.endDate, "week")
        TicketShare.sharePng(
            activity,
            fileName = "awareness-weekly-$safeDate.png",
            clipLabel = "Awareness Weekly Digest",
            chooserTitle = "Share Weekly Digest",
            errorFallback = "Could not share weekly digest"
        ) { ctx -> renderBitmap(ctx, model, darkTicket, forExport = true, hideTask = hideTask) }
    }
}
