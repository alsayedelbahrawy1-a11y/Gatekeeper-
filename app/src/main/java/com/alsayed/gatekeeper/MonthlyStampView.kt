package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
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

    /** الارتفاع بيتحسب من العرض بنسبة الطابع، عشان ما يبقاش فيه فراغ فوق أو تحت. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        if (w <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        setMeasuredDimension(w, (w * BOX_ASPECT).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val st = currentStamp ?: return
        val mo = currentMonth ?: return
        drawStamp(canvas, st, mo, width.toFloat(), height.toFloat())
    }

    companion object {
        private const val CARD_BG = 0xFF0B0B0C.toInt()
        private const val CACHE_MAX_BYTES = 8 * 1024 * 1024

        // Tall engraved commemorative ratio so the 0.52*W seal clears the 0.135*W denomination cleanly.
        private const val STAMP_ASPECT = 1.46f

        /** نسبة الصندوق اللي الطابع بيقعد فيه: ارتفاع الطابع + مساحة الختم البريدي اللي بيطلع بره. */
        const val BOX_ASPECT = 1.6365f
        private const val CARD_SIDE_MARGIN_FRAC = 0.03f

        // Section A fractions of stamp width (W)
        private const val PERF_RADIUS_FRAC = 0.022f
        private const val PERF_STEP_FACTOR = 2.1f
        private const val OUTER_RULE_INSET_FRAC = 0.075f
        private const val INNER_RULE_INSET_FRAC = 0.090f
        private const val RULE_WIDTH_OF_INNER_FRAC = 0.70f

        private const val WORDMARK_CAP_FRAC = 0.042f
        private const val NAME_SIZE_FRAC = 0.026f
        private const val DENOM_SIZE_FRAC = 0.135f
        private const val ARABIC_SIZE_FRAC = 0.032f
        private const val FOOTER_SIZE_FRAC = 0.024f

        // Section A vertical baselines / centres as fractions of stamp height (H)
        private const val Y_WORDMARK = 0.135f
        private const val Y_RULE_1 = 0.170f
        private const val Y_NAME = 0.200f
        private const val Y_SEAL_CENTER = 0.475f
        private const val Y_DENOM = 0.735f
        private const val Y_ARABIC = 0.800f
        private const val Y_RULE_2 = 0.845f
        private const val Y_FOOTER = 0.888f

        // Engraved seal fractions of W
        private const val SEAL_OUTER_R_FRAC = 0.260f // diameter 0.52 * W
        private const val SEAL_TICK_OUTER_R_FRAC = 0.250f
        private const val SEAL_TICK_LONG_INNER_R_FRAC = 0.235f
        private const val SEAL_TICK_SHORT_INNER_R_FRAC = 0.2425f
        private const val SEAL_INNER_R_FRAC = 0.215f
        private const val SEAL_TICK_COUNT = 180

        // Cancellation postmark fractions of W
        private const val POSTMARK_R_FRAC = 0.230f // diameter 0.46 * W
        private const val POSTMARK_RING_INSET_FRAC = 0.020f
        private const val POSTMARK_ROTATION_DEG = -12f
        // Center offset of 0.45 * R inward from bottom-left corner places ~40.6% of the circle area outside the paper.
        private const val POSTMARK_INSET_FACTOR = 0.45f

        private const val TOP_POSTMARK_TEXT = "AWARENESS \u00B7 FOCUS POST"

        private val ROMAN_MONTHS = arrayOf(
            "I", "II", "III", "IV", "V", "VI",
            "VII", "VIII", "IX", "X", "XI", "XII"
        )

        private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})")
        private val ISO_MONTH_REGEX = Regex("^(\\d{4})-(\\d{2})")

        private val stampCache = object : LruCache<String, Bitmap>(CACHE_MAX_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
        }

        fun invalidateMonth(monthKey: String) {
            val prefix = "$monthKey|"
            val keys = stampCache.snapshot().keys.filter { it.startsWith(prefix) }
            for (k in keys) {
                stampCache.remove(k)
            }
        }

        fun drawStamp(
            canvas: Canvas,
            stamp: MonthlyStamp,
            month: MonthLedger,
            w: Float,
            h: Float
        ) {
            val bw = w.roundToInt()
            val bh = h.roundToInt()
            if (bw <= 0 || bh <= 0) return

            val tier = stamp.tier
            if (tier == null) {
                drawLockedStamp(canvas, stamp, bw.toFloat(), bh.toFloat())
                return
            }

            val key = buildCacheKey(month, stamp, bw, bh)
            var bmp = stampCache.get(key)
            if (bmp == null) {
                bmp = renderEarnedStamp(stamp, month, tier, bw, bh)
                stampCache.put(key, bmp)
            }
            canvas.drawBitmap(bmp, 0f, 0f, null)
        }

        private fun buildCacheKey(
            month: MonthLedger,
            stamp: MonthlyStamp,
            bw: Int,
            bh: Int
        ): String {
            val goalSig = month.goalDays.sorted().joinToString(",")
            return buildString(96) {
                append(month.monthKey)
                append('|').append(stamp.id)
                append('|').append(stamp.tier?.name ?: "LOCKED")
                append('|').append(stamp.denomination)
                append('|').append(stamp.dateEarned)
                append('|').append(stamp.name)
                append('|').append(month.depthMinutes)
                append('|').append(month.daysInMonth)
                append('|').append(month.streakPeak)
                append('|').append(month.cleanGoalDaysCount)
                append('|').append(month.passDaysCount)
                append('|').append(month.dawnCount)
                append('|').append(goalSig)
                append('|').append(bw).append('x').append(bh)
            }
        }

        private fun paletteFor(tier: ArchiveRarity): StampPalette = when (tier) {
            ArchiveRarity.GILDED -> StampPalette(
                paper = 0xFF14120F.toInt(),
                ink = 0xFFC9A227.toInt()
            )
            ArchiveRarity.SAGE -> StampPalette(
                paper = 0xFFDCE5D8.toInt(),
                ink = 0xFF22303A.toInt()
            )
            else -> StampPalette(
                paper = 0xFFF3EBDC.toInt(),
                ink = 0xFF1F2E28.toInt()
            )
        }

        private fun inkWithAlpha(ink: Int, alphaFraction: Float): Int {
            val a = (alphaFraction * 255f).roundToInt().coerceIn(0, 255)
            return Color.argb(a, Color.red(ink), Color.green(ink), Color.blue(ink))
        }

        private fun arabicLineFor(stampId: String): String = when (stampId) {
            "depth" -> "التركيز العميق"
            "goal" -> "بلوغ الهدف"
            "cadence" -> "المواظبة"
            "restraint" -> "ضبط النفس"
            "dawn" -> "تركيز الفجر"
            "rebound" -> "الاستئناف"
            else -> "طابع وعي"
        }

        private fun formatPostmarkDate(dateEarned: String, month: MonthLedger): String {
            val trimmed = dateEarned.trim()
            val fullMatch = ISO_DATE_REGEX.find(trimmed)
            if (fullMatch != null) {
                val year = fullMatch.groupValues[1]
                val monthIdx = (fullMatch.groupValues[2].toIntOrNull() ?: 1).coerceIn(1, 12) - 1
                val day = fullMatch.groupValues[3].toIntOrNull() ?: 1
                return "$day ${ROMAN_MONTHS[monthIdx]} $year"
            }
            if (trimmed.isNotEmpty()) {
                return trimmed.uppercase(Locale.US)
            }
            val monthMatch = ISO_MONTH_REGEX.find(month.monthKey)
            if (monthMatch != null) {
                val year = monthMatch.groupValues[1]
                val monthIdx = (monthMatch.groupValues[2].toIntOrNull() ?: 1).coerceIn(1, 12) - 1
                return "${ROMAN_MONTHS[monthIdx]} $year"
            }
            return month.roman.uppercase(Locale.US)
        }

        private fun drawLockedStamp(
            canvas: Canvas,
            stamp: MonthlyStamp,
            w: Float,
            h: Float
        ) {
            val maxSideW = w * (1f - 2f * CARD_SIDE_MARGIN_FRAC)
            val maxWByH = h / (STAMP_ASPECT + 0.17f)
            val stampW = min(maxSideW, maxWByH)
            val stampH = stampW * STAMP_ASPECT
            if (stampW <= 4f || stampH <= 4f) return

            val left = (w - stampW) * 0.5f
            val top = (h - stampH) * 0.5f
            val right = left + stampW
            val bottom = top + stampH

            val lineCol = if (Ui.isLight) 0x3316180F else 0x33F2F1E8
            val textCol = if (Ui.isLight) 0x8016180F.toInt() else 0x73F2F1E8

            val dash = (stampW * 0.032f).coerceAtLeast(3f)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = lineCol
                pathEffect = DashPathEffect(floatArrayOf(dash, dash * 0.85f), 0f)
            }
            canvas.drawRect(
                snapHalf(left),
                snapHalf(top),
                snapHalf(right),
                snapHalf(bottom),
                borderPaint
            )

            val cx = w * 0.5f
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = Ui.SERIF
                color = textCol
            }

            textPaint.textSize = (stampW * 0.055f).coerceAtLeast(6f)
            textPaint.letterSpacing = 0.18f
            val tag = stamp.requirementTag.uppercase(Locale.US)
            drawTrackedCentered(canvas, tag, cx, top + stampH * 0.47f, textPaint)

            textPaint.textSize = (stampW * 0.034f).coerceAtLeast(5f)
            textPaint.letterSpacing = 0.20f
            val name = stamp.name.uppercase(Locale.US)
            drawTrackedCentered(canvas, name, cx, top + stampH * 0.55f, textPaint)
        }

        private fun renderEarnedStamp(
            stamp: MonthlyStamp,
            month: MonthLedger,
            tier: ArchiveRarity,
            bw: Int,
            bh: Int
        ): Bitmap {
            val viewW = bw.toFloat()
            val viewH = bh.toFloat()
            val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)

            // 1. Flat near-black card background, no border, no gradient.
            c.drawColor(CARD_BG)

            val palette = paletteFor(tier)
            val ink = palette.ink

            // Fit stamp inside card with >= 0.14 * viewW side margin and room for bottom-left postmark overhang.
            val maxWByWidth = viewW * (1f - 2f * CARD_SIDE_MARGIN_FRAC)
            val postmarkOverhang = POSTMARK_R_FRAC * (1f - POSTMARK_INSET_FACTOR) // ~0.1265 * W
            val maxWByHeight = viewH / (STAMP_ASPECT + postmarkOverhang + 0.05f)
            val stampW = min(maxWByWidth, maxWByHeight)
            val stampH = stampW * STAMP_ASPECT

            val paperLeft = (viewW - stampW) * 0.5f
            val extraH = viewH - stampH
            val paperTop = ((extraH - postmarkOverhang * stampW * 0.80f) * 0.5f)
                .coerceAtLeast(viewH * 0.015f)
            val paperBottom = paperTop + stampH

            // 2. Render perforated paper onto its own transparent layer so bites are true holes.
            val paperLayer = buildPerforatedPaperBitmap(stampW, stampH, palette.paper)
            c.drawBitmap(paperLayer, paperLeft, paperTop, null)

            // 3. Draw inner borders, typography, seal, and emblem in stamp-local coordinates.
            c.save()
            c.translate(paperLeft, paperTop)
            drawInnerFrame(c, stampW, stampH, ink)
            drawTypography(c, stamp, stampW, stampH, ink)
            drawEngravedSeal(c, stamp, month, stampW, stampH, ink)
            c.restore()

            // 4. Draw faded cancellation postmark AFTER everything else so it crosses border, perforation, and card.
            val postR = POSTMARK_R_FRAC * stampW
            val postCx = paperLeft + postR * POSTMARK_INSET_FACTOR
            val postCy = paperBottom - postR * POSTMARK_INSET_FACTOR
            val postDate = formatPostmarkDate(stamp.dateEarned, month)
            drawPostmark(c, postCx, postCy, stampW, ink, postDate)

            return out
        }

        private fun buildPerforatedPaperBitmap(
            stampW: Float,
            stampH: Float,
            paperColor: Int
        ): Bitmap {
            val pw = stampW.roundToInt().coerceAtLeast(1)
            val ph = stampH.roundToInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)

            val r = PERF_RADIUS_FRAC * stampW
            val step = PERF_STEP_FACTOR * r

            val outerPath = Path().apply {
                addRect(0f, 0f, stampW, stampH, Path.Direction.CW)
            }
            val holesPath = Path()

            // Symmetric horizontal perforation bites along top and bottom edges.
            val nX = floor((stampW - r * 0.9f) / step).toInt().coerceAtLeast(2)
            val startX = (stampW - (nX - 1) * step) * 0.5f
            for (i in 0 until nX) {
                val hx = startX + i * step
                holesPath.addCircle(hx, 0f, r, Path.Direction.CW)
                holesPath.addCircle(hx, stampH, r, Path.Direction.CW)
            }

            // Symmetric vertical perforation bites offset by ~half a spacing so corners read as cut.
            val baseNy = floor((stampH - r * 0.9f) / step).toInt().coerceAtLeast(2)
            val targetOffset = startX + step * 0.5f
            var bestNy = baseNy
            var bestScore = Float.MAX_VALUE
            for (cand in (baseNy - 1)..(baseNy + 1)) {
                if (cand < 2) continue
                val startY = (stampH - (cand - 1) * step) * 0.5f
                if (startY < r * 1.1f) continue
                val score = abs(startY - targetOffset)
                if (score < bestScore) {
                    bestScore = score
                    bestNy = cand
                }
            }
            val startY = (stampH - (bestNy - 1) * step) * 0.5f
            for (i in 0 until bestNy) {
                val hy = startY + i * step
                holesPath.addCircle(0f, hy, r, Path.Direction.CW)
                holesPath.addCircle(stampW, hy, r, Path.Direction.CW)
            }

            outerPath.op(holesPath, Path.Op.DIFFERENCE)

            val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = paperColor
            }
            c.drawPath(outerPath, paperPaint)
            return bmp
        }

        private fun drawInnerFrame(c: Canvas, w: Float, h: Float, ink: Int) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = inkWithAlpha(ink, 0.55f)
            }
            val outer = OUTER_RULE_INSET_FRAC * w
            val inner = INNER_RULE_INSET_FRAC * w
            c.drawRect(
                snapHalf(outer),
                snapHalf(outer),
                snapHalf(w - outer),
                snapHalf(h - outer),
                borderPaint
            )
            c.drawRect(
                snapHalf(inner),
                snapHalf(inner),
                snapHalf(w - inner),
                snapHalf(h - inner),
                borderPaint
            )
        }

        private fun drawTypography(
            c: Canvas,
            stamp: MonthlyStamp,
            w: Float,
            h: Float,
            ink: Int
        ) {
            val cx = w * 0.5f
            val innerW = w - 2f * (INNER_RULE_INSET_FRAC * w)
            val ruleHalfW = innerW * RULE_WIDTH_OF_INNER_FRAC * 0.5f

            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = inkWithAlpha(ink, 0.45f)
            }
            val yRule1 = snapHalf(h * Y_RULE_1)
            val yRule2 = snapHalf(h * Y_RULE_2)
            c.drawLine(cx - ruleHalfW, yRule1, cx + ruleHalfW, yRule1, rulePaint)
            c.drawLine(cx - ruleHalfW, yRule2, cx + ruleHalfW, yRule2, rulePaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = Ui.SERIF
                color = ink
            }

            // Wordmark: cap height = 0.042 * W
            textPaint.letterSpacing = 0f
            textPaint.textSize = textSizeForCapHeight(textPaint, WORDMARK_CAP_FRAC * w)
            textPaint.letterSpacing = 0.22f
            drawTrackedCentered(c, "AWARENESS", cx, h * Y_WORDMARK, textPaint)

            // Achievement name
            val nameText = stamp.name.uppercase(Locale.US)
            textPaint.textSize = NAME_SIZE_FRAC * w
            textPaint.letterSpacing = 0.18f
            val maxTextW = innerW * 0.90f
            val nameW = measureTrackedWidth(nameText, textPaint)
            if (nameW > maxTextW && nameW > 0f) {
                textPaint.textSize *= (maxTextW / nameW)
            }
            drawTrackedCentered(c, nameText, cx, h * Y_NAME, textPaint)

            // Denomination (optically centred on its bounding box)
            val denomText = stamp.denomination
            textPaint.letterSpacing = 0f
            textPaint.textSize = DENOM_SIZE_FRAC * w
            val denomBounds = Rect()
            textPaint.getTextBounds(denomText, 0, denomText.length, denomBounds)
            val maxDenomW = innerW * 0.78f
            if (denomBounds.width() > maxDenomW && denomBounds.width() > 0) {
                textPaint.textSize *= (maxDenomW / denomBounds.width().toFloat())
                textPaint.getTextBounds(denomText, 0, denomText.length, denomBounds)
            }
            textPaint.textAlign = Paint.Align.LEFT
            c.drawText(
                denomText,
                cx - denomBounds.exactCenterX(),
                h * Y_DENOM,
                textPaint
            )

            // Arabic line (RTL shaping, no letter-spacing)
            val arabicPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = Ui.ARABIC_SERIF
                color = inkWithAlpha(ink, 0.85f)
                textSize = ARABIC_SIZE_FRAC * w
                letterSpacing = 0f
                textAlign = Paint.Align.CENTER
            }
            c.drawText(arabicLineFor(stamp.id), cx, h * Y_ARABIC, arabicPaint)

            // Footer: FOCUS POST
            textPaint.typeface = Ui.SERIF
            textPaint.color = ink
            textPaint.textSize = FOOTER_SIZE_FRAC * w
            textPaint.letterSpacing = 0.30f
            drawTrackedCentered(c, "FOCUS POST", cx, h * Y_FOOTER, textPaint)
        }

        private fun drawEngravedSeal(
            c: Canvas,
            stamp: MonthlyStamp,
            month: MonthLedger,
            w: Float,
            h: Float,
            ink: Int
        ) {
            val cx = w * 0.5f
            val cy = h * Y_SEAL_CENTER

            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = inkWithAlpha(ink, 0.70f)
            }
            c.drawCircle(cx, cy, SEAL_OUTER_R_FRAC * w, ringPaint)

            // Band of 180 fine radial guilloche ticks between 0.235*W and 0.250*W
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = inkWithAlpha(ink, 0.35f)
            }
            val tickOuterR = SEAL_TICK_OUTER_R_FRAC * w
            val tickLongInnerR = SEAL_TICK_LONG_INNER_R_FRAC * w
            val tickShortInnerR = SEAL_TICK_SHORT_INNER_R_FRAC * w
            for (i in 0 until SEAL_TICK_COUNT) {
                val angle = (i.toDouble() / SEAL_TICK_COUNT.toDouble()) * (2.0 * PI)
                val cosA = cos(angle).toFloat()
                val sinA = sin(angle).toFloat()
                val innerR = if (i % 2 == 0) tickLongInnerR else tickShortInnerR
                c.drawLine(
                    cx + cosA * innerR,
                    cy + sinA * innerR,
                    cx + cosA * tickOuterR,
                    cy + sinA * tickOuterR,
                    tickPaint
                )
            }

            c.drawCircle(cx, cy, SEAL_INNER_R_FRAC * w, ringPaint)

            // All emblems are strictly constrained within diameter 0.34 * W (radius 0.17 * W).
            drawEmblem(c, stamp.id, month, cx, cy, w, ink)
        }

        private fun drawEmblem(
            c: Canvas,
            stampId: String,
            month: MonthLedger,
            cx: Float,
            cy: Float,
            w: Float,
            ink: Int
        ) {
            val strokeMain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                strokeCap = Paint.Cap.BUTT
                strokeJoin = Paint.Join.MITER
                color = ink
            }
            val strokeFine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = inkWithAlpha(ink, 0.32f)
            }
            val fillInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = ink
            }

            when (stampId) {
                "depth" -> {
                    val totalArcs = 6
                    val earnedArcs = (month.depthMinutes / 15).coerceIn(1, totalArcs)
                    val minR = 0.042f * w
                    val stepR = 0.022f * w // maxR = 0.152 * W < 0.17 * W
                    val rect = RectF()
                    for (i in 1..totalArcs) {
                        val r = minR + (i - 1) * stepR
                        rect.set(cx - r, cy - r, cx + r, cy + r)
                        val p = if (i <= earnedArcs) strokeMain else strokeFine
                        c.drawArc(rect, -225f, 270f, false, p)
                    }
                }
                "goal" -> {
                    val cols = 7
                    val days = month.daysInMonth.coerceIn(28, 31)
                    val rows = (days + cols - 1) / cols
                    val cell = 0.029f * w
                    val gap = 0.010f * w
                    val gridW = cols * cell + (cols - 1) * gap
                    val gridH = rows * cell + (rows - 1) * gap
                    // Half-diagonal <= 0.161 * W < 0.17 * W
                    val startX = cx - gridW * 0.5f
                    val startY = cy - gridH * 0.5f
                    val emptyCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = inkWithAlpha(ink, 0.35f)
                    }
                    for (d in 1..days) {
                        val col = (d - 1) % cols
                        val row = (d - 1) / cols
                        val lx = startX + col * (cell + gap)
                        val ty = startY + row * (cell + gap)
                        if (d in month.goalDays) {
                            c.drawRect(lx, ty, lx + cell, ty + cell, fillInk)
                        } else {
                            c.drawRect(
                                snapHalf(lx),
                                snapHalf(ty),
                                snapHalf(lx + cell),
                                snapHalf(ty + cell),
                                emptyCellPaint
                            )
                        }
                    }
                }
                "cadence" -> {
                    val days = month.daysInMonth.coerceIn(28, 31)
                    val ribbonW = 0.29f * w // half-width 0.145 * W
                    val startX = cx - ribbonW * 0.5f
                    val pitch = ribbonW / (days - 1).coerceAtLeast(1)
                    val tickHalfH = 0.055f * w
                    val breakHalfH = 0.014f * w

                    val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = ink
                    }
                    val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.5f
                        color = ink
                    }
                    val breakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = inkWithAlpha(ink, 0.30f)
                    }

                    val hasGoalMap = month.goalDays.isNotEmpty()
                    for (d in 1..days) {
                        val x = startX + (d - 1) * pitch
                        val active = if (hasGoalMap) {
                            d in month.goalDays
                        } else {
                            d <= month.streakPeak.coerceIn(0, days)
                        }
                        if (active) {
                            c.drawLine(x, cy - tickHalfH, x, cy + tickHalfH, activePaint)
                            if (d < days) {
                                val nextActive = if (hasGoalMap) {
                                    (d + 1) in month.goalDays
                                } else {
                                    (d + 1) <= month.streakPeak.coerceIn(0, days)
                                }
                                if (nextActive) {
                                    c.drawLine(x, cy, x + pitch, cy, railPaint)
                                }
                            }
                        } else {
                            c.drawLine(x, cy - breakHalfH, x, cy + breakHalfH, breakPaint)
                        }
                    }
                }
                "restraint" -> {
                    val clean = month.cleanGoalDaysCount.coerceAtLeast(0)
                    val passes = month.passDaysCount.coerceAtLeast(0)
                    val rawTotal = clean + passes
                    val displayClean: Int
                    val displayPasses: Int
                    if (rawTotal == 0) {
                        displayClean = 0
                        displayPasses = 0
                    } else if (rawTotal <= 20) {
                        displayClean = clean
                        displayPasses = passes
                    } else {
                        val scale = 20f / rawTotal.toFloat()
                        val sc = (clean * scale).roundToInt().coerceAtLeast(if (clean > 0) 1 else 0)
                        val sp = (passes * scale).roundToInt().coerceAtLeast(if (passes > 0) 1 else 0)
                        displayClean = sc
                        displayPasses = sp
                    }
                    val totalBars = (displayClean + displayPasses).coerceAtLeast(1)
                    val baselineY = snapHalf(cy + 0.075f * w)
                    val halfSpan = 0.145f * w
                    c.drawLine(cx - halfSpan, baselineY, cx + halfSpan, baselineY, strokeFine)

                    val maxBlockW = 0.27f * w
                    val slotW = maxBlockW / totalBars.coerceAtLeast(6)
                    val barW = (slotW * 0.60f).coerceAtLeast(2f)
                    val gap = (slotW - barW).coerceAtLeast(1f)
                    val actualBlockW = totalBars * barW + (totalBars - 1) * gap
                    val startX = cx - actualBlockW * 0.5f

                    val cleanTop = cy - 0.080f * w
                    val passTop = cy + 0.025f * w
                    val hollowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = ink
                    }
                    for (i in 0 until totalBars) {
                        val bx = startX + i * (barW + gap)
                        if (i < displayClean) {
                            c.drawRect(bx, cleanTop, bx + barW, baselineY, fillInk)
                        } else if (rawTotal > 0) {
                            c.drawRect(
                                snapHalf(bx),
                                snapHalf(passTop),
                                snapHalf(bx + barW),
                                baselineY,
                                hollowPaint
                            )
                        } else {
                            c.drawRect(
                                snapHalf(bx),
                                snapHalf(baselineY - 0.03f * w),
                                snapHalf(bx + barW),
                                baselineY,
                                strokeFine
                            )
                        }
                    }
                }
                "dawn" -> {
                    val horizonY = snapHalf(cy + 0.055f * w)
                    val halfRule = 0.145f * w
                    strokeMain.strokeWidth = 1.5f
                    c.drawLine(cx - halfRule, horizonY, cx + halfRule, horizonY, strokeMain)

                    val sunR = 0.068f * w
                    val sunRect = RectF(cx - sunR, horizonY - sunR, cx + sunR, horizonY + sunR)
                    c.drawArc(sunRect, 180f, 180f, false, strokeMain)

                    val arcR = 0.125f * w
                    val arcRect = RectF(cx - arcR, horizonY - arcR, cx + arcR, horizonY + arcR)
                    c.drawArc(arcRect, 180f, 180f, false, strokeFine)

                    val marks = month.dawnCount.coerceIn(1, 12)
                    val innerTickR = 0.112f * w
                    val outerTickR = 0.138f * w
                    for (i in 0 until marks) {
                        val t = if (marks == 1) 0.5 else i.toDouble() / (marks - 1).toDouble()
                        val angle = PI + t * PI
                        val cosA = cos(angle).toFloat()
                        val sinA = sin(angle).toFloat()
                        c.drawLine(
                            cx + cosA * innerTickR,
                            horizonY + sinA * innerTickR,
                            cx + cosA * outerTickR,
                            horizonY + sinA * outerTickR,
                            strokeMain
                        )
                    }
                }
                "rebound" -> {
                    val baseY = snapHalf(cy + 0.072f * w)
                    val dashLen = (0.012f * w).coerceAtLeast(2f)
                    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = inkWithAlpha(ink, 0.55f)
                        pathEffect = DashPathEffect(floatArrayOf(dashLen, dashLen * 0.85f), 0f)
                    }

                    // Missed-day dashed abutment (left)
                    val leftOuter = cx - 0.130f * w
                    val leftInner = cx - 0.075f * w
                    val leftTop = cy - 0.025f * w
                    c.drawRect(
                        snapHalf(leftOuter),
                        snapHalf(leftTop),
                        snapHalf(leftInner),
                        baseY,
                        dashPaint
                    )

                    // Dashed gap rule connecting the two abutments
                    c.drawLine(leftInner + dashLen * 0.4f, baseY, cx + 0.075f * w - dashLen * 0.4f, baseY, dashPaint)

                    // Recovered-day solid abutment (right)
                    val rightInner = cx + 0.075f * w
                    val rightOuter = cx + 0.130f * w
                    val rightTop = cy - 0.050f * w
                    c.drawRect(rightInner, rightTop, rightOuter, baseY, fillInk)

                    // Bridge arc spanning across the dashed gap
                    val bridgePath = Path().apply {
                        moveTo((leftOuter + leftInner) * 0.5f, leftTop)
                        quadTo(cx, cy - 0.125f * w, (rightInner + rightOuter) * 0.5f, rightTop)
                    }
                    strokeMain.strokeWidth = 1.8f
                    c.drawPath(bridgePath, strokeMain)
                }
            }
        }

        private fun drawPostmark(
            c: Canvas,
            postCx: Float,
            postCy: Float,
            w: Float,
            ink: Int,
            dateText: String
        ) {
            val postColor = inkWithAlpha(ink, 0.30f)
            val outerR = POSTMARK_R_FRAC * w
            val innerR = outerR - POSTMARK_RING_INSET_FRAC * w

            c.save()
            c.translate(postCx, postCy)
            c.rotate(POSTMARK_ROTATION_DEG)

            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = postColor
            }
            c.drawCircle(0f, 0f, outerR, ringPaint)
            c.drawCircle(0f, 0f, innerR, ringPaint)

            val arcTextPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = Ui.SERIF
                color = postColor
                textSize = 0.025f * w
                letterSpacing = 0.12f
                textAlign = Paint.Align.LEFT
            }

            // Top arc: clockwise 180° -> 360° (glyphs sit upright, caps pointing outward)
            val topR = innerR - 0.030f * w
            val topPath = Path().apply {
                addArc(RectF(-topR, -topR, topR, topR), 180f, 180f)
            }
            val topArcLen = (PI * topR).toFloat()
            val topTextW = measureTrackedWidth(TOP_POSTMARK_TEXT, arcTextPaint)
            val topOffset = ((topArcLen - topTextW) * 0.5f).coerceAtLeast(0f)
            c.drawTextOnPath(TOP_POSTMARK_TEXT, topPath, topOffset, 0f, arcTextPaint)

            // Bottom arc: counter-clockwise 180° -> 0° (glyphs read left-to-right, caps pointing inward)
            arcTextPaint.letterSpacing = 0.14f
            val botR = innerR - 0.014f * w
            val botPath = Path().apply {
                addArc(RectF(-botR, -botR, botR, botR), 180f, -180f)
            }
            val botArcLen = (PI * botR).toFloat()
            val botTextW = measureTrackedWidth(dateText, arcTextPaint)
            val botOffset = ((botArcLen - botTextW) * 0.5f).coerceAtLeast(0f)
            c.drawTextOnPath(dateText, botPath, botOffset, 0f, arcTextPaint)

            // Five uneven horizontal killer / tear bars across the middle
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = postColor
            }
            val barY = floatArrayOf(-0.044f, -0.022f, 0f, 0.022f, 0.044f)
            val barLeft = floatArrayOf(-0.118f, -0.132f, -0.122f, -0.130f, -0.108f)
            val barRight = floatArrayOf(0.106f, 0.128f, 0.134f, 0.116f, 0.124f)
            for (i in barY.indices) {
                val y = barY[i] * w
                c.drawLine(barLeft[i] * w, y, barRight[i] * w, y, barPaint)
            }

            c.restore()
        }

        private fun textSizeForCapHeight(paint: Paint, targetCapHeight: Float): Float {
            val probeSize = 100f
            paint.textSize = probeSize
            val bounds = Rect()
            paint.getTextBounds("H", 0, 1, bounds)
            val measuredCap = bounds.height().coerceAtLeast(1)
            return targetCapHeight * (probeSize / measuredCap.toFloat())
        }

        private fun measureTrackedWidth(text: String, paint: Paint): Float {
            if (text.isEmpty()) return 0f
            val advance = paint.measureText(text)
            val trailing = if (paint.letterSpacing != 0f) paint.letterSpacing * paint.textSize else 0f
            return (advance - trailing).coerceAtLeast(0f)
        }

        private fun drawTrackedCentered(
            canvas: Canvas,
            text: String,
            cx: Float,
            baselineY: Float,
            paint: Paint
        ) {
            if (text.isEmpty()) return
            val prevAlign = paint.textAlign
            paint.textAlign = Paint.Align.LEFT
            val visualW = measureTrackedWidth(text, paint)
            canvas.drawText(text, cx - visualW * 0.5f, baselineY, paint)
            paint.textAlign = prevAlign
        }

        private fun snapHalf(v: Float): Float = floor(v) + 0.5f
    }
}

private data class StampPalette(
    val paper: Int,
    val ink: Int
)
