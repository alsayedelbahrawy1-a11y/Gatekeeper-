package com.alsayed.gatekeeper

import android.app.Activity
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
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val topReason: String,
    val topReasonCount: Int,
    val dailyFocus: List<Pair<String, Int>>,
    val stampLabel: String,
    val stampTone: String // "CLEAN" | "STEADY" | "QUIET" | "HEAVY"
)

/**
 * Ticket-styled Weekly Digest summary rendered at 3.5x print scale with perforation notches,
 * dynamic rotated stamp bounding box, and PNG save/share via FileProvider.
 */
object WeeklyDigest {

    private data class DigestPalette(
        val desk: Int,
        val paper: Int,
        val border: Int,
        val ink: Int,
        val muted: Int,
        val dash: Int,
        val div: Int,
        val foot: Int,
        val boxBg: Int,
        val boxTxt: Int,
        val barEmpty: Int,
        val green: Int,
        val steady: Int,
        val quiet: Int,
        val terra: Int
    )

    private fun paletteFor(darkTicket: Boolean): DigestPalette = if (darkTicket) {
        DigestPalette(
            desk = Color.parseColor("#E2DDD0"),
            paper = Color.parseColor("#191D16"),
            border = Color.argb(42, 242, 241, 232),
            ink = Color.parseColor("#F3EFE2"),
            muted = Color.parseColor("#A9AFA2"),
            dash = Color.parseColor("#4D5347"),
            div = Color.parseColor("#353B30"),
            foot = Color.parseColor("#7E8577"),
            boxBg = Color.argb(26, 243, 239, 226),
            boxTxt = Color.parseColor("#D5D2C6"),
            barEmpty = Color.parseColor("#2E342A"),
            green = Color.parseColor("#9AD47E"),
            steady = Color.parseColor("#E8BF6E"),
            quiet = Color.parseColor("#94B4CC"),
            terra = Color.parseColor("#EA897F")
        )
    } else {
        DigestPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#F3EFE2"),
            border = Color.parseColor("#D9D2BE"),
            ink = Color.parseColor("#16180F"),
            muted = Color.parseColor("#6E6856"),
            dash = Color.parseColor("#C2BAA4"),
            div = Color.parseColor("#D9D2BE"),
            foot = Color.parseColor("#847D6A"),
            boxBg = Color.argb(15, 22, 24, 15),
            boxTxt = Color.parseColor("#544F42"),
            barEmpty = Color.parseColor("#DDD6C2"),
            green = Color.parseColor("#2F6B28"),
            steady = Color.parseColor("#9A6B1A"),
            quiet = Color.parseColor("#4A677D"),
            terra = Color.parseColor("#B5443A")
        )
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

    private fun formatHoursCompact(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        return if (safe >= 60) {
            String.format(Locale.US, "%.1fh", safe / 60f)
        } else {
            "${safe}m"
        }
    }

    fun buildModel(context: Context, anchorDate: String): WeeklyDigestModel {
        val currDates = dateWindowEnding(anchorDate, daysBack = 6, count = 7)
        val prevDates = dateWindowEnding(anchorDate, daysBack = 13, count = 7)
        val currSet = currDates.toSet()
        val prevSet = prevDates.toSet()
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }

        val currSessionsByDate = HistoryStore.sessionsForDates(context, currSet).groupBy { it.date }
        val prevSessionsByDate = HistoryStore.sessionsForDates(context, prevSet).groupBy { it.date }

        var currFocusTotal = 0
        var currHeldTotal = 0
        var currPassesTotal = 0
        var currPassMinTotal = 0
        val dailyFocus = ArrayList<Pair<String, Int>>(7)

        // الأيام الأربعتاشر بتتقرأ مرة واحدة بدل ١٤ قراءة لملف الأيام.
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
        val finalPasses = maxOf(currPassesTotal, decisionPassCnt)
        val finalPassMin = maxOf(currPassMinTotal, decisionPassSum)
        val finalHeld = maxOf(currHeldTotal, decisionDeniedCnt)

