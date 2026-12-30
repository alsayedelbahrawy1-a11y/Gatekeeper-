package com.alsayed.gatekeeper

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
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ReceiptLine(
    val timestamp: Long,
    val timeText: String,
    val kind: String, // "FOCUS" | "PASS" | "DENIED" | "HELD" | "EMERGENCY"
    val label: String,
    val valueText: String,
    val subText: String = "",
    val outcome: String = "", // "" | "DONE" | "CUTOFF" | "DRIFTED"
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
    val stampTone: String, // "CLEAN" | "STEADY" | "HEAVY"
    val lines: List<ReceiptLine>
)

/**
 * إيصال اليوم الورقي: يتبع قاعدة الكونتراست المعكوسة (دارك -> كريمي بحبر غامق، لايت -> حبري غامق بكريمي).
 * الحافة السفلية: مثلثات صغيرة وبين كل مثلثين نص دايرة ناعمة للداخل.
 */
object DailyReceipt {

    private data class ReceiptPalette(
        val desk: Int,
        val paper: Int,
        val ink: Int,
        val muted: Int,
        val dash: Int,
        val div: Int,
        val foot: Int,
        val excuseBg: Int,
        val excuseTxt: Int,
        val green: Int,
        val cutoff: Int,
        val steady: Int,
        val terra: Int,
        val markMode: MeridianColorMode
    )

