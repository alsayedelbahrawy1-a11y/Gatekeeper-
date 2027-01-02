package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tier scale for the 5 unified monthly stamps:
 * 0 = Locked | 1 = Light Cream | 2 = Dark Emboss | 3 = Gilt
 */
data class MonthlyPlate(
    val id: String,
    val name: String,
    val shortLabel: String,
    val tier: Int,
    val valueText: String,
    val ratio: Float,
    val ruleText: String,
    val detailText: String
)

data class MonthlyBookPlates(
    val monthKey: String,
    val plates: List<MonthlyPlate>,
    val hasExLibris: Boolean
)

object MonthlyPlates {
    private val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)

    fun load(context: Context, monthKey: String): MonthlyBookPlates {
        val specs = StampSpecs.monthSpecs(context, monthKey)
        return loadWithSpecs(context, monthKey, specs)
    }

    /** Reuses preloaded Batch-4 [specs] so shelf loading never scans session history twice. */
    fun loadWithSpecs(context: Context, monthKey: String, specs: List<StampSpec>): MonthlyBookPlates {
        val parsed = try { monthFmt.parse(monthKey) } catch (_: Throwable) { null }
        val cal = Calendar.getInstance()
        if (parsed != null) cal.time = parsed
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val dates = HashSet<String>(daysInMonth)
        for (d in 1..daysInMonth) dates.add(String.format(Locale.US, "%s-%02d", monthKey, d))

        val dayStats = try {
            HistoryStore.dayStatsForDates(context, dates)
        } catch (_: Throwable) {
            emptyMap()
        }
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }

        // DAWN and DEPTH consume Batch 4's StampSpec outputs directly (no re-derivation).
        val dawnCount = specs.count { it.minutes >= 45 && it.startMinuteOfDay in 240..419 }
        val depthCount = specs.count { it.minutes >= 90 }
        val depthCleanCount = specs.count { it.minutes >= 90 && it.passes.isEmpty() }

        // GOAL, ACTIVE DAYS, and VOLUME derive from DayStats (only GOAL uses dailyGoalMinutes).
        val goalDays = dayStats.values.count { it.focusMinutes >= goalMin }
        val activeDays = dayStats.values.count { it.focusMinutes >= 30 }
        val totalFocusMin = dayStats.values.sumOf { it.focusMinutes }
        val totalHoursInt = totalFocusMin / 60

        fun tierOf(v: Int, t1: Int, t2: Int, t3: Int): Int = when {
            v >= t3 -> 3
            v >= t2 -> 2
            v >= t1 -> 1
            else -> 0
        }

        val computedTiers = linkedMapOf(
            "dawn" to tierOf(dawnCount, 3, 8, 15),
            "depth" to when {
                depthCleanCount >= 18 -> 3
                depthCount >= 10 -> 2
                depthCount >= 4 -> 1
                else -> 0
            },
            "goal" to tierOf(goalDays, 4, 12, 20),
            "active" to tierOf(activeDays, 12, 20, 26),
            "volume" to tierOf(totalFocusMin, 40 * 60, 85 * 60, 130 * 60)
        )

        // Closed months freeze their tiers once permanently so future goal edits cannot rewrite history.
        val tiers = ArchiveStore.freezeClosedMonthTiersIfAbsent(context, monthKey, computedTiers)

        val plates = listOf(
            MonthlyPlate(
                id = "dawn",
                name = "Dawn Focus",
                shortLabel = "DAWN",
                tier = tiers["dawn"] ?: 0,
                valueText = "$dawnCount",
                ratio = (dawnCount / 15f).coerceIn(0f, 1f),
                ruleText = "Sessions >= 45m started 04:00\u201306:59 \u00B7 T1: 3 \u00B7 T2: 8 \u00B7 Gilt: 15",
                detailText = "$dawnCount early sessions"
            ),
            MonthlyPlate(
                id = "depth",
                name = "Depth",
                shortLabel = "DEPTH",
                tier = tiers["depth"] ?: 0,
                valueText = "$depthCount",
                ratio = (depthCount / 18f).coerceIn(0f, 1f),
                ruleText = "Unbroken 90m+ sessions \u00B7 T1: 4 \u00B7 T2: 10 \u00B7 Gilt: 18 (all 0 pass)",
                detailText = "$depthCount sessions ($depthCleanCount clean)"
            ),
            MonthlyPlate(
                id = "goal",
                name = "Daily Goal",
                shortLabel = "GOAL",
                tier = tiers["goal"] ?: 0,
                valueText = "${goalDays}d",
                ratio = (goalDays / 20f).coerceIn(0f, 1f),
                ruleText = "Days meeting your daily goal \u00B7 T1: 4d \u00B7 T2: 12d \u00B7 Gilt: 20d",
                detailText = "$goalDays goal days"
            ),
            MonthlyPlate(
                id = "active",
                name = "Active Days",
                shortLabel = "ACTIVE",
                tier = tiers["active"] ?: 0,
                valueText = "${activeDays}d",
                ratio = (activeDays / 26f).coerceIn(0f, 1f),
                ruleText = "Days with >= 30m focus (no streak required) \u00B7 T1: 12d \u00B7 T2: 20d \u00B7 Gilt: 26d",
                detailText = "$activeDays active days"
            ),
            MonthlyPlate(
                id = "volume",
                name = "Monthly Volume",
                shortLabel = "VOLUME",
                tier = tiers["volume"] ?: 0,
                valueText = "${totalHoursInt}h",
                ratio = (totalFocusMin / (130f * 60f)).coerceIn(0f, 1f),
                ruleText = "Total focused hours in the month \u00B7 T1: 40h \u00B7 T2: 85h \u00B7 Gilt: 130h",
                detailText = Ui.formatDuration(totalFocusMin)
            )
        )
        return MonthlyBookPlates(
            monthKey = monthKey,
            plates = plates,
            hasExLibris = plates.size == 5 && plates.all { it.tier == 3 }
        )
    }

    fun showPlateDialog(context: Context, plate: MonthlyPlate, monthFullName: String) {
        val dlg = Dialog(context)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val tierLabel = when (plate.tier) {
            3 -> "GILT"
            2 -> "TIER 2 \u00B7 EMBOSS"
            1 -> "TIER 1 \u00B7 CREAM"
            else -> "LOCKED"
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardBg(context, Ui.BG, 22, if (plate.tier == 3) Ui.GOLD_BORDER else Ui.LINE_STRONG)
            setPadding(Ui.dp(context, 18), Ui.dp(context, 14), Ui.dp(context, 18), Ui.dp(context, 16))
        }
        card.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(context, 12))
            addView(Ui.capsLabel(context, "${plate.shortLabel} \u00B7 $monthFullName", if (plate.tier == 3) Ui.GOLD else Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.circleIconButton(context, IconKind.CLOSE, 34, 15) { dlg.dismiss() })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        card.addView(MonthlyPlateView(context).apply {
            setPlate(plate)
        }, LinearLayout.LayoutParams(Ui.dp(context, 124), Ui.dp(context, 134)))

        card.addView(TextView(context).apply {
            text = "${plate.name} \u00B7 ${plate.valueText}"
            typeface = Ui.SERIF
            textSize = 20f
            setTextColor(if (plate.tier == 3) Ui.GOLD else Ui.TEXT)
            setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 2))
        })
        card.addView(Ui.capsLabel(context, "$tierLabel \u00B7 ${plate.detailText}", if (plate.tier == 3) Ui.GOLD else Ui.MUTED, 9.5f))
        card.addView(TextView(context).apply {
            text = plate.ruleText
            typeface = Ui.SANS
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 14))
        })
        card.addView(Ui.creamButton(context, "Done") { dlg.dismiss() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 46)))

        val scroller = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val wrap = FrameLayout(context).apply {
            setPadding(Ui.dp(context, 20), 0, Ui.dp(context, 20), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dlg.setContentView(wrap)
        dlg.show()
        ArchiveActivity.trackIfOwned(context, dlg)
        val act = context as? android.app.Activity
        if (act != null) {
            Ui.applyDialogSafeArea(act, dlg, wrap, scroller, 18, 12)
        } else {
            dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        Ui.animateDialogIn(card)
    }
}

/** Unified miniature monthly stamp plate matching SessionStamp's linework and dark/gilt perforation outline. */
@SuppressLint("ViewConstructor")
class MonthlyPlateView(context: Context) : View(context) {
    private var plate: MonthlyPlate? = null
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    fun setPlate(p: MonthlyPlate) {
        plate = p
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        if (w <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        setMeasuredDimension(w, (w * (104f / 96f)).roundToInt().coerceAtLeast(1))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pl = plate ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.save()
        canvas.scale(w / 96f, h / 104f)

        val tier = pl.tier
        val paper = when (tier) {
            3 -> 0xFF100E0B.toInt()
            2 -> 0xFF22262A.toInt()
            1 -> 0xFFEFE2CC.toInt()
            else -> 0xFF151813.toInt()
        }
        val flatInk = when (tier) {
            3 -> 0xFFE2BE78.toInt()
            2 -> 0xFFE4DFD4.toInt()
            1 -> 0xFF1E211D.toInt()
            else -> 0xFF666C60.toInt()
        }
        val accentInk = if (tier == 2) 0xFFBF5F54.toInt() else flatInk
        val goldShader = if (tier == 3) LinearGradient(
            0f, 0f, 96f, 104f,
            intArrayOf(0xFFC9A452.toInt(), 0xFFFFF0B8.toInt(), 0xFFC7A049.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        ) else null

        val pPath = buildPerfPath(96f, 104f, 2.1f, 2.2f)
        canvas.save()
        canvas.clipPath(pPath)

        fill.shader = null
        fill.color = paper
        canvas.drawRect(0f, 0f, 96f, 104f, fill)

        stroke.shader = null
        stroke.color = flatInk
        stroke.strokeWidth = 0.8f
        stroke.alpha = if (tier == 0) 64 else 108
        stroke.pathEffect = if (tier == 0) DashPathEffect(floatArrayOf(3f, 2.5f), 0f) else null
        canvas.drawRect(6f, 6f, 90f, 98f, stroke)
        stroke.pathEffect = null

        drawGlyph(canvas, pl.id, pl.ratio, accentInk, flatInk, goldShader)

        textPaint.shader = goldShader
        textPaint.color = flatInk
        textPaint.alpha = 255
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = 13f
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(pl.valueText, 48f, 83f, textPaint)
        textPaint.shader = null

        canvas.restore()

        // إطار واضح لسنون التخريم على الطوابع الشهرية الغامقة والذهبية.
        if (tier >= 2) {
            stroke.shader = null
            stroke.color = if (tier == 3) 0xFFE8CA7E.toInt() else 0xFFE4DFD4.toInt()
            stroke.alpha = if (tier == 3) 205 else 138
            stroke.strokeWidth = if (tier == 3) 1.55f else 1.2f
            canvas.drawPath(pPath, stroke)
        }

        canvas.restore()
    }

    private fun drawGlyph(canvas: Canvas, id: String, ratio: Float, acc: Int, flat: Int, gold: Shader?) {
        stroke.color = acc
        stroke.shader = gold
        fill.color = acc
        fill.shader = gold
        when (id) {
            "dawn" -> {
                stroke.strokeWidth = 1.4f
                stroke.alpha = 230
                canvas.drawLine(18f, 52f, 78f, 52f, stroke)
                stroke.strokeWidth = 1.6f
                canvas.drawArc(RectF(32f, 36f, 64f, 68f), 180f, 180f, false, stroke)
            }
            "depth" -> {
                val lit = max(1, (ratio * 5f).roundToInt()).coerceAtMost(5)
                val rect = RectF()
                for (i in 0 until 5) {
                    val r = 7f + i * 5f
                    val on = i < lit
                    rect.set(48f - r, 42f - r, 48f + r, 42f + r)
                    stroke.color = if (on) acc else flat
                    stroke.shader = if (on) gold else null
                    stroke.strokeWidth = if (on) 1.6f else 0.85f
                    stroke.alpha = if (on) 232 else 58
                    canvas.drawArc(rect, -225f, 270f, false, stroke)
                }
            }
            "goal" -> {
                val lit = (ratio * 12f).roundToInt().coerceIn(0, 12)
                for (i in 0 until 12) {
                    val x = 24f + (i % 4) * 12.5f
                    val y = 24f + (i / 4) * 12.5f
                    if (i < lit) {
                        fill.alpha = 230
                        canvas.drawRect(x, y, x + 8f, y + 8f, fill)
                    } else {
                        stroke.shader = null
                        stroke.color = flat
                        stroke.strokeWidth = 0.8f
                        stroke.alpha = 76
                        canvas.drawRect(x, y, x + 8f, y + 8f, stroke)
                    }
                }
            }
            "active" -> {
                val lit = max(1, (ratio * 10f).roundToInt()).coerceAtMost(10)
                for (i in 0 until 10) {
                    val x = 19f + i * 6.2f
                    val on = i < lit
                    stroke.color = if (on) acc else flat
                    stroke.shader = if (on) gold else null
                    stroke.strokeWidth = if (on) 1.8f else 0.9f
                    stroke.alpha = if (on) 230 else 72
                    canvas.drawLine(x, if (on) 28f else 40f, x, if (on) 56f else 46f, stroke)
                }
            }
            else -> {
                val lit = max(1, (ratio * 6f).roundToInt()).coerceAtMost(6)
                for (i in 0 until 6) {
                    val hBar = 8f + i * 5.5f
                    val x = 21f + i * 9.5f
                    if (i < lit) {
                        fill.alpha = 230
                        canvas.drawRect(x, 59f - hBar, x + 6f, 59f, fill)
                    } else {
                        stroke.shader = null
                        stroke.color = flat
                        stroke.strokeWidth = 0.85f
                        stroke.alpha = 72
                        canvas.drawRect(x, 59f - hBar, x + 6f, 59f, stroke)
                    }
                }
            }
        }
        stroke.shader = null
        fill.shader = null
    }

    private fun buildPerfPath(W: Float, H: Float, r: Float, sf: Float): Path {
        val outer = Path().apply { addRect(0f, 0f, W, H, Path.Direction.CW) }
        val step = r * sf
        val holes = Path()
        val nX = max(2, ((W - r * 0.9f) / step).toInt())
        val sx = (W - (nX - 1) * step) * 0.5f
        for (i in 0 until nX) {
            holes.addCircle(sx + i * step, 0f, r, Path.Direction.CW)
            holes.addCircle(sx + i * step, H, r, Path.Direction.CW)
        }
        val baseNy = max(2, ((H - r * 0.9f) / step).toInt())
        var bestNy = baseNy
        var best = Float.MAX_VALUE
        for (c in (baseNy - 1)..(baseNy + 1)) {
            val sy = (H - (c - 1) * step) * 0.5f
            if (sy >= r * 1.15f) {
                val score = abs(sy - (sx + step * 0.5f))
                if (score < best) { best = score; bestNy = c }
            }
        }
        val sy = (H - (bestNy - 1) * step) * 0.5f
        for (i in 0 until bestNy) {
            holes.addCircle(0f, sy + i * step, r, Path.Direction.CW)
            holes.addCircle(W, sy + i * step, r, Path.Direction.CW)
        }
        outer.op(holes, Path.Op.DIFFERENCE)
        return outer
    }
}

/** Golden Ex Libris bookplate affixed to the inside front cover when all 5 monthly stamps hit Gilt. */
@SuppressLint("ViewConstructor")
class ExLibrisView(context: Context, private val monthFullName: String) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        if (w <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        setMeasuredDimension(w, (w * (74f / 220f)).roundToInt().coerceAtLeast(1))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.scale(w / 220f, h / 74f)

        val gold = LinearGradient(
            0f, 0f, 220f, 74f,
            intArrayOf(0xFFC9A452.toInt(), 0xFFFFF0B8.toInt(), 0xFFC7A049.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        fill.shader = null
        fill.color = 0xFF0E0C08.toInt()
        canvas.drawRoundRect(RectF(2f, 2f, 218f, 72f), 6f, 6f, fill)

        stroke.shader = gold
        stroke.strokeWidth = 1.3f
        canvas.drawRoundRect(RectF(2f, 2f, 218f, 72f), 6f, 6f, stroke)

        stroke.shader = null
        stroke.color = Color.argb(102, 226, 190, 120)
        stroke.strokeWidth = 0.7f
        canvas.drawRoundRect(RectF(7f, 7f, 213f, 67f), 3f, 3f, stroke)

        fill.shader = gold
        canvas.save()
        canvas.translate(36f, 37f)
        canvas.scale(0.42f, 0.42f)
        canvas.translate(-54f, -54.2f)
        canvas.drawPath(CrestPaths.LEFT, fill)
        canvas.drawPath(CrestPaths.RIGHT, fill)
        canvas.drawPath(CrestPaths.TORSO, fill)
        canvas.drawCircle(54f, 42.8f, 5.6f, fill)
        canvas.restore()
        fill.shader = null

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = 0xFFE2BE78.toInt()
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 11f
        textPaint.letterSpacing = 0.28f
        canvas.drawText("EX LIBRIS", 128f, 28f, textPaint)

        canvas.drawLine(74f, 35f, 182f, 35f, stroke)

        textPaint.color = 0xFFF4DE9A.toInt()
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = 11.5f
        textPaint.letterSpacing = 0.12f
        canvas.drawText(monthFullName, 128f, 50f, textPaint)

        textPaint.color = 0xFFC9A452.toInt()
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 6.8f
        textPaint.letterSpacing = 0.20f
        canvas.drawText("ALL FIVE STAMPS GILT", 128f, 61f, textPaint)

        canvas.restore()
    }
}
