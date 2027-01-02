package com.alsayed.gatekeeper

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

sealed class BookPage {
    object ClothCover : BookPage()
    object Frontispiece : BookPage()
    data class DaySpread(
        val day: Int,
        val monthNum: Int,
        val year: Int,
        val dateKey: String,
        val notebook: Int,
        val posInNotebook: Int,
        val daysInNotebook: Int,
        val specs: List<StampSpec>,
        val isFdc: Boolean,
        val isSovereignDay: Boolean,
        val echoLine: String
    ) : BookPage()
}

object BookPageLoader {
    private fun parseDay(dateLabel: String): Int {
        val t = dateLabel.trim()
        if (t.contains('-')) {
            val last = t.substringAfterLast('-').toIntOrNull()
            if (last != null && last in 1..31) return last
        }
        return (t.substringBefore(' ').toIntOrNull() ?: 1).coerceIn(1, 31)
    }

    private fun notebookMotifLabel(nb: Int): String = when (nb) {
        1 -> "W1 \u00B7 ARCHITECTURAL"
        2 -> "W2 \u00B7 BOTANICAL"
        3 -> "W3 \u00B7 ASTRONOMICAL"
        else -> "W4 \u00B7 CARTOGRAPHIC"
    }

    fun motifLabel(nb: Int): String = notebookMotifLabel(nb)

    fun load(
        context: Context,
        summary: BookSummary,
        preloadedSpecs: List<StampSpec>? = null
    ): List<BookPage> {
        val pages = ArrayList<BookPage>()
        pages.add(BookPage.ClothCover)
        pages.add(BookPage.Frontispiece)

        val monthSpecs = preloadedSpecs ?: StampSpecs.monthSpecs(context, summary.monthKey)
        if (monthSpecs.isEmpty()) return pages

        // Index prior completed sessions by exact trimmed task for honest Personal Echo lines.
        val allSessions = try {
            HistoryStore.allSessions(context)
        } catch (_: Throwable) {
            emptyList()
        }.filter { !it.partial && it.minutes >= ArchiveStore.MIN_SESSION_MINUTES && it.task.isNotBlank() }
            .sortedBy { it.timestamp }

        val byDay = HashMap<Int, MutableList<StampSpec>>()
        for (sp in monthSpecs) {
            val d = parseDay(sp.dateLabel)
            byDay.getOrPut(d) { ArrayList() }.add(sp)
        }
        val sortedDays = byDay.keys.sorted()
        val firstDay = sortedDays.firstOrNull()

        val nbDays = HashMap<Int, MutableList<Int>>()
        for (d in sortedDays) {
            val nb = BookShelfStore.notebookOfDay(d)
            nbDays.getOrPut(nb) { ArrayList() }.add(d)
        }

        for (d in sortedDays) {
            val daySpecs = byDay[d]!!.sortedBy { it.startMinuteOfDay }
            val nb = BookShelfStore.notebookOfDay(d)
            val nbList = nbDays[nb] ?: listOf(d)
            val pos = nbList.indexOf(d) + 1
            val dateKey = String.format(Locale.US, "%04d-%02d-%02d", summary.year, summary.monthNum, d)
            val dayMinutes = daySpecs.sumOf { it.minutes }
            val isSovereign = dayMinutes >= 600 && daySpecs.all { it.passes.isEmpty() }
            val isFdc = d == firstDay && d in 1..3

            var echo = ""
            for (sp in daySpecs) {
                val key = sp.task.trim()
                if (key.isBlank()) continue
                val prev = allSessions.lastOrNull {
                    it.date < dateKey && it.task.trim().equals(key, ignoreCase = true)
                }
                if (prev != null) {
                    val parts = prev.date.split("-")
                    val pm = (parts.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, 12)
                    val pd = parts.getOrNull(2)?.toIntOrNull() ?: 1
                    echo = "Echo \u00B7 Last session \u00B7 ${prev.minutes}m \u00B7 $pd ${BookShelfStore.MONTH_SHORT[pm]}"
                    break
                }
            }

            pages.add(
                BookPage.DaySpread(
                    day = d,
                    monthNum = summary.monthNum,
                    year = summary.year,
                    dateKey = dateKey,
                    notebook = nb,
                    posInNotebook = pos,
                    daysInNotebook = nbList.size,
                    specs = daySpecs,
                    isFdc = isFdc,
                    isSovereignDay = isSovereign,
                    echoLine = echo
                )
            )
        }
        return pages
    }

    fun goalMetDays(context: Context, summary: BookSummary): Int {
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, summary.year)
            set(Calendar.MONTH, summary.monthNum - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val keys = HashSet<String>(daysInMonth)
        for (d in 1..daysInMonth) keys.add(String.format(Locale.US, "%s-%02d", summary.monthKey, d))
        val stats = try {
            HistoryStore.dayStatsForDates(context, keys)
        } catch (_: Throwable) {
            return 0
        }
        return stats.values.count { it.focusMinutes >= goalMin }
    }
}

/**
 * Interactive clothbound book viewer placed directly in ArchiveActivity's content slot
 * (outside any vertical ScrollView so horizontal finger-drag turns pages smoothly).
 */
