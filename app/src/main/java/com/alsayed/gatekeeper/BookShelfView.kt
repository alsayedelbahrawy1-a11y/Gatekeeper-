package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class BookFormat {
    PORTRAIT,
    LANDSCAPE,
    WIDE;

    fun spineColor(): Int = when (this) {
        PORTRAIT -> 0xFF332A22.toInt()
        LANDSCAPE -> 0xFF1D3027.toInt()
        WIDE -> 0xFF1E2A3A.toInt()
    }

    fun coverColor(): Int = when (this) {
        PORTRAIT -> 0xFF26201A.toInt()
        LANDSCAPE -> 0xFF192921.toInt()
        WIDE -> 0xFF192330.toInt()
    }

    fun labelColor(): Int = when (this) {
        PORTRAIT -> 0xFFF4DE9A.toInt()
        LANDSCAPE -> 0xFFDDEFE4.toInt()
        WIDE -> 0xFFDCE8F5.toInt()
    }

    fun labelBorderColor(): Int = when (this) {
        PORTRAIT -> Color.argb(102, 226, 190, 120)
        LANDSCAPE -> Color.argb(107, 186, 214, 196)
        WIDE -> Color.argb(107, 170, 198, 230)
    }

    fun editionName(): String = when (this) {
        PORTRAIT -> "Portrait Edition"
        LANDSCAPE -> "Landscape Edition"
        WIDE -> "Wide Edition"
    }

    fun shortLabel(): String = name

    companion object {
        fun forMonth(month1To12: Int): BookFormat = when (((month1To12 - 1) % 3 + 3) % 3) {
            0 -> PORTRAIT
            1 -> LANDSCAPE
            else -> WIDE
        }
    }
}

data class BookSummary(
    val monthKey: String,
    val year: Int,
    val monthNum: Int,
    val shortName: String,
    val fullName: String,
    val year2: String,
    val format: BookFormat,
    val stampCount: Int,
    val totalMinutes: Int,
    val notebookSealed: BooleanArray,
    val hasExLibris: Boolean = false
)

object BookShelfStore {
    val MONTH_SHORT = arrayOf(
        "", "JAN", "FEB", "MAR", "APR", "MAY", "JUN",
        "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
    )
    private val MONTH_FULL = arrayOf(
        "", "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
        "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER"
    )

    /** Fixed 4 notebooks per month: W1 (1-7), W2 (8-14), W3 (15-21), W4 (22-end). */
    fun notebookOfDay(day: Int): Int = when {
        day <= 7 -> 1
        day <= 14 -> 2
        day <= 21 -> 3
        else -> 4
    }

    fun formatMonthName(month1To12: Int): String = MONTH_SHORT[month1To12.coerceIn(1, 12)]

    private fun parseDay(dateLabel: String): Int {
        val t = dateLabel.trim()
        if (t.contains('-')) {
            val last = t.substringAfterLast('-').toIntOrNull()
            if (last != null && last in 1..31) return last
        }
        return (t.substringBefore(' ').toIntOrNull() ?: 1).coerceIn(1, 31)
    }

    fun loadSummary(context: Context, monthKey: String): BookSummary {
        val parts = monthKey.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val monthNum = (parts.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 12)
        val specs = StampSpecs.monthSpecs(context, monthKey)
        val sealed = BooleanArray(4)
        var totalMin = 0
        for (spec in specs) {
            totalMin += spec.minutes
            val nb = notebookOfDay(parseDay(spec.dateLabel))
            if (spec.minutes >= 90 && spec.passes.isEmpty()) {
                sealed[nb - 1] = true
            }
        }
        val bookPlates = MonthlyPlates.loadWithSpecs(context, monthKey, specs)
        return BookSummary(
            monthKey = monthKey,
            year = year,
            monthNum = monthNum,
            shortName = MONTH_SHORT[monthNum],
            fullName = "${MONTH_FULL[monthNum]} $year",
            year2 = (year % 100).toString().padStart(2, '0'),
            format = BookFormat.forMonth(monthNum),
            stampCount = specs.size,
            totalMinutes = totalMin,
            notebookSealed = sealed,
            hasExLibris = bookPlates.hasExLibris
        )
    }