    private fun paletteFor(darkTicket: Boolean): ReceiptPalette = if (darkTicket) {
        // Light Mode -> تيكت غامق #191D16 فوق مكتب دافي #E2DDD0
        ReceiptPalette(
            desk = Color.parseColor("#E2DDD0"),
            paper = Color.parseColor("#191D16"),
            ink = Color.parseColor("#F3EFE2"),
            muted = Color.parseColor("#A9AFA2"),
            dash = Color.parseColor("#4D5347"),
            div = Color.parseColor("#353B30"),
            foot = Color.parseColor("#7E8577"),
            excuseBg = Color.argb(26, 243, 239, 226),
            excuseTxt = Color.parseColor("#D5D2C6"),
            green = Color.parseColor("#A7CE88"),
            cutoff = Color.parseColor("#E2BE78"),
            steady = Color.parseColor("#C6D5B0"),
            terra = Color.parseColor("#E58A80"),
            markMode = MeridianColorMode.CREAM_ON_INK
        )
    } else {
        // Dark Mode -> تيكت كريمي #F3EFE2 فوق خلفية غامقة #0B0D0A
        ReceiptPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#F3EFE2"),
            ink = Color.parseColor("#16180F"),
            muted = Color.parseColor("#6E6856"),
            dash = Color.parseColor("#C2BAA4"),
            div = Color.parseColor("#D9D2BE"),
            foot = Color.parseColor("#847D6A"),
            excuseBg = Color.argb(15, 22, 24, 15),
            excuseTxt = Color.parseColor("#544F42"),
            green = Color.parseColor("#3D6B2A"),
            cutoff = Color.parseColor("#8F6424"),
            steady = Color.parseColor("#4B4638"),
            terra = Color.parseColor("#B5544A"),
            markMode = MeridianColorMode.INK_ON_CREAM
        )
    }

    fun buildModel(context: Context, date: String): ReceiptModel {
        val dayStats = HistoryStore.dayStatsForDate(context, date)
        val sessions = HistoryStore.sessionsForDate(context, date).sortedBy { it.timestamp }
        val checkIns = HistoryStore.checkInsForDate(context, date)
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }

        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val lines = ArrayList<ReceiptLine>(sessions.size + checkIns.size)

        for (s in sessions) {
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
            if (c.decision == "BLOCK") {
                val matchedSoon = decisionEvents.any { d ->
                    d.pkg == c.pkg && d.timestamp >= c.timestamp && d.timestamp - c.timestamp <= 5 * 60_000L
                }
                if (matchedSoon) continue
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
                passesCount++
                passMinSum += c.minutes
                if (!c.emergency) {
                    when (c.outcome) {
                        HistoryStore.OUTCOME_DONE -> doneCount++
                        HistoryStore.OUTCOME_CUTOFF -> cutoffCount++
                        HistoryStore.OUTCOME_DRIFTED -> driftedCount++
                    }
                }
                lines.add(
                    ReceiptLine(
                        timestamp = c.timestamp,
                        timeText = timeFmt.format(Date(c.timestamp)),
                        kind = if (c.emergency) "EMERGENCY" else "PASS",
                        label = (if (c.emergency) "EMERG \u00B7 " else "") + c.appLabel.uppercase(Locale.US).take(15),
                        valueText = "${c.minutes}m",
                        subText = if (c.emergency) "MANUAL CODE" else "",
                        outcome = if (c.emergency) "" else c.outcome,
                        excuse = if (c.emergency) "" else c.reason.trim()
                    )
                )
            } else {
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
            focusMin == 0 && heldCount == 0 && passesCount == 0 -> "QUIET DAY" to "STEADY"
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
            lines = lines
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

    fun renderBitmap(
        context: Context,
        model: ReceiptModel,
        includeExcuses: Boolean,
        showStamps: Boolean,
        darkTicket: Boolean = Ui.isLight
    ): Bitmap {
        val pal = paletteFor(darkTicket)
        val scale = 2.5f
        val logW = 360f
        val px = 14f * scale
        val py = 14f * scale
        val pw = (logW - 28f) * scale
        val innerPad = 18f * scale
        val contentLeft = px + innerPad
        val contentRight = px + pw - innerPad
        val timeColW = 42f * scale
        val labelLeft = contentLeft + timeColW
        val excuseWidth = (contentRight - labelLeft - 14f * scale).roundToInt()

        val excusePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.excuseTxt
            textSize = 11.2f * scale
            typeface = Ui.SANS
        }

        val excuseLayouts = ArrayList<StaticLayout?>(model.lines.size)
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

        val hasStampTotals = showStamps && (model.doneCount + model.cutoffCount + model.driftedCount > 0)
        val headerHeight = 106f * scale
        val totalsHeight = (if (hasStampTotals) 142f else 124f) * scale
        val bottomMargin = 20f * scale
        val totalW = (logW * scale).roundToInt()
        val totalH = (py + headerHeight + linesHeight + totalsHeight + bottomMargin).roundToInt()

        val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(pal.desk)

        // حافة إيصال ناعمة: مثلثات صغيرة وبين كل اتنين نص دايرة ناعمة للداخل.
        val paperBottom = totalH - bottomMargin
        val toothW = 5.5f * scale
        val toothH = 3.6f * scale
        val scallopW = 8.5f * scale
        val scallopDepth = 3.2f * scale
        val radius = 12f * scale
        val paperPath = Path().apply {
            moveTo(px + radius, py)
            lineTo(px + pw - radius, py)
            quadTo(px + pw, py, px + pw, py + radius)
            lineTo(px + pw, paperBottom)
            var x = px + pw
            while (x > px + 0.5f) {
                val txNext = (x - toothW).coerceAtLeast(px)
                val tw = x - txNext
                if (tw >= toothW * 0.6f) {
                    lineTo(x - tw * 0.5f, paperBottom + toothH)
                    lineTo(txNext, paperBottom)
                } else {
                    lineTo(txNext, paperBottom)
                }
                x = txNext
                if (x <= px + 0.5f) break
                val scNext = (x - scallopW).coerceAtLeast(px)
                val sw = x - scNext
                if (sw >= scallopW * 0.6f) {
                    quadTo(x - sw * 0.5f, paperBottom - scallopDepth * 1.45f, scNext, paperBottom)
                } else {
                    lineTo(scNext, paperBottom)
                }
                x = scNext
            }
            lineTo(px, py + radius)
            quadTo(px, py, px + radius, py)
            close()
        }
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.paper
            setShadowLayer(8f * scale, 0f, 3f * scale, Color.argb(if (darkTicket) 46 else 90, 0, 0, 0))
        }
        canvas.drawPath(paperPath, paperPaint)

        // علامة Meridian v4.
        val markSize = 28f * scale
        canvas.save()
        canvas.translate(totalW * 0.5f - markSize * 0.5f, py + 15f * scale)
        MeridianMarkView.drawStatic(canvas, markSize, 0.85f, pal.markMode, pal.paper)
        canvas.restore()

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.dash
            strokeWidth = 1.15f * scale
            pathEffect = DashPathEffect(floatArrayOf(4.5f * scale, 3.8f * scale), 0f)
        }

        fun drawDash(yy: Float) {
            canvas.drawLine(contentLeft, yy, contentRight, yy, dashPaint)
        }

        var y = py + 65f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.ink
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 20f * scale
        textPaint.letterSpacing = 0.14f
        canvas.drawText("AWARENESS", totalW * 0.5f, y, textPaint)

        y += 17f * scale
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 10f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        canvas.drawText("DAILY LOG \u00B7 ${model.displayDate}", totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 14f * scale
        drawDash(y)
        y += 20f * scale

        if (model.lines.isEmpty()) {
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Typeface.MONOSPACE
            textPaint.textSize = 11f * scale
            textPaint.color = pal.muted
            canvas.drawText("No activity recorded on this day.", totalW * 0.5f, y + 10f * scale, textPaint)
            y += 42f * scale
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

        drawDash(y)
        y += 19f * scale

        fun totalRow(k: String, v: String, bold: Boolean = false) {
            textPaint.typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
            textPaint.textSize = (if (bold) 12.2f else 10.8f) * scale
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

        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 1f * scale
        }
        canvas.drawLine(contentLeft, y - 9f * scale, contentRight, y - 9f * scale, divPaint)
        y += 6f * scale
        val netPrefix = if (model.netMinutes >= 0) "+" else "-"
        totalRow("NET TIME SAVED", "$netPrefix${Ui.formatDuration(abs(model.netMinutes))}", bold = true)

        y += 16f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9f * scale
        textPaint.color = pal.foot
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, y, textPaint)
        canvas.drawText("AWARENESS 4.8", contentLeft, y + 12f * scale, textPaint)

        val stampColor = when (model.stampTone) {
            "CLEAN" -> pal.green
            "HEAVY" -> pal.terra
            else -> pal.steady
        }
        canvas.save()
        canvas.translate(contentRight - 50f * scale, y + 4f * scale)
        canvas.rotate(-7f)
        val stampStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stampColor
            style = Paint.Style.STROKE
            strokeWidth = 2f * scale
        }
        val stampRect = RectF(-48f * scale, -13f * scale, 48f * scale, 13f * scale)
        canvas.drawRoundRect(stampRect, 4f * scale, 4f * scale, stampStroke)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = stampColor
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = 10.5f * scale
        textPaint.letterSpacing = 0.1f
        canvas.drawText(model.stampLabel, 0f, 3.8f * scale, textPaint)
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
                val file = File(dir, "awareness-receipt-${model.date}.png")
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

    fun showPreviewDialog(
        activity: Activity,
        date: String,
        onRequestSave: (ReceiptModel, Boolean, Boolean, Boolean) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val appCtx = activity.applicationContext
        val darkTicket = Ui.isLight
        var includeExcuses = false
        var showStamps = true
        var loadedModel: ReceiptModel? = null
        var shownBitmap: Bitmap? = null
        var renderToken = 0

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(activity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(activity, 18), Ui.dp(activity, 16), Ui.dp(activity, 18), Ui.dp(activity, 16))
        }

        card.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.singleLineEllipsize(TextView(activity).apply {
                text = "Daily Receipt"
                typeface = Ui.SERIF
                textSize = 22f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.circleIconButton(activity, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        })

        val previewImg = ImageView(activity).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        fun rerender() {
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
                    if (old != null && old !== bmp && !old.isRecycled) old.recycle()
                }
            }.start()
        }

        val toggles = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 8))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
                addView(TextView(activity).apply {
                    text = "Include excuses"
                    typeface = Ui.SANS
                    textSize = 12.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.toggleSwitch(activity, includeExcuses) { checked ->
                    includeExcuses = checked
                    rerender()
                })
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
                addView(TextView(activity).apply {
                    text = "Show stamps"
                    typeface = Ui.SANS
                    textSize = 12.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.toggleSwitch(activity, showStamps) { checked ->
                    showStamps = checked
                    rerender()
                })
            })
        }
        card.addView(toggles)

        val scroller = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            background = Ui.roundRect(paletteFor(darkTicket).desk, Ui.dpf(activity, 16f), Ui.LINE, Ui.dp(activity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6))
            addView(previewImg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        val maxScrollH = (activity.resources.displayMetrics.heightPixels * 0.50f).roundToInt()
        card.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxScrollH))

        card.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(activity, 12), 0, 0)
            addView(Ui.pillAction(activity, "Save PNG", Ui.CTA_BG, Ui.CTA_FG, null) {
                val m = loadedModel ?: return@pillAction
                onRequestSave(m, includeExcuses, showStamps, darkTicket)
            }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply { marginEnd = Ui.dp(activity, 8) })
            addView(Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                val m = loadedModel ?: return@pillAction
                shareReceipt(activity, m, includeExcuses, showStamps, darkTicket)
            }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f))
        })

        val frame = FrameLayout(activity).apply {
            setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
            addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.setOnDismissListener {
            renderToken++
            previewImg.setImageDrawable(null)
            val old = shownBitmap
            shownBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
        }
        dialog.show()

        Thread {
            val model = buildModel(appCtx, date)
            activity.runOnUiThread {
                if (!dialog.isShowing) return@runOnUiThread
                loadedModel = model
                rerender()
            }
        }.start()
    }
}