        val decisionsByPkg = checkIns.filter { it.decision != "BLOCK" }.groupBy { it.pkg }
        data class AppAcc(var label: String, var count: Int = 0, var passMin: Int = 0)
        val appCounts = HashMap<String, AppAcc>()
        for (c in checkIns) {
            if (c.decision == "BLOCK") {
                val matchedSoon = decisionsByPkg[c.pkg].orEmpty().any { d ->
                    d.timestamp >= c.timestamp && d.timestamp - c.timestamp <= 5 * 60_000L
                }
                if (matchedSoon) continue
            }
            val acc = appCounts.getOrPut(c.pkg) { AppAcc(c.appLabel.ifBlank { c.pkg }) }
            if (c.appLabel.isNotBlank()) acc.label = c.appLabel
            acc.count++
            if (c.decision == "YES") acc.passMin += c.minutes
        }
        val topAppEntry = appCounts.values.maxWithOrNull(compareBy<AppAcc> { it.count }.thenBy { it.passMin })
        val topAppLabel = topAppEntry?.label ?: "None"
        val topAppCount = topAppEntry?.count ?: 0

        // Most frequent normalized check-in reason
        data class ReasonAcc(var display: String, var count: Int = 0, var latestTs: Long = 0L)
        val reasonCounts = HashMap<String, ReasonAcc>()
        for (c in checkIns) {
            if (c.decision == "BLOCK" || c.emergency || c.reason.isBlank()) continue
            val norm = HistoryStore.normalizeReasonKey(c.reason)
            if (norm.length < 2) continue
            val acc = reasonCounts.getOrPut(norm) { ReasonAcc(c.reason.trim(), 0, c.timestamp) }
            acc.count++
            if (c.timestamp >= acc.latestTs) {
                acc.latestTs = c.timestamp
                acc.display = c.reason.trim()
            }
        }
        val topReasonEntry = reasonCounts.values.maxWithOrNull(compareBy<ReasonAcc> { it.count }.thenBy { it.latestTs })
        val topReasonText = topReasonEntry?.display ?: "None recorded"
        val topReasonCount = topReasonEntry?.count ?: 0

        val (stampLabel, stampTone) = when {
            currFocusTotal == 0 && finalHeld == 0 && finalPasses == 0 -> "QUIET DAY" to "QUIET"
            currFocusTotal >= goalMin * 4 && currFocusTotal >= finalPassMin * 2 -> "CLEAN DAY" to "CLEAN"
            currFocusTotal >= 120 && currFocusTotal >= finalPassMin -> "STEADY DAY" to "STEADY"
            else -> "HEAVY DAY" to "HEAVY"
        }