    /** Returns populated months from the last 12 months plus the current month, oldest first. */
    fun loadShelf(context: Context): List<BookSummary> {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val cal = Calendar.getInstance()
        val nowKey = fmt.format(Date())
        val keys = ArrayList<String>(12)
        for (offset in 11 downTo 0) {
            cal.time = Date()
            cal.add(Calendar.MONTH, -offset)
            keys.add(fmt.format(cal.time))
        }
        val out = ArrayList<BookSummary>()
        for (k in keys) {
            val summary = loadSummary(context, k)
            if (summary.stampCount > 0 || k == nowKey) {
                out.add(summary)
            }
        }
        return out
    }

    /** Returns the 12 month slots (JAN..DEC) for [year], attaching summaries where loaded. */
    fun loadYearSlots(context: Context, year: Int, loaded: List<BookSummary>): List<BookSummary?> {
        val byKey = loaded.associateBy { it.monthKey }
        val out = ArrayList<BookSummary?>(12)
        for (m in 1..12) {
            val key = String.format(Locale.US, "%04d-%02d", year, m)
            val existing = byKey[key]
            if (existing != null) {
                out.add(existing)
            } else {
                val probe = loadSummary(context, key)
                out.add(if (probe.stampCount > 0) probe else null)
            }
        }
        return out
    }
}

/** Upright clothbound hardcover spines resting on a dark walnut-obsidian shelf plank. */
@SuppressLint("ViewConstructor")
class BookShelfView(context: Context) : View(context) {

    private var books: List<BookSummary> = emptyList()
    private var selectedKey: String = ""
    var onSelectBook: ((String) -> Unit)? = null

    private val hitRects = ArrayList<Pair<String, RectF>>()
    private var downX = 0f
    private var downY = 0f
    private var downKey: String? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun dp(v: Float): Float = Ui.dpf(context, v)

    fun setData(list: List<BookSummary>, selectedMonthKey: String) {
        books = list
        selectedKey = selectedMonthKey
        requestLayout()
        invalidate()
    }

    private fun spineWidthPx(book: BookSummary): Float {
        // Honest spine width scaled by actual completed stamp count in that month.
        val widthDp = (46f + book.stampCount.coerceAtMost(22) * 0.95f).coerceIn(46f, 68f)
        return dp(widthDp)
    }

    private fun spineHeightPx(book: BookSummary): Float {
        val heightDp = (188f + book.stampCount.coerceAtMost(20) * 1.25f).coerceIn(188f, 214f)
        return dp(heightDp)
    }