@SuppressLint("ViewConstructor")
class BookViewerView(
    context: Context,
    private val summary: BookSummary,
    initialPage: Int,
    private val onPageChanged: (Int) -> Unit,
    private val onCloseBook: () -> Unit
) : LinearLayout(context) {

    private val monthSpecs: List<StampSpec> = StampSpecs.monthSpecs(context, summary.monthKey)
    private val pages: List<BookPage> = BookPageLoader.load(context, summary, monthSpecs)
    private var pageIdx: Int = initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

    private val flipHost: BookFlipHost
    private val chipButtons = ArrayList<Pair<Int, TextView>>()
    private val prevBtn: TextView
    private val nextBtn: TextView
    private val folioTv: TextView
    private var animating = false

    private fun hairline(): Int = Ui.dpf(context, 0.75f).roundToInt().coerceAtLeast(1)

    init {
        orientation = VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        val padH = Ui.dimenPx(context, R.dimen.book_viewer_pad_h)
        setPadding(padH, Ui.dp(context, 2), padH, Ui.dp(context, 14))

        // Top bar: Back to shelf + Cover / Front / W1–W4 quick-jump chips
        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(context, 10))
        }
        topBar.addView(Ui.noBreak(TextView(context).apply {
            text = "\u2190 Shelf"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(context, 99f), Ui.LINE_STRONG, hairline())
            setPadding(Ui.dp(context, 10), Ui.dp(context, 5), Ui.dp(context, 10), Ui.dp(context, 5))
            isClickable = true
            setOnClickListener { onCloseBook() }
        }), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = Ui.dp(context, 8)
        })

        val pillWrap = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(context, 99f), Ui.LINE, hairline())
            setPadding(Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2))
        }
        val chips = listOf(
            "Cover" to 0,
            "Front" to 1,
            "W1" to firstIndexForNotebook(1),
            "W2" to firstIndexForNotebook(2),
            "W3" to firstIndexForNotebook(3),
            "W4" to firstIndexForNotebook(4)
        )
        for ((label, targetIdx) in chips) {
            val enabled = targetIdx >= 0
            val tv = Ui.noBreak(TextView(context).apply {
                text = label
                typeface = Ui.MONO
                textSize = 9.5f
                gravity = Gravity.CENTER
                alpha = if (enabled) 1f else 0.30f
                setPadding(Ui.dp(context, 8), Ui.dp(context, 4), Ui.dp(context, 8), Ui.dp(context, 4))
                isClickable = enabled
                if (enabled) {
                    setOnClickListener { goToPage(targetIdx) }
                }
            })
            chipButtons.add(targetIdx to tv)
            pillWrap.addView(tv)
        }
        val pillScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(pillWrap)
        }
        topBar.addView(pillScroll, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(topBar)

        // Interactive page-flip stage with live finger drag & spine gutter shadow
        flipHost = BookFlipHost(
            context = context,
            canGoPrev = { pageIdx > 0 && !animating },
            canGoNext = { pageIdx < pages.lastIndex && !animating },
            onTurn = { dir -> goToPage(pageIdx + dir) }
        )
        addView(flipHost, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // Footer nav: Prev / Page readout / Next
        val foot = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 2), Ui.dp(context, 10), Ui.dp(context, 2), 0)
        }
        prevBtn = Ui.noBreak(TextView(context).apply {
            text = "\u2190 Prev"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(context, 99f), Ui.LINE_STRONG, hairline())
            setPadding(Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 12), Ui.dp(context, 6))
            isClickable = true
            setOnClickListener { goToPage(pageIdx - 1) }
        })
        folioTv = Ui.noBreak(TextView(context).apply {
            typeface = Ui.MONO
            textSize = 9.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.DIM)
        })
        nextBtn = Ui.noBreak(TextView(context).apply {
            text = "Next \u2192"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(context, 99f), Ui.LINE_STRONG, hairline())
            setPadding(Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 12), Ui.dp(context, 6))
            isClickable = true
            setOnClickListener { goToPage(pageIdx + 1) }
        })
        foot.addView(prevBtn)
        foot.addView(folioTv, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        foot.addView(nextBtn)
        addView(foot)

        mountCurrentPage(animateDir = 0)
    }

    private fun firstIndexForNotebook(nb: Int): Int =
        pages.indexOfFirst { it is BookPage.DaySpread && it.notebook == nb }

    private fun goToPage(target: Int) {
        if (animating) return
        val clamped = target.coerceIn(0, pages.lastIndex)
        if (clamped == pageIdx) return
        val dir = if (clamped > pageIdx) 1 else -1
        animating = true
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        flipHost.animateTurnOut(dir) {
            pageIdx = clamped
            onPageChanged(pageIdx)
            mountCurrentPage(animateDir = dir)
            animating = false
        }
    }

    private fun mountCurrentPage(animateDir: Int) {
        val page = pages[pageIdx]
        val view = when (page) {
            is BookPage.ClothCover -> buildClothCover()
            is BookPage.Frontispiece -> buildFrontispiece()
            is BookPage.DaySpread -> buildDaySpread(page)
        }
        flipHost.setLeaf(view, animateDir)
        updateChrome()
    }

    private fun updateChrome() {
        val cur = pages[pageIdx]
        chipButtons.forEachIndexed { idx, (target, tv) ->
            val active = when (idx) {
                0 -> cur is BookPage.ClothCover
                1 -> cur is BookPage.Frontispiece
                else -> cur is BookPage.DaySpread && cur.notebook == (idx - 1)
            }
            tv.background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(context, 99f)) else null
            tv.setTextColor(if (active) Ui.TEXT else if (target >= 0) Ui.MUTED else Ui.DIM)
        }
        val canPrev = pageIdx > 0
        val canNext = pageIdx < pages.lastIndex
        prevBtn.isEnabled = canPrev
        prevBtn.alpha = if (canPrev) 1f else 0.30f
        nextBtn.isEnabled = canNext
        nextBtn.alpha = if (canNext) 1f else 0.30f

        folioTv.text = when (cur) {
            is BookPage.ClothCover -> "CLOTH COVER"
            is BookPage.Frontispiece -> "INSIDE COVER"
            is BookPage.DaySpread -> "DAY ${pageIdx - 1} / ${(pages.size - 2).coerceAtLeast(1)}"
        }
    }

    private fun buildClothCover(): View {
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val coverScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
        }
        val coverFrame = FrameLayout(context).apply {
            background = ClothCoverDrawable(context, summary)
            isClickable = true
            setOnClickListener { goToPage(1) }
        }
        val col = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                Ui.dp(context, 38),
                Ui.dp(context, if (isLand) 14 else 28),
                Ui.dp(context, 24),
                Ui.dp(context, if (isLand) 14 else 26)
            )
        }
        col.addView(Ui.noBreak(TextView(context).apply {
            text = "${summary.shortName} ${summary.year}"
            typeface = Ui.MONO
            textSize = 9.5f
            letterSpacing = 0.22f
            setTextColor(0xFFC9A452.toInt())
        }))
        col.addView(View(context), LayoutParams(1, 0, 1f))

        val inset = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.roundRect(Color.argb(56, 0, 0, 0), Ui.dpf(context, 8f), Color.argb(72, 226, 190, 120), hairline())
            setPadding(Ui.dp(context, 16), Ui.dp(context, if (isLand) 14 else 28), Ui.dp(context, 16), Ui.dp(context, if (isLand) 14 else 28))
            addView(CrestGlyphView(context, 0xFFE2BE78.toInt()), LayoutParams(Ui.dp(context, if (isLand) 30 else 42), Ui.dp(context, if (isLand) 30 else 42)).apply {
                bottomMargin = Ui.dp(context, if (isLand) 6 else 12)
            })
            addView(Ui.noBreak(TextView(context).apply {
                text = summary.fullName.substringBefore(" ")
                typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
                textSize = if (isLand) 22f else 29f
                setTextColor(0xFFF4DE9A.toInt())
            }))
            addView(Ui.noBreak(TextView(context).apply {
                text = summary.year.toString()
                typeface = Ui.MONO
                textSize = 13f
                letterSpacing = 0.34f
                setTextColor(Color.argb(184, 244, 222, 154))
                setPadding(0, Ui.dp(context, 6), 0, 0)
            }))
            addView(Ui.noBreak(TextView(context).apply {
                text = "${summary.format.editionName().uppercase(Locale.US)} \u00B7 ${summary.stampCount} STAMPS \u00B7 ${Ui.formatDuration(summary.totalMinutes)}"
                typeface = Ui.MONO
                textSize = 9.5f
                letterSpacing = 0.10f
                setTextColor(Color.argb(150, 244, 222, 154))
                setPadding(0, Ui.dp(context, 14), 0, 0)
            }))
        }
        col.addView(inset, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        col.addView(View(context), LayoutParams(1, 0, 1f))

        col.addView(Ui.noBreak(TextView(context).apply {
            text = "SWIPE OR TAP TO OPEN \u2192"
            typeface = Ui.MONO
            textSize = 9.5f
            gravity = Gravity.CENTER
            letterSpacing = 0.14f
            setTextColor(0xFFF4DE9A.toInt())
            background = Ui.roundRect(Color.argb(20, 226, 190, 120), Ui.dpf(context, 99f), Color.argb(102, 226, 190, 120), hairline())
            setPadding(Ui.dp(context, 16), Ui.dp(context, 11), Ui.dp(context, 16), Ui.dp(context, 11))
            isClickable = true
            setOnClickListener { goToPage(1) }
        }), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        coverFrame.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        coverScroll.addView(coverFrame, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return coverScroll
    }

    private fun buildFrontispiece(): View {
        val goalDays = BookPageLoader.goalMetDays(context, summary)
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            background = InnerPaperDrawable(context)
        }
        val col = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(context, 22), Ui.dp(context, 20), Ui.dp(context, 16), Ui.dp(context, 20))
        }
        col.addView(Ui.capsLabel(context, "Inside Cover \u00B7 Month Summary", Ui.MUTED, 9.5f))
        col.addView(Ui.noBreak(TextView(context).apply {
            text = summary.fullName
            typeface = Ui.SERIF
            textSize = 23f
            setTextColor(Ui.TEXT)
            setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 2))
        }))
        col.addView(Ui.noBreak(TextView(context).apply {
            text = "${Ui.formatDuration(summary.totalMinutes)} \u00B7 ${summary.stampCount} stamps \u00B7 $goalDays goal days"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(Ui.MUTED)
        }))
        col.addView(View(context).apply { setBackgroundColor(Ui.LINE_STRONG) }, LayoutParams(Ui.dp(context, 140), hairline()).apply {
            topMargin = Ui.dp(context, 14)
            bottomMargin = Ui.dp(context, 16)
        })

        val bookPlates = MonthlyPlates.loadWithSpecs(context, summary.monthKey, monthSpecs)
        col.addView(Ui.capsLabel(context, "The 5 Monthly Stamps", if (bookPlates.hasExLibris) Ui.GOLD else Ui.SAGE, 9f))
        val platesRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 10))
        }
        bookPlates.plates.forEachIndexed { idx, plate ->
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                setOnClickListener { MonthlyPlates.showPlateDialog(context, plate, summary.fullName) }
                addView(MonthlyPlateView(context).apply { setPlate(plate) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                addView(Ui.fitSingleLine(TextView(context).apply {
                    text = plate.shortLabel
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (plate.tier == 3) Ui.GOLD else Ui.MUTED)
                    setPadding(0, Ui.dp(context, 4), 0, 0)
                }, 7, 10))
            }
            platesRow.addView(cell, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < bookPlates.plates.lastIndex) marginEnd = Ui.dp(context, 5)
            })
        }
        col.addView(platesRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        if (bookPlates.hasExLibris) {
            col.addView(ExLibrisView(context, summary.fullName), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(context, 12)
            })
        }

        val keptIds = ArchiveStore.keptForMonth(context, summary.monthKey)
        val keptSpecsAll = monthSpecs
        val currentMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        val closedMonth = summary.monthKey < currentMonthKey
        if (!(closedMonth && keptIds.isEmpty())) {
            col.addView(Ui.capsLabel(
                context,
                "Kept Specimens \u00B7 ${keptIds.size}/${ArchiveStore.KEPT_SPECIMEN_CAP}",
                Ui.MUTED,
                8.6f
            ))
            val keptRow = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 12))
            }
            for (slot in 0 until ArchiveStore.KEPT_SPECIMEN_CAP) {
                val keptId = keptIds.getOrNull(slot)
                val keptSpec = keptId?.let { id -> keptSpecsAll.firstOrNull { it.sessionId == id } }
                val cell = FrameLayout(context).apply {
                    background = if (keptSpec != null) {
                        Ui.roundRect(Ui.SURFACE_2, Ui.dpf(context, 8f), Ui.LINE_STRONG, hairline())
                    } else {
                        GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = Ui.dpf(context, 8f)
                            setColor(Color.TRANSPARENT)
                            setStroke(hairline(), Ui.LINE_STRONG, Ui.dpf(context, 3f), Ui.dpf(context, 3f))
                        }
                    }
                    setPadding(Ui.dp(context, 3), Ui.dp(context, 3), Ui.dp(context, 3), Ui.dp(context, 3))
                }
                if (keptSpec != null) {
                    val cw = ((Ui.usableWidthPx(context) - Ui.dp(context, 120)) / 4).coerceAtLeast(Ui.dp(context, 56))
                    val ch = (cw * SessionStamp.aspect(keptSpec.format)).roundToInt().coerceAtLeast(1)
                    val bmp = try {
                        SessionStamp.bitmap(keptSpec, cw, ch)
                    } catch (_: Throwable) {
                        null
                    }
                    cell.addView(ImageView(context).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = keptSpec.task
                    }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                }
                keptRow.addView(cell, LayoutParams(0, Ui.dp(context, 62), 1f).apply {
                    if (slot < ArchiveStore.KEPT_SPECIMEN_CAP - 1) marginEnd = Ui.dp(context, 5)
                })
            }
            col.addView(keptRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        col.addView(Ui.capsLabel(context, "Notebook Seal \u00B7 W1\u2013W4", Ui.MUTED, 8.6f))
        val sealedCard = LinearLayout(context).apply {
            orientation = VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(context, 12f), Ui.LINE, hairline())
            setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10))
        }
        val ranges = arrayOf("1\u20137", "8\u201314", "15\u201321", "22\u2013end")
        for (i in 0 until 4) {
            val sealed = summary.notebookSealed.getOrElse(i) { false }
            val nb = i + 1
            sealedCard.addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(context, 5), 0, Ui.dp(context, 5))
                isClickable = firstIndexForNotebook(nb) >= 0
                setOnClickListener {
                    val idx = firstIndexForNotebook(nb)
                    if (idx >= 0) goToPage(idx)
                }
                addView(TextView(context).apply {
                    text = if (sealed) "\u25CF" else "\u25CB"
                    typeface = Ui.MONO
                    textSize = 10f
                    setTextColor(if (sealed) Ui.GOLD else Ui.DIM)
                    setPadding(0, 0, Ui.dp(context, 8), 0)
                })
                addView(Ui.singleLineEllipsize(TextView(context).apply {
                    text = "${BookPageLoader.motifLabel(nb)}  (${ranges[i]})"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (sealed) Ui.TEXT else Ui.MUTED)
                }), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(context, 6) })
                addView(TextView(context).apply {
                    text = if (sealed) "SEALED" else "OPEN"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (sealed) Ui.GOLD else Ui.DIM)
                })
            })
        }
        col.addView(sealedCard, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(context, 8)
            bottomMargin = Ui.dp(context, 16)
        })

        col.addView(View(context), LayoutParams(1, 0, 1f))
        col.addView(TextView(context).apply {
            text = if (pages.size > 2) "Swipe left to browse active days \u00B7 use W1\u2013W4 chips to jump"
            else "No completed 20m+ stamps recorded in ${summary.shortName} yet."
            typeface = Ui.SANS
            textSize = 10.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.DIM)
        })
        scroll.addView(col)
        return scroll
    }

    private fun buildDaySpread(page: BookPage.DaySpread): View {
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            background = InnerPaperDrawable(context)
        }
        val col = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 14), Ui.dp(context, 14), Ui.dp(context, 18))
        }
        val dayTotalMin = page.specs.sumOf { it.minutes }

        col.addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(context, 8))
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(Ui.noBreak(TextView(context).apply {
                    text = "${page.day} ${BookShelfStore.MONTH_SHORT[page.monthNum]} ${page.year}"
                    typeface = Ui.SERIF
                    textSize = 20f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(context).apply {
                    text = "${BookPageLoader.motifLabel(page.notebook)} (${page.posInNotebook}/${page.daysInNotebook})"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(Ui.SAGE)
                }))
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(context).apply {
                text = Ui.formatDuration(dayTotalMin)
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.MUTED)
            }))
        })
        col.addView(View(context).apply { setBackgroundColor(Ui.LINE) }, LayoutParams(LayoutParams.MATCH_PARENT, hairline()).apply {
            bottomMargin = Ui.dp(context, 10)
        })

        if (page.isFdc) {
            col.addView(Ui.noBreak(TextView(context).apply {
                text = "FIRST DAY COVER \u00B7 First stamp of the month"
                typeface = Ui.MONO
                textSize = 9.5f
                letterSpacing = 0.10f
                setTextColor(Ui.SAGE)
                background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(context, 4f), Ui.SAGE_BORDER, hairline())
                setPadding(Ui.dp(context, 8), Ui.dp(context, 3), Ui.dp(context, 8), Ui.dp(context, 3))
            }), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(context, 8)
            })
        }

        if (page.isSovereignDay) {
            col.addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(0xFF14110B.toInt(), Ui.dpf(context, 10f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(context, 10), Ui.dp(context, 8), Ui.dp(context, 10), Ui.dp(context, 8))
                addView(LinearLayout(context).apply {
                    orientation = VERTICAL
                    addView(TextView(context).apply {
                        text = "Sovereign Day Folio"
                        typeface = Ui.SERIF
                        textSize = 14f
                        setTextColor(0xFFF4DE9A.toInt())
                    })
                    addView(TextView(context).apply {
                        text = "10h+ in one day \u00B7 ${Ui.formatDuration(dayTotalMin)} \u00B7 0 pass"
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(0xFFC9A452.toInt())
                    })
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.capsLabel(context, "RARE", Ui.GOLD, 8.2f))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(context, 10)
            })
        }

        // Detect Se-tenant Pairs: two clean 90m+ sessions on the same day, placed side by side.
        val used = HashSet<String>()
        val entries = ArrayList<Pair<StampSpec, StampSpec?>>()
        for (i in page.specs.indices) {
            val a = page.specs[i]
            if (a.sessionId in used) continue
            val partner = if (a.minutes >= 90 && a.passes.isEmpty()) {
                page.specs.drop(i + 1).firstOrNull {
                    it.sessionId !in used && it.minutes >= 90 && it.passes.isEmpty()
                }
            } else null
            used.add(a.sessionId)
            if (partner != null) {
                used.add(partner.sessionId)
                entries.add(a to partner)
            } else {
                entries.add(a to null)
            }
        }

        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val innerW = (Ui.usableWidthPx(context) - Ui.dp(context, 66)).coerceAtLeast(Ui.dp(context, 200))
        val useTwoColPortrait = (summary.format == BookFormat.PORTRAIT || isLand) &&
            entries.all { it.second == null } && entries.size > 1

        if (useTwoColPortrait) {
            val cellW = (innerW - Ui.dp(context, 8)) / 2
            for (pair in entries.chunked(2)) {
                val row = LinearLayout(context).apply { orientation = HORIZONTAL }
                pair.forEachIndexed { cIdx, (spec, _) ->
                    row.addView(buildStampTile(spec, cellW - Ui.dp(context, 10)), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (cIdx == 0 && pair.size > 1) marginEnd = Ui.dp(context, 8)
                    })
                }
                if (pair.size == 1) row.addView(View(context), LayoutParams(0, 1, 1f))
                col.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(context, 9)
                })
            }
        } else {
            for ((a, b) in entries) {
                if (b != null) {
                    val mount = LinearLayout(context).apply {
                        orientation = VERTICAL
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(context, 10f), Ui.GOLD_BORDER, hairline())
                        setPadding(Ui.dp(context, 6), Ui.dp(context, 6), Ui.dp(context, 6), Ui.dp(context, 6))
                        addView(SeTenantPairView(context, a, b) { tapped -> showStampDialog(tapped) })
                        addView(LinearLayout(context).apply {
                            orientation = HORIZONTAL
                            setPadding(Ui.dp(context, 2), Ui.dp(context, 5), Ui.dp(context, 2), 0)
                            addView(Ui.noBreak(TextView(context).apply {
                                text = "SE-TENANT PAIR \u00B7 Two 90m+ clean blocks"
                                typeface = Ui.MONO
                                textSize = 9.5f
                                setTextColor(Ui.GOLD)
                            }), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                            addView(Ui.noBreak(TextView(context).apply {
                                text = "${a.minutes + b.minutes}m \u00B7 0 pass"
                                typeface = Ui.MONO
                                textSize = 9.5f
                                setTextColor(Ui.MUTED)
                            }))
                        })
                    }
                    col.addView(mount, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = Ui.dp(context, 9)
                    })
                } else {
                    val maxH = (Ui.usableHeightPx(context) * 0.54f).roundToInt().coerceAtLeast(Ui.dp(context, 140))
                    val maxWForH = (maxH / SessionStamp.aspect(a.format)).roundToInt().coerceAtLeast(Ui.dp(context, 120))
                    val tileW = minOf(innerW - Ui.dp(context, 12), maxWForH)
                    val wrapLp = if (tileW < innerW - Ui.dp(context, 12)) tileW + Ui.dp(context, 10) else LayoutParams.MATCH_PARENT
                    col.addView(buildStampTile(a, tileW), LayoutParams(wrapLp, LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = Ui.dp(context, 9)
                    })
                }
            }
        }

        if (page.echoLine.isNotBlank()) {
            col.addView(Ui.noBreak(TextView(context).apply {
                text = page.echoLine
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(context, 6), 0, 0)
            }))
        }

        scroll.addView(col)
        return scroll
    }

    private fun buildStampTile(spec: StampSpec, targetWidthPx: Int): View {
        val isImperf = spec.minutes >= 150 && spec.passes.isEmpty()
        val darkStock = spec.grade >= 4 || isImperf
        val mountBg = when {
            Ui.isLight -> Ui.SURFACE_2
            isImperf -> 0xFF28221A.toInt()
            spec.grade == 5 -> 0xFF332C22.toInt() // Lifted warm dark backing so G5 perforations stay visible
            darkStock -> 0xFF2A2E2A.toInt()
            else -> Ui.SURFACE_2
        }
        val borderCol = if (isImperf || spec.grade == 5) Ui.GOLD_BORDER else Ui.LINE_STRONG
        val w = targetWidthPx.coerceAtLeast(Ui.dp(context, 90))
        val h = (w * SessionStamp.aspect(spec.format)).roundToInt().coerceAtLeast(1)
        val bmp = try {
            SessionStamp.bitmap(spec, w, h)
        } catch (_: Throwable) {
            null
        }
        return LinearLayout(context).apply {
            orientation = VERTICAL
            background = Ui.roundRect(mountBg, Ui.dpf(context, 9f), borderCol, hairline())
            setPadding(Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5))
            isClickable = true
            setOnClickListener { showStampDialog(spec) }
            addView(ImageView(context).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = spec.task
            }, LayoutParams(LayoutParams.MATCH_PARENT, h))
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                setPadding(Ui.dp(context, 2), Ui.dp(context, 4), Ui.dp(context, 2), 0)
                addView(Ui.noBreak(TextView(context).apply {
                    text = spec.timeWindow
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(Ui.DIM)
                }), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(context).apply {
                    text = if (isImperf) "IMPERF" else "G${spec.grade} \u00B7 ${spec.minutes}m"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (isImperf || spec.grade == 5) Ui.GOLD else Ui.MUTED)
                }))
            })
        }
    }

    private fun showStampDialog(spec: StampSpec) {
        val dlg = Dialog(context)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val isImperf = spec.minutes >= 150 && spec.passes.isEmpty()
        val mountBg = if (!Ui.isLight && (spec.grade == 5 || isImperf)) 0xFF242018.toInt() else Ui.SURFACE_2
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutDirection = LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(context, Ui.BG, 22, if (spec.grade == 5 || isImperf) Ui.GOLD_BORDER else Ui.LINE_STRONG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 14), Ui.dp(context, 16), Ui.dp(context, 14))
        }
        card.addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(context, 10))
            addView(Ui.noBreak(TextView(context).apply {
                text = if (isImperf) "Imperforate Proof (150m+, 0 pass)" else StampSpecs.gradeLabel(spec.grade)
                typeface = Ui.SERIF
                textSize = 18f
                setTextColor(Ui.TEXT)
            }), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.circleIconButton(context, IconKind.CLOSE, 34, 15) { dlg.dismiss() })
        })

        val aspect = SessionStamp.aspect(spec.format)
        val maxWByWidth = (Ui.usableWidthPx(context) - Ui.dp(context, 72)).coerceAtLeast(Ui.dp(context, 180))
        val maxHByHeight = (Ui.usableHeightPx(context) * 0.50f).roundToInt().coerceAtLeast(Ui.dp(context, 120))
        val maxW = minOf(maxWByWidth, (maxHByHeight / aspect).roundToInt()).coerceAtLeast(Ui.dp(context, 120))
        val bmpH = (maxW * aspect).roundToInt().coerceAtLeast(1)
        val bmp = try {
            SessionStamp.bitmap(spec, maxW, bmpH)
        } catch (_: Throwable) {
            null
        }
        val frame = FrameLayout(context).apply {
            background = Ui.roundRect(mountBg, Ui.dpf(context, 12f), Ui.LINE_STRONG, hairline())
            setPadding(Ui.dp(context, 8), Ui.dp(context, 8), Ui.dp(context, 8), Ui.dp(context, 8))
            addView(ImageView(context).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = spec.task
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, bmpH))
        }
        card.addView(frame)
        card.addView(TextView(context).apply {
            text = "${spec.dateLabel} \u00B7 ${spec.timeWindow} \u00B7 ${spec.minutes}m"
            typeface = Ui.MONO
            textSize = 10f
            setTextColor(Ui.TEXT)
            setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 2))
        })
        card.addView(TextView(context).apply {
            text = "${spec.holds.size} holds \u00B7 ${spec.passes.size} passes"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.MUTED)
        })
        if (spec.task.isNotBlank()) {
            card.addView(Ui.singleLineEllipsize(TextView(context).apply {
                text = spec.task
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(context, 4), 0, 0)
            }))
        }
        val keptNow = ArchiveStore.isKept(context, summary.monthKey, spec.sessionId)
        card.addView(Ui.pillAction(
            context,
            if (keptNow) "Remove specimen" else "Keep specimen",
            Ui.GOLD_SOFT,
            Ui.GOLD,
            Ui.GOLD_BORDER
        ) {
            val kept = ArchiveStore.toggleKept(context, summary.monthKey, spec.sessionId)
            if (!kept && !keptNow) {
                Toast.makeText(context, "4 specimens kept for this month", Toast.LENGTH_SHORT).show()
            }
            dlg.dismiss()
            mountCurrentPage(0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 40)).apply {
            topMargin = Ui.dp(context, 10)
        })
        card.addView(Ui.creamButton(context, "Close") { dlg.dismiss() }, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 46)).apply {
            topMargin = Ui.dp(context, 8)
        })

        val scroller = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val wrapper = FrameLayout(context).apply {
            setPadding(Ui.dp(context, 16), 0, Ui.dp(context, 16), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dlg.setContentView(wrapper)
        dlg.show()
        ArchiveActivity.trackIfOwned(context, dlg)
        val act = context as? android.app.Activity
        if (act != null) {
            Ui.applyDialogSafeArea(act, dlg, wrapper, scroller, 16, 12)
        } else {
            dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        Ui.animateDialogIn(card)
    }

    /** Side-by-side Se-tenant Pair scaled to fit row width with one shared rouletted perforation seam. */
    @SuppressLint("ViewConstructor")
    private class SeTenantPairView(
        context: Context,
        private val leftSpec: StampSpec,
        private val rightSpec: StampSpec,
        private val onTapStamp: (StampSpec) -> Unit
    ) : View(context) {

        private val srcRect = Rect()
        private val dstRect = RectF()
        private val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 226, 190, 120)
            strokeWidth = Ui.dpf(context, 0.85f).coerceAtLeast(1f)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
            val halfW = w * 0.5f
            val h = (halfW * SessionStamp.aspect(leftSpec.format)).roundToInt().coerceAtLeast(1)
            setMeasuredDimension(w, h)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            val halfW = w / 2
            val cropEdge = (halfW * leftSpec.issue.perfBase()).roundToInt().coerceAtLeast(2)
            val rawW = halfW + cropEdge

            val leftBmp = try { SessionStamp.bitmap(leftSpec, rawW, h) } catch (_: Throwable) { null }
            val rightBmp = try { SessionStamp.bitmap(rightSpec, rawW, h) } catch (_: Throwable) { null }

            if (leftBmp != null) {
                srcRect.set(0, 0, rawW - cropEdge, h)
                dstRect.set(0f, 0f, halfW.toFloat(), h.toFloat())
                canvas.drawBitmap(leftBmp, srcRect, dstRect, null)
            }
            if (rightBmp != null) {
                srcRect.set(cropEdge, 0, rawW, h)
                dstRect.set(halfW.toFloat(), 0f, w.toFloat(), h.toFloat())
                canvas.drawBitmap(rightBmp, srcRect, dstRect, null)
            }

            // Shared rouletted perforation seam down x = halfW
            val seamX = halfW.toFloat()
            seamPaint.color = Ui.SURFACE_2
            canvas.drawLine(seamX, 0f, seamX, h.toFloat(), rulePaint)
            val holeR = Ui.dpf(context, 1.9f)
            val step = Ui.dpf(context, 9f)
            var y = step
            while (y < h - step * 0.5f) {
                canvas.drawCircle(seamX, y, holeR, seamPaint)
                y += step
            }
        }

        override fun performClick(): Boolean = super.performClick()

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                performClick()
                onTapStamp(if (event.x < width * 0.5f) leftSpec else rightSpec)
                return true
            }
            return event.actionMasked == MotionEvent.ACTION_DOWN
        }
    }

    /** Horizontal finger-drag page flipper with perspective rotationY and dynamic spine gutter shadow. */
    private class BookFlipHost(
        context: Context,
        private val canGoPrev: () -> Boolean,
        private val canGoNext: () -> Boolean,
        private val onTurn: (Int) -> Unit
    ) : FrameLayout(context) {

        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private val turnThreshold = Ui.dpf(context, 54f)
        private val gutterShadow = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.argb(185, 0, 0, 0), Color.TRANSPARENT)
            )
            alpha = 0.28f
            isClickable = false
            isFocusable = false
        }
        private var leaf: View? = null
        private var downX = 0f
        private var downY = 0f
        private var dragging = false

        init {
            clipChildren = false
            clipToPadding = false
            cameraDistance = 12000f * resources.displayMetrics.density
            addView(gutterShadow, LayoutParams(Ui.dp(context, 26), LayoutParams.MATCH_PARENT, Gravity.START))
        }

        fun setLeaf(view: View, animateDir: Int) {
            leaf?.let { removeView(it) }
            leaf = view
            view.cameraDistance = 12000f * resources.displayMetrics.density
            addView(view, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            view.post {
                view.pivotX = 0f
                view.pivotY = view.height * 0.5f
                if (animateDir != 0) {
                    view.rotationY = if (animateDir > 0) 14f else -14f
                    view.alpha = 0.35f
                    gutterShadow.alpha = 0.72f
                    view.animate()
                        .rotationY(0f)
                        .alpha(1f)
                        .setDuration(220L)
                        .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                        .withEndAction { gutterShadow.alpha = 0.28f }
                        .start()
                }
            }
        }

        fun animateTurnOut(dir: Int, onEnd: () -> Unit) {
            val v = leaf ?: run { onEnd(); return }
            v.animate().cancel()
            v.pivotX = 0f
            v.pivotY = v.height * 0.5f
            gutterShadow.animate().alpha(0.88f).setDuration(150L).start()
            v.animate()
                .rotationY(if (dir > 0) -28f else 20f)
                .translationX(if (dir > 0) -Ui.dpf(context, 14f) else Ui.dpf(context, 14f))
                .alpha(0.14f)
                .setDuration(165L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        v.animate().setListener(null)
                        onEnd()
                    }
                })
                .start()
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.3f) {
                        dragging = true
                        return true
                    }
                }
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val v = leaf ?: return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).coerceIn(-width * 0.7f, width * 0.7f)
                    val damped = when {
                        dx < 0 && !canGoNext() -> dx * 0.14f
                        dx > 0 && !canGoPrev() -> dx * 0.14f
                        else -> dx
                    }
                    val frac = (damped / width.coerceAtLeast(1)).coerceIn(-0.8f, 0.8f)
                    v.pivotX = 0f
                    v.pivotY = v.height * 0.5f
                    v.rotationY = frac * 28f
                    v.translationX = damped * 0.15f
                    gutterShadow.alpha = (0.28f + abs(frac) * 0.85f).coerceIn(0.28f, 0.92f)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = ev.rawX - downX
                    dragging = false
                    when {
                        dx < -turnThreshold && canGoNext() -> onTurn(1)
                        dx > turnThreshold && canGoPrev() -> onTurn(-1)
                        else -> {
                            v.animate().rotationY(0f).translationX(0f).setDuration(180L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                            gutterShadow.animate().alpha(0.28f).setDuration(180L).start()
                        }
                    }
                    return true
                }
            }
            return dragging
        }
    }

    private class CrestGlyphView(context: Context, private val tint: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
        override fun onDraw(canvas: Canvas) {
            val s = (minOf(width, height) / 108f)
            canvas.save()
            canvas.translate(width * 0.5f, height * 0.5f)
            canvas.scale(s, s)
            canvas.translate(-54f, -54.2f)
            canvas.drawPath(CrestPaths.LEFT, p)
            canvas.drawPath(CrestPaths.RIGHT, p)
            canvas.drawPath(CrestPaths.TORSO, p)
            canvas.drawCircle(54f, 42.8f, 5.6f, p)
            canvas.restore()
        }
    }

    private class ClothCoverDrawable(private val context: Context, private val summary: BookSummary) : android.graphics.drawable.Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private fun dp(v: Float): Float = Ui.dpf(context, v)

        override fun draw(canvas: Canvas) {
            val b = bounds
            val W = b.width().toFloat()
            val H = b.height().toFloat()
            val rightEdge = W - dp(9f)

            // Stacked paper edge block on right side
            val stack = RectF(rightEdge - dp(2f), dp(4f), W, H - dp(4f))
            fill.color = 0xFFDDD5C2.toInt()
            canvas.drawRoundRect(stack, dp(3f), dp(3f), fill)
            stroke.color = 0xFF9C9380.toInt()
            stroke.strokeWidth = dp(0.9f)
            var sx = rightEdge + dp(1.5f)
            while (sx < W - 1f) {
                canvas.drawLine(sx, stack.top, sx, stack.bottom, stroke)
                sx += dp(2f)
            }

            // Main linen front board
            val cover = RectF(0f, 0f, rightEdge, H)
            val rad = dp(12f)
            fill.color = summary.format.coverColor()
            canvas.drawRoundRect(cover, rad, rad, fill)

            // Subtle woven cloth texture
            stroke.strokeWidth = dp(0.7f)
            stroke.color = Color.argb(8, 255, 255, 255)
            var ly = dp(3f)
            while (ly < H - dp(2f)) {
                canvas.drawLine(dp(2f), ly, rightEdge - dp(2f), ly, stroke)
                ly += dp(3f)
            }

            // Spine shadow gradient & crease ridge
            fill.shader = LinearGradient(
                0f, 0f, dp(28f), 0f,
                intArrayOf(Color.argb(210, 0, 0, 0), Color.argb(22, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(0f, 0f, dp(28f), H), rad, rad, fill)
            fill.shader = null

            // Outer brass hairline border & corner guards
            stroke.color = Color.argb(66, 226, 190, 120)
            stroke.strokeWidth = dp(1.1f).coerceAtLeast(1f)
            canvas.drawRoundRect(RectF(0.5f, 0.5f, rightEdge - 0.5f, H - 0.5f), rad, rad, stroke)

            stroke.color = Color.argb(122, 226, 190, 120)
            stroke.strokeWidth = dp(2f).coerceAtLeast(2f)
            val cLen = dp(20f)
            canvas.drawLine(rightEdge - cLen, dp(7f), rightEdge - dp(7f), dp(7f), stroke)
            canvas.drawLine(rightEdge - dp(7f), dp(7f), rightEdge - dp(7f), cLen, stroke)
            canvas.drawLine(rightEdge - cLen, H - dp(7f), rightEdge - dp(7f), H - dp(7f), stroke)
            canvas.drawLine(rightEdge - dp(7f), H - dp(7f), rightEdge - dp(7f), H - cLen, stroke)

            // Four Notebook Seal dots along spine edge
            val dotR = dp(2.7f)
            val startY = H * 0.5f - dp(15f)
            for (i in 0 until 4) {
                val dy = startY + i * dp(10f)
                val lit = summary.notebookSealed.getOrElse(i) { false }
                fill.color = if (lit) 0xFFE2BE78.toInt() else Color.argb(90, 0, 0, 0)
                canvas.drawCircle(dp(10f), dy, dotR, fill)
                stroke.color = if (lit) 0xFFF4DE9A.toInt() else Color.argb(72, 242, 240, 230)
                stroke.strokeWidth = dp(0.8f).coerceAtLeast(1f)
                canvas.drawCircle(dp(10f), dy, dotR, stroke)
            }
        }

        override fun setAlpha(alpha: Int) { fill.alpha = alpha; stroke.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { fill.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private class InnerPaperDrawable(private val context: Context) : android.graphics.drawable.Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private fun dp(v: Float): Float = Ui.dpf(context, v)

        override fun draw(canvas: Canvas) {
            val W = bounds.width().toFloat()
            val H = bounds.height().toFloat()
            val rightEdge = W - dp(6f)

            // Paper stack depth on right edge
            fill.color = Ui.SURFACE_3
            canvas.drawRoundRect(RectF(dp(4f), dp(2f), W, H - dp(2f)), dp(10f), dp(10f), fill)

            // Main inner board
            val sheet = RectF(0f, 0f, rightEdge, H)
            fill.color = Ui.SURFACE
            canvas.drawRoundRect(sheet, dp(10f), dp(10f), fill)
            stroke.color = if (Ui.isLight) Ui.LINE_STRONG else Ui.LINE
            stroke.strokeWidth = dp(0.75f).coerceAtLeast(1f)
            canvas.drawRoundRect(sheet, dp(10f), dp(10f), stroke)

            // Subtle left gutter crease shadow
            fill.shader = LinearGradient(
                0f, 0f, dp(16f), 0f,
                intArrayOf(Color.argb(if (Ui.isLight) 36 else 135, 0, 0, 0), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, dp(16f), H, fill)
            fill.shader = null
        }

        override fun setAlpha(alpha: Int) { fill.alpha = alpha; stroke.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { fill.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }
}