        val weekStampLabel = when (stampTone) {
            "CLEAN" -> "CLEAN WEEK"
            "STEADY" -> "STEADY WEEK"
            "QUIET" -> "QUIET WEEK"
            else -> "HEAVY WEEK"
        }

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
            topTemptedApp = topAppLabel,
            topTemptedCount = topAppCount,
            topReason = topReasonText,
            topReasonCount = topReasonCount,
            dailyFocus = dailyFocus,
            stampLabel = weekStampLabel,
            stampTone = stampTone
        )
    }

    private fun drawMark(canvas: Canvas, cx: Float, cy: Float, scale: Float, ink: Int) {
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

    private fun buildReasonLayout(text: String, widthPx: Int, paint: TextPaint): StaticLayout {
        val clean = if (text == "None recorded") text else "\u201C${text.take(140)}\u201D"
        return StaticLayout.Builder
            .obtain(clean, 0, clean.length, paint, widthPx.coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setIncludePad(false)
            .setLineSpacing(2f, 1.15f)
            .build()
    }

    fun renderBitmap(
        context: Context,
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteFor(darkTicket)
        val scale = 3.5f
        val logW = 360f
        val px = 14f * scale
        val py = 14f * scale
        val pw = (logW - 28f) * scale
        val innerPad = 18f * scale
        val contentLeft = px + innerPad
        val contentRight = px + pw - innerPad
        val contentWidth = (contentRight - contentLeft).roundToInt()

        val reasonPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = pal.boxTxt
            textSize = 11.2f * scale
            typeface = Ui.SANS
        }
        val reasonLayout = buildReasonLayout(model.topReason, contentWidth - (18f * scale).roundToInt(), reasonPaint)

        val headerH = 98f * scale
        val heroAndBarsH = 128f * scale
        val insightsH = 92f * scale + reasonLayout.height + 24f * scale
        val notchY = py + headerH + heroAndBarsH + insightsH
        val stubH = 144f * scale
        val paperBottom = notchY + stubH
        val bottomMargin = 16f * scale

        val totalW = (logW * scale).roundToInt()
        val totalH = (paperBottom + bottomMargin).roundToInt()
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
            strokeWidth = 1.2f * scale
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        drawMark(canvas, totalW * 0.5f, py + 24f * scale, 1.0f * scale, pal.ink)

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
        textPaint.textSize = 9.5f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        canvas.drawText("WEEKLY DIGEST \u00B7 ${model.displayRange}", totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 12f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Hero focus hours vs previous week
        y += 22f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.4f * scale
        textPaint.color = pal.muted
        canvas.drawText("WEEKLY FOCUS PROTECTED", contentLeft, y, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = 10.5f * scale
        textPaint.color = when (model.deltaPositive) {
            true -> pal.green
            false -> pal.terra
            null -> pal.muted
        }
        canvas.drawText("${model.deltaText} VS PREV WK", contentRight, y, textPaint)

        y += 30f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 31f * scale
        textPaint.color = pal.ink
        canvas.drawText(formatHoursCompact(model.focusMinutes), contentLeft, y, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.8f * scale
        textPaint.color = pal.muted
        canvas.drawText("PREV: ${formatHoursCompact(model.prevFocusMinutes)}", contentRight, y - 6f * scale, textPaint)

        // 7-day mini sparkline bars
        y += 18f * scale
        val maxDayMin = (model.dailyFocus.maxOfOrNull { it.second } ?: 0).coerceAtLeast(30)
        val barAreaH = 42f * scale
        val colW = (contentRight - contentLeft) / 7f
        val barW = colW * 0.48f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val barRect = RectF()
        model.dailyFocus.forEachIndexed { idx, (lbl, mins) ->
            val cx = contentLeft + colW * idx + colW * 0.5f
            val h = if (mins > 0) ((mins.toFloat() / maxDayMin.toFloat()) * barAreaH).coerceAtLeast(4f * scale) else 3f * scale
            barPaint.color = if (mins > 0) pal.green else pal.barEmpty
            barRect.set(cx - barW * 0.5f, y + barAreaH - h, cx + barW * 0.5f, y + barAreaH)
            canvas.drawRoundRect(barRect, 3f * scale, 3f * scale, barPaint)

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Typeface.MONOSPACE
            textPaint.textSize = 8.8f * scale
            textPaint.color = pal.muted
            canvas.drawText(lbl, cx, y + barAreaH + 12f * scale, textPaint)
        }

        y += barAreaH + 28f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        // Top tempted app
        y += 22f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.4f * scale
        textPaint.color = pal.muted
        canvas.drawText("TOP TEMPTED APP", contentLeft, y, textPaint)

        y += 17f * scale
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = 12f * scale
        textPaint.color = pal.ink
        val appText = ellipsize(model.topTemptedApp.uppercase(Locale.US), textPaint, (contentRight - contentLeft) - 70f * scale)
        canvas.drawText(appText, contentLeft, y, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 10.2f * scale
        textPaint.color = pal.terra
        canvas.drawText(if (model.topTemptedCount > 0) "${model.topTemptedCount} tries" else "-", contentRight, y, textPaint)

        // Most frequent check-in reason
        y += 24f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.4f * scale
        textPaint.color = pal.muted
        canvas.drawText("MOST FREQUENT CHECK-IN REASON", contentLeft, y, textPaint)
        if (model.topReasonCount > 0) {
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = pal.muted
            canvas.drawText("x${model.topReasonCount}", contentRight, y, textPaint)
        }

        y += 8f * scale
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.boxBg }
        val boxRect = RectF(contentLeft, y, contentRight, y + reasonLayout.height + 14f * scale)
        canvas.drawRoundRect(boxRect, 7f * scale, 7f * scale, boxPaint)
        canvas.save()
        canvas.translate(contentLeft + 9f * scale, y + 7f * scale)
        reasonLayout.draw(canvas)
        canvas.restore()

        // Perforation line
        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        y = notchY + 26f * scale
        fun totalRow(k: String, v: String, bold: Boolean = false) {
            textPaint.typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
            textPaint.textSize = (if (bold) 12f else 10.5f) * scale
            textPaint.color = if (bold) pal.ink else pal.muted
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(k, contentLeft, y, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(v, contentRight, y, textPaint)
            y += 17f * scale
        }

        totalRow("PASSES ALLOWED", "${model.passesCount} (${Ui.formatDuration(model.passMinutes)})")
        totalRow("HELD BACK", "${model.heldCount}")
        canvas.drawLine(contentLeft, y - 9f * scale, contentRight, y - 9f * scale, divPaint)
        y += 6f * scale
        totalRow("WEEKLY FOCUS", Ui.formatDuration(model.focusMinutes), bold = true)

        y += 22f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9f * scale
        textPaint.color = pal.foot
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, y, textPaint)
        canvas.drawText("AWARENESS " + Ui.appVersionName(context), contentLeft, y + 12f * scale, textPaint)

        // Dynamic rotated stamp box (-7 deg) guaranteed not to clip outside margin
        val stampColor = when (model.stampTone) {
            "CLEAN" -> pal.green
            "STEADY" -> pal.steady
            "QUIET" -> pal.quiet
            else -> pal.terra
        }
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = 9.8f * scale
        textPaint.letterSpacing = 0.09f
        val measuredStampW = textPaint.measureText(model.stampLabel)
        val boxW = maxOf(92f * scale, measuredStampW + 24f * scale)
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
        canvas.drawRoundRect(RectF(-boxW * 0.5f, -boxH * 0.5f, boxW * 0.5f, boxH * 0.5f), 4f * scale, 4f * scale, stampStroke)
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
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "…"
    }

    fun savePngToUri(
        context: Context,
        uri: Uri,
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight
    ): Result<Unit> {
        var bmp: Bitmap? = null
        return try {
            bmp = renderBitmap(context, model, darkTicket)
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
            Result.failure(IllegalStateException(e.message ?: "Could not save weekly digest."))
        } finally {
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
    }

    fun shareDigest(
        activity: Activity,
        model: WeeklyDigestModel,
        darkTicket: Boolean = Ui.isLight
    ) {
        val appCtx = activity.applicationContext
        Thread {
            var bmp: Bitmap? = null
            try {
                bmp = renderBitmap(appCtx, model, darkTicket)
                val dir = File(appCtx.cacheDir, "receipts").apply { mkdirs() }
                val safeDate = Ui.safeDateKey(model.endDate) ?: "week"
                val file = File(dir, "awareness-weekly-$safeDate.png")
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
                        clipData = ClipData.newRawUri("Awareness Weekly Digest", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        activity.startActivity(Intent.createChooser(shareIntent, "Share Weekly Digest"))
                    } catch (_: Throwable) {
                        Toast.makeText(activity, "No app available to share image", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Throwable) {
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    Toast.makeText(activity, e.message ?: "Could not share weekly digest", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (bmp != null && !bmp.isRecycled) bmp.recycle()
            }
        }.start()
    }
}