    private fun contentWidthPx(): Int {
        val gap = dp(9f)
        val ghostW = dp(30f)
        var total = dp(28f) + ghostW * 2f + gap * 2f
        for (i in books.indices) {
            total += spineWidthPx(books[i])
            if (i < books.lastIndex) total += gap
        }
        return total.roundToInt()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val neededW = contentWidthPx()
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        val specW = MeasureSpec.getSize(widthMeasureSpec)
        val w = when (mode) {
            MeasureSpec.EXACTLY -> max(specW, neededW)
            MeasureSpec.AT_MOST -> max(specW, neededW)
            else -> neededW
        }
        setMeasuredDimension(w, Ui.dimenPx(context, R.dimen.book_shelf_height))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val W = width.toFloat()
        val H = height.toFloat()
        if (W <= 0f || H <= 0f) return
        hitRects.clear()

        val plankH = dp(18f)
        val lipH = dp(5f)
        val plankTop = H - plankH - lipH

        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, plankTop,
            if (Ui.isLight) intArrayOf(0xFFE6DFD0.toInt(), 0xFFDCD3C2.toInt(), 0xFFD3C9B6.toInt())
            else intArrayOf(0xFF0A0908.toInt(), 0xFF12100E.toInt(), 0xFF0A0908.toInt()),
            floatArrayOf(0f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, W, plankTop, fillPaint)
        fillPaint.shader = null
        fillPaint.shader = RadialGradient(
            W * 0.5f, 0f, max(W * 0.48f, 1f),
            intArrayOf(if (Ui.isLight) Color.argb(36, 255, 250, 235) else Color.argb(26, 226, 190, 120), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, W, dp(52f), fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = dp(0.75f).coerceAtLeast(1f)
        strokePaint.color = if (Ui.isLight) Color.argb(46, 22, 24, 15) else Color.argb(30, 242, 240, 230)
        canvas.drawRect(0.5f, 0.5f, W - 0.5f, H - 0.5f, strokePaint)

        val gap = dp(9f)
        val ghostW = dp(30f)
        val ghostH = dp(184f)
        var rowW = ghostW * 2f + gap * (books.size + 1)
        for (b in books) rowW += spineWidthPx(b)
        var x = ((W - rowW) * 0.5f).coerceAtLeast(dp(14f))

        // Left ghost slot (previous month)
        drawGhostSpine(canvas, x, plankTop - ghostH, ghostW, ghostH, prevMonthLabel())
        x += ghostW + gap

        for (b in books) {
            val bw = spineWidthPx(b)
            val bh = spineHeightPx(b)
            val lift = if (b.monthKey == selectedKey) dp(10f) else 0f
            val top = plankTop - bh - lift
            val bottom = top + bh
            val rect = RectF(x, top, x + bw, bottom)
            hitRects.add(b.monthKey to RectF(x, top - dp(6f), x + bw, plankTop))
            drawSpine(canvas, rect, b, b.monthKey == selectedKey, plankTop)
            x += bw + gap
        }

        // Right ghost slot (next month)
        drawGhostSpine(canvas, x, plankTop - ghostH, ghostW, ghostH, nextMonthLabel())

        fillPaint.shader = LinearGradient(
            0f, plankTop, 0f, plankTop + plankH,
            if (Ui.isLight) intArrayOf(0xFFB5A184.toInt(), 0xFF9C8A70.toInt(), 0xFF7D6B52.toInt())
            else intArrayOf(0xFF2C251E.toInt(), 0xFF1E1914.toInt(), 0xFF0D0A08.toInt()),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, plankTop, W, plankTop + plankH, fillPaint)
        fillPaint.shader = null
        strokePaint.color = if (Ui.isLight) Color.argb(48, 255, 250, 236) else Color.argb(38, 226, 190, 120)
        strokePaint.strokeWidth = dp(0.9f).coerceAtLeast(1f)
        canvas.drawLine(0f, plankTop, W, plankTop, strokePaint)
        fillPaint.color = if (Ui.isLight) 0xFF6B5B45.toInt() else 0xFF080706.toInt()
        canvas.drawRect(0f, plankTop + plankH, W, H, fillPaint)

        // Draw Ex Libris gold ribbon tips over the plank front edge
        for ((key, rect) in hitRects) {
            val b = books.firstOrNull { it.monthKey == key } ?: continue
            if (!b.hasExLibris) continue
            val cx = rect.centerX()
            val rw = dp(7f)
            val rh = dp(13f)
            val path = Path().apply {
                moveTo(cx - rw * 0.5f, plankTop - dp(1f))
                lineTo(cx + rw * 0.5f, plankTop - dp(1f))
                lineTo(cx + rw * 0.5f, plankTop + rh)
                lineTo(cx, plankTop + rh - dp(4f))
                lineTo(cx - rw * 0.5f, plankTop + rh)
                close()
            }
            fillPaint.shader = LinearGradient(
                cx, plankTop, cx, plankTop + rh,
                0xFFC9A452.toInt(), 0xFF8E6E2B.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, fillPaint)
            fillPaint.shader = null
        }
    }

    private fun prevMonthLabel(): String {
        val first = books.firstOrNull() ?: return "PREV"
        val prev = if (first.monthNum == 1) 12 else first.monthNum - 1
        return BookShelfStore.formatMonthName(prev)
    }

    private fun nextMonthLabel(): String {
        val last = books.lastOrNull() ?: return "NEXT"
        val next = if (last.monthNum == 12) 1 else last.monthNum + 1
        return BookShelfStore.formatMonthName(next)
    }

    private fun drawGhostSpine(canvas: Canvas, x: Float, top: Float, w: Float, h: Float, label: String) {
        val dash = dp(3f)
        dashPaint.color = if (Ui.isLight) Color.argb(66, 22, 24, 15) else Color.argb(36, 242, 240, 230)
        dashPaint.strokeWidth = dp(0.8f).coerceAtLeast(1f)
        dashPaint.pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
        val path = Path().apply {
            moveTo(x, top + h)
            lineTo(x, top + dp(3f))
            quadTo(x, top, x + dp(3f), top)
            lineTo(x + w - dp(3f), top)
            quadTo(x + w, top, x + w, top + dp(3f))
            lineTo(x + w, top + h)
        }
        canvas.drawPath(path, dashPaint)
        dashPaint.pathEffect = null

        textPaint.color = if (Ui.isLight) Color.argb(120, 22, 24, 15) else Color.argb(56, 242, 240, 230)
        textPaint.typeface = Ui.MONO
        textPaint.textSize = dp(9.5f)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.letterSpacing = 0.08f
        canvas.save()
        canvas.translate(x + w * 0.5f + dp(2.5f), top + h * 0.5f)
        canvas.rotate(-90f)
        canvas.drawText(label, 0f, 0f, textPaint)
        canvas.restore()
        textPaint.letterSpacing = 0f
    }

    private fun drawSpine(canvas: Canvas, rect: RectF, book: BookSummary, selected: Boolean, plankTop: Float) {
        val r = dp(3.5f)
        val l = rect.left
        val t = rect.top
        val ri = rect.right
        val b = rect.bottom
        val w = rect.width()

        // Cast shadow beside spine on cabinet wall
        fillPaint.color = Color.argb(if (selected) 165 else 115, 0, 0, 0)
        canvas.drawRect(ri - dp(1f), t + dp(4f), ri + dp(4.5f), plankTop, fillPaint)

        // Woven striped top headband
        val hbLeft = l + dp(5f)
        val hbRight = ri - dp(5f)
        val hbTop = t - dp(3f)
        var sx = hbLeft
        var toggle = false
        while (sx < hbRight) {
            val segR = (sx + dp(2f)).coerceAtMost(hbRight)
            fillPaint.color = if (toggle) 0xFF6E3A2E.toInt() else 0xFFD8CCB2.toInt()
            fillPaint.alpha = 185
            canvas.drawRect(sx, hbTop, segR, t + dp(1f), fillPaint)
            sx = segR
            toggle = !toggle
        }
        fillPaint.alpha = 255

        // Cloth spine base
        val spineRect = RectF(l, t, ri, b)
        fillPaint.color = book.format.spineColor()
        canvas.drawRoundRect(spineRect, r, r, fillPaint)

        // Subtle woven linen grain lines
        strokePaint.strokeWidth = dp(0.7f)
        strokePaint.color = Color.argb(7, 255, 255, 255)
        var ly = t + dp(3f)
        while (ly < b - dp(2f)) {
            canvas.drawLine(l + 1f, ly, ri - 1f, ly, strokePaint)
            ly += dp(3f)
        }

        // Cylindrical spine curvature highlight & edge falloff
        fillPaint.shader = LinearGradient(
            l, t, ri, t,
            intArrayOf(
                Color.argb(184, 0, 0, 0),
                Color.argb(20, 255, 255, 255),
                Color.argb(38, 255, 255, 255),
                Color.argb(8, 255, 255, 255),
                Color.argb(56, 0, 0, 0),
                Color.argb(198, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.14f, 0.27f, 0.50f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(spineRect, r, r, fillPaint)
        fillPaint.shader = null

        // Subtle selected sheen
        if (selected) {
            fillPaint.color = Color.argb(22, 255, 245, 210)
            canvas.drawRoundRect(spineRect, r, r, fillPaint)
            strokePaint.color = Color.argb(190, 226, 190, 120)
            strokePaint.strokeWidth = dp(1.2f).coerceAtLeast(1f)
            canvas.drawRoundRect(spineRect, r, r, strokePaint)
        }

        // Four raised horizontal binding bands (2 top, 2 bottom)
        val bandYs = floatArrayOf(t + dp(20f), t + dp(33f), b - dp(68f), b - dp(20f))
        val bh = dp(4.5f)
        for (by in bandYs) {
            fillPaint.shader = LinearGradient(
                l, by, l, by + bh,
                intArrayOf(Color.argb(46, 255, 255, 255), Color.argb(22, 0, 0, 0), Color.argb(165, 0, 0, 0)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(l - dp(0.6f), by, ri + dp(0.6f), by + bh, fillPaint)
            fillPaint.shader = null
        }

        // Recessed foil-bordered spine ticket (month name + 2-digit year, never Roman)
        val padSide = dp(5.5f)
        val ticket = RectF(l + padSide, t + dp(47f), ri - padSide, t + dp(86f))
        fillPaint.color = Color.argb(112, 10, 9, 7)
        canvas.drawRoundRect(ticket, dp(2f), dp(2f), fillPaint)
        strokePaint.color = book.format.labelBorderColor()
        strokePaint.strokeWidth = dp(0.85f).coerceAtLeast(1f)
        canvas.drawRoundRect(ticket, dp(2f), dp(2f), strokePaint)

        val cx = rect.centerX()
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = book.format.labelColor()
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = (w * 0.21f).coerceIn(dp(9.5f), dp(12.2f))
        textPaint.letterSpacing = 0.08f
        canvas.drawText(book.shortName, cx, ticket.centerY() - dp(1.5f), textPaint)

        textPaint.typeface = Ui.MONO
        textPaint.textSize = dp(9.5f)
        textPaint.alpha = 195
        textPaint.letterSpacing = 0.10f
        canvas.drawText(book.year2, cx, ticket.centerY() + dp(11.5f), textPaint)
        textPaint.alpha = 255
        textPaint.letterSpacing = 0f

        // Four vertical Notebook Seal gold dots (W1..W4) nestled between the lower bands
        val dotGap = dp(9.2f)
        val dotR = dp(2.7f)
        val firstDotY = b - dp(56f)
        for (i in 0 until 4) {
            val dy = firstDotY + i * dotGap
            val lit = book.notebookSealed.getOrElse(i) { false }
            if (lit) {
                fillPaint.shader = RadialGradient(
                    cx - dotR * 0.35f, dy - dotR * 0.35f, dotR * 1.4f,
                    intArrayOf(0xFFFFF1B8.toInt(), 0xFFC9A048.toInt()),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, dy, dotR, fillPaint)
                fillPaint.shader = null
                strokePaint.color = 0xFFF4DE9A.toInt()
            } else {
                fillPaint.color = Color.argb(95, 0, 0, 0)
                canvas.drawCircle(cx, dy, dotR, fillPaint)
                strokePaint.color = Color.argb(72, 242, 240, 230)
            }
            strokePaint.strokeWidth = dp(0.8f).coerceAtLeast(1f)
            canvas.drawCircle(cx, dy, dotR, strokePaint)
        }
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downKey = hitRects.firstOrNull { it.second.contains(event.x, event.y) }?.first
                return downKey != null
            }
            MotionEvent.ACTION_UP -> {
                val key = downKey
                downKey = null
                if (key != null && abs(event.x - downX) < dp(16f) && abs(event.y - downY) < dp(16f)) {
                    performClick()
                    onSelectBook?.invoke(key)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> downKey = null
        }
        return super.onTouchEvent(event)
    }
}

/** 3/4 closed hardcover preview showing curved spine, linen front board, and stacked cream pages. */
@SuppressLint("ViewConstructor")
class PulledBookPreviewView(context: Context) : View(context) {

    private var book: BookSummary? = null
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private fun dp(v: Float): Float = Ui.dpf(context, v)

    fun setBook(summary: BookSummary) {
        book = summary
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY && w > 0) w else Ui.dp(context, 108),
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY && h > 0) h else Ui.dp(context, 138)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = book ?: return
        val W = width.toFloat()
        val H = height.toFloat()
        val spineW = dp(16f)
        val pagesW = dp(7f)
        val coverRight = W - pagesW - dp(3f)
        val top = dp(2f)
        val bot = H - dp(6f)

        // Contact drop shadow
        fillPaint.color = Color.argb(120, 0, 0, 0)
        canvas.drawRoundRect(RectF(dp(4f), bot - dp(4f), W - dp(1f), bot + dp(5f)), dp(4f), dp(4f), fillPaint)

        // Stacked cream page block along right edge
        val pRect = RectF(coverRight - dp(1f), top + dp(3f), coverRight + pagesW, bot - dp(3f))
        fillPaint.color = 0xFFDDD5C2.toInt()
        canvas.drawRoundRect(pRect, dp(2f), dp(2f), fillPaint)
        strokePaint.color = 0xFFA39A86.toInt()
        strokePaint.strokeWidth = dp(0.9f)
        var px = pRect.left + dp(1.5f)
        while (px < pRect.right) {
            canvas.drawLine(px, pRect.top, px, pRect.bottom, strokePaint)
            px += dp(1.8f)
        }

        // Front cloth board
        val fRect = RectF(spineW - dp(1f), top, coverRight, bot)
        fillPaint.color = b.format.coverColor()
        canvas.drawRoundRect(fRect, dp(4f), dp(4f), fillPaint)
        strokePaint.strokeWidth = dp(0.6f)
        strokePaint.color = Color.argb(8, 255, 255, 255)
        var ly = top + dp(3f)
        while (ly < bot - dp(2f)) {
            canvas.drawLine(fRect.left, ly, fRect.right, ly, strokePaint)
            ly += dp(3f)
        }
        strokePaint.color = b.format.labelBorderColor()
        strokePaint.strokeWidth = dp(0.9f).coerceAtLeast(1f)
        canvas.drawRoundRect(fRect, dp(4f), dp(4f), strokePaint)

        // Left curved spine
        val sRect = RectF(dp(1f), top, spineW, bot)
        fillPaint.color = b.format.spineColor()
        canvas.drawRoundRect(sRect, dp(3f), dp(3f), fillPaint)
        fillPaint.shader = LinearGradient(
            sRect.left, top, sRect.right, top,
            intArrayOf(Color.argb(175, 0, 0, 0), Color.argb(30, 255, 255, 255), Color.argb(140, 0, 0, 0)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(sRect, dp(3f), dp(3f), fillPaint)
        fillPaint.shader = null

        // Raised bands on miniature spine
        fillPaint.color = Color.argb(140, 0, 0, 0)
        canvas.drawRect(sRect.left, top + dp(18f), sRect.right, top + dp(21f), fillPaint)
        canvas.drawRect(sRect.left, bot - dp(21f), sRect.right, bot - dp(18f), fillPaint)

        // Front board typography & official crest
        val cx = fRect.centerX()
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Ui.MONO
        textPaint.textSize = dp(8.5f)
        textPaint.color = b.format.labelColor()
        textPaint.alpha = 185
        textPaint.letterSpacing = 0.14f
        canvas.drawText(b.format.shortLabel(), cx, top + dp(18f), textPaint)

        textPaint.alpha = 255
        textPaint.typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
        textPaint.textSize = dp(15f)
        textPaint.letterSpacing = 0.08f
        canvas.drawText(b.shortName, cx, fRect.centerY() - dp(1f), textPaint)

        textPaint.typeface = Ui.MONO
        textPaint.textSize = dp(9.5f)
        textPaint.alpha = 195
        textPaint.letterSpacing = 0.12f
        canvas.drawText(b.year.toString(), cx, fRect.centerY() + dp(13f), textPaint)
        textPaint.alpha = 255
        textPaint.letterSpacing = 0f

        fillPaint.color = b.format.labelColor()
        fillPaint.alpha = 215
        canvas.save()
        canvas.translate(cx, bot - dp(20f))
        canvas.scale(0.18f, 0.18f)
        canvas.translate(-54f, -54.2f)
        canvas.drawPath(CrestPaths.LEFT, fillPaint)
        canvas.drawPath(CrestPaths.RIGHT, fillPaint)
        canvas.drawPath(CrestPaths.TORSO, fillPaint)
        canvas.drawCircle(54f, 42.8f, 5.6f, fillPaint)
        canvas.restore()
        fillPaint.alpha = 255
    }
}

/** 12-volume annual slipcase showing JAN..DEC (no Roman numerals). */
@SuppressLint("ViewConstructor")
class AnnualSlipcaseView(context: Context) : View(context) {

    private var slots: List<BookSummary?> = List(12) { null }
    private var selectedKey: String = ""
    var onSelectMonth: ((String) -> Unit)? = null

    private val hitRects = ArrayList<Pair<String, RectF>>()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private fun dp(v: Float): Float = Ui.dpf(context, v)

    fun setData(yearSlots: List<BookSummary?>, selectedMonthKey: String) {
        slots = yearSlots
        selectedKey = selectedMonthKey
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.dp(context, 108))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val W = width.toFloat()
        val H = height.toFloat()
        if (W <= 0f || H <= 0f) return
        hitRects.clear()

        val padX = dp(8f)
        val plankH = dp(10f)
        val plankTop = H - plankH
        val gap = dp(3.5f)
        val slotW = ((W - padX * 2f - gap * 11f) / 12f).coerceAtLeast(dp(12f))

        fillPaint.color = if (Ui.isLight) 0xFFE2DAC9.toInt() else 0xFF090807.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, W, H), dp(10f), dp(10f), fillPaint)

        for (i in 0 until 12) {
            val x = padX + i * (slotW + gap)
            val b = slots.getOrNull(i)
            val label = BookShelfStore.MONTH_SHORT[i + 1]
            if (b != null) {
                val top = dp(10f)
                val rect = RectF(x, top, x + slotW, plankTop)
                hitRects.add(b.monthKey to rect)

                fillPaint.color = b.format.spineColor()
                canvas.drawRoundRect(rect, dp(2.5f), dp(2.5f), fillPaint)
                fillPaint.shader = LinearGradient(
                    x, top, x + slotW, top,
                    intArrayOf(Color.argb(150, 0, 0, 0), Color.argb(26, 255, 255, 255), Color.argb(165, 0, 0, 0)),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(rect, dp(2.5f), dp(2.5f), fillPaint)
                fillPaint.shader = null

                if (b.monthKey == selectedKey) {
                    strokePaint.color = 0xFFE2BE78.toInt()
                    strokePaint.strokeWidth = dp(1.1f).coerceAtLeast(1f)
                    canvas.drawRoundRect(rect, dp(2.5f), dp(2.5f), strokePaint)
                }

                // Miniature gold dots for sealed notebooks
                val dStartY = top + dp(8f)
                for (d in 0 until 4) {
                    if (!b.notebookSealed.getOrElse(d) { false }) continue
                    fillPaint.color = 0xFFE2BE78.toInt()
                    canvas.drawCircle(rect.centerX(), dStartY + d * dp(5f), dp(1.6f), fillPaint)
                }

                textPaint.color = b.format.labelColor()
                textPaint.typeface = Ui.MONO
                textPaint.textSize = dp(9.5f)
                textPaint.textAlign = Paint.Align.CENTER
                canvas.save()
                canvas.translate(rect.centerX() + dp(2.5f), plankTop - dp(20f))
                canvas.rotate(-90f)
                canvas.drawText(label, 0f, 0f, textPaint)
                canvas.restore()
            } else {
                val top = dp(20f)
                val dash = dp(2.5f)
                dashPaint.color = if (Ui.isLight) Color.argb(64, 22, 24, 15) else Color.argb(34, 242, 240, 230)
                dashPaint.strokeWidth = dp(0.75f).coerceAtLeast(1f)
                dashPaint.pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
                canvas.drawRect(x, top, x + slotW, plankTop, dashPaint)
                dashPaint.pathEffect = null

                textPaint.color = if (Ui.isLight) Color.argb(128, 22, 24, 15) else Color.argb(66, 242, 240, 230)
                textPaint.typeface = Ui.MONO
                textPaint.textSize = dp(8.5f)
                textPaint.textAlign = Paint.Align.CENTER
                canvas.save()
                canvas.translate(x + slotW * 0.5f + dp(2.2f), plankTop - dp(18f))
                canvas.rotate(-90f)
                canvas.drawText(label, 0f, 0f, textPaint)
                canvas.restore()
            }
        }

        // Walnut plank base
        fillPaint.shader = LinearGradient(
            0f, plankTop, 0f, H,
            if (Ui.isLight) 0xFFB09B7D.toInt() else 0xFF28221B.toInt(),
            if (Ui.isLight) 0xFF837056.toInt() else 0xFF0E0B09.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, plankTop, W, H, fillPaint)
        fillPaint.shader = null
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val hit = hitRects.firstOrNull { it.second.contains(event.x, event.y) }?.first
            if (hit != null) {
                performClick()
                onSelectMonth?.invoke(hit)
                return true
            }
        }
        return event.actionMasked == MotionEvent.ACTION_DOWN &&
            hitRects.any { it.second.contains(event.x, event.y) }
    }
}
