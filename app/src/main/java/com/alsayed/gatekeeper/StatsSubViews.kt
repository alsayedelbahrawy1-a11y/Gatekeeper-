package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * خريطة حرارية لآخر 90 يوم بنفس لغة DayGridView الهادية.
 */
class ActivityHeatmapView(
    context: Context,
    private val days: List<DayStats>,
    private val goalMinutes: Int,
    private val onSelectDay: ((DayStats) -> Unit)? = null
) : View(context) {

    private val cols = 15
    private var selectedIndex = days.lastIndex.coerceAtLeast(0)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var lastCell = 0f
    private var lastGap = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val todayStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1.2f)
        color = if (Ui.isLight) Ui.TEXT else Ui.CREAM
    }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val count = days.size.coerceAtLeast(1)
        val rows = (count + cols - 1) / cols
        val gap = Ui.dpf(context, 4f)
        val cell = if (w > 0) ((w - gap * (cols - 1)) / cols).coerceAtLeast(6f) else Ui.dpf(context, 12f)
        val h = (rows * cell + (rows - 1) * gap).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f || days.isEmpty()) return
        val gap = Ui.dpf(context, 4f)
        val cell = ((w - gap * (cols - 1)) / cols).coerceAtLeast(4f)
        lastCell = cell
        lastGap = gap
        val rad = cell * 0.24f
        val safeGoal = goalMinutes.coerceAtLeast(30).toFloat()

        for (i in days.indices) {
            val d = days[i]
            val r = i / cols
            val c = i % cols
            val left = c * (cell + gap)
            val top = r * (cell + gap)
            rect.set(left, top, left + cell, top + cell)

            val ratio = d.focusMinutes / safeGoal
            todayStroke.color = if (Ui.isLight) Ui.TEXT else Ui.CREAM
            paint.color = if (Ui.isLight) {
                when {
                    d.focusMinutes <= 0 -> Color.parseColor("#E3DEC9")
                    ratio < 0.25f -> Color.parseColor("#C7D8BC")
                    ratio < 0.55f -> Color.parseColor("#92B77E")
                    ratio < 0.90f -> Color.parseColor("#5E8A44")
                    else -> Color.parseColor("#3D632B")
                }
            } else {
                when {
                    d.focusMinutes <= 0 -> Color.parseColor("#242A21")
                    ratio < 0.25f -> Color.parseColor("#3E5035")
                    ratio < 0.55f -> Color.parseColor("#5F7C49")
                    ratio < 0.90f -> Ui.GREEN
                    else -> Ui.SAGE
                }
            }
            canvas.drawRoundRect(rect, rad, rad, paint)
            if (i == selectedIndex) {
                todayStroke.strokeWidth = Ui.dpf(context, 1.6f)
                canvas.drawRoundRect(rect, rad, rad, todayStroke)
            } else if (i == days.lastIndex) {
                todayStroke.strokeWidth = Ui.dpf(context, 0.9f)
                canvas.drawRoundRect(rect, rad, rad, todayStroke)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onSelectDay == null || days.isEmpty() || lastCell <= 0f) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                    moved = true
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    val step = lastCell + lastGap
                    val col = (event.x / step).toInt()
                    val row = (event.y / step).toInt()
                    val idx = row * cols + col
                    if (col in 0 until cols && row >= 0 && idx in days.indices) {
                        selectedIndex = idx
                        invalidate()
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        performClick()
                        onSelectDay.invoke(days[idx])
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}

object StatsSubViews {

    private fun newDetailScroll(ctx: Context): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(
                Ui.dp(ctx, 20),
                Ui.dp(ctx, 14),
                Ui.dp(ctx, 20),
                Ui.dp(ctx, 108)
            )
        }
        scroll.addView(body)
        return scroll to body
    }

    private fun cardLp(ctx: Context, bottomDp: Int = 14): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = Ui.dp(ctx, bottomDp) }
    }

    /** هيدر موحّد بسهم رجوع واضح فوق على الشمال. */
    private fun backHeader(ctx: Context, title: String, subtitle: String? = null, onBack: () -> Unit): LinearLayout {
        val arrowIcon = VectorIconView(ctx, IconKind.ARROW_RIGHT, Ui.TEXT, strokeDp = 2.0f).apply {
            rotation = 180f
        }
        val backBtn = android.widget.FrameLayout(ctx).apply {
            background = Ui.roundRect(
                Ui.SURFACE_2,
                Ui.dpf(ctx, 20f),
                Ui.LINE,
                Ui.dp(ctx, 1).coerceAtLeast(1)
            )
            isClickable = true
            isFocusable = true
            addView(arrowIcon, android.widget.FrameLayout.LayoutParams(Ui.dp(ctx, 17), Ui.dp(ctx, 17), Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onBack()
            }
        }

        val titleCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 12), 0, 0, 0)
            addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                text = title
                typeface = Ui.SERIF
                textSize = 25f
                setTextColor(Ui.TEXT)
            }))
            if (!subtitle.isNullOrBlank()) {
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = subtitle
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }))
            }
        }

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(ctx, 16))
            addView(backBtn, LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40)))
            addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun statTile(ctx: Context, value: String, label: String, color: Int): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 18)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 14), Ui.dp(ctx, 16), Ui.dp(ctx, 14))
            addView(Ui.noBreak(TextView(ctx).apply {
                text = value
                typeface = Ui.SERIF
                textSize = 26f
                setTextColor(color)
            }))
            addView(Ui.noBreak(TextView(ctx).apply {
                text = label
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(ctx, 4), 0, 0)
            }))
        }
    }

    private fun formatDateNice(dateStr: String): String {
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (dateStr == todayStr) return "Today"
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) ?: return dateStr
            SimpleDateFormat("EEE, MMM d", Locale.US).format(d)
        } catch (_: Throwable) {
            dateStr
        }
    }

    private fun formatTimeNice(ts: Long): String {
        return try {
            SimpleDateFormat("MMM d \u00B7 h:mm a", Locale.US).format(Date(ts))
        } catch (_: Throwable) {
            ""
        }
    }

    /** المستوى 2: شاشة Lifetime + خريطة 90 يوم + سجل المهام والجلسات اليومية + رابط Receipt لكل يوم. */
    fun buildLifetimeDetailView(
        ctx: Context,
        lifetime: LifetimeStats,
        gridDays: List<DayStats>,
        goalMinutes: Int,
        sessions: List<SessionEntry>,
        tasksByDate: List<Pair<String, List<TaskSummary>>>,
        onBack: () -> Unit,
        onOpenReceipt: (String) -> Unit = {}
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "Activity & History", "All-time progress & daily log", onBack))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, Ui.formatDuration(lifetime.totalFocusMinutes), "Total focus", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, "${lifetime.activeDays}", "Active days", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 10))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, lifetime.totalSessions.toString(), "Sessions logged", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, "${lifetime.bestStreak}d", "Best streak", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 14))

        // خريطة 90 يوم.
        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(ctx, 12))
                addView(Ui.capsLabel(ctx, "Last 90 Days", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(ctx).apply {
                    text = "Goal ${Ui.formatDuration(goalMinutes)}"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.DIM)
                }))
            })
            var selectedDay = gridDays.lastOrNull()
            val hmInfoTv = Ui.singleLineEllipsize(TextView(ctx).apply {
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.MUTED)
            })
            val hmReceiptBtn = Ui.noBreak(TextView(ctx).apply {
                text = "Receipt \u203A"
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                setTextColor(Ui.SAGE)
                background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(ctx, 99f), Ui.SAGE_BORDER, Ui.dp(ctx, 1).coerceAtLeast(1))
                setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 10), Ui.dp(ctx, 4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val d = selectedDay ?: return@setOnClickListener
                    IconAnim.tapBounce(this)
                    onOpenReceipt(d.date)
                }
            })
            fun bindSelectedDay(d: DayStats?) {
                selectedDay = d
                val hasData = d != null && (d.focusMinutes > 0 || d.passMinutes > 0 || d.blocks > 0 || d.passes > 0)
                if (d == null) {
                    hmInfoTv.text = "No days recorded yet."
                    hmReceiptBtn.visibility = View.GONE
                } else if (!hasData) {
                    hmInfoTv.text = "${formatDateNice(d.date)} \u00B7 no sessions"
                    hmReceiptBtn.visibility = View.GONE
                } else {
                    hmInfoTv.text = "${formatDateNice(d.date)} \u00B7 ${Ui.formatDuration(d.focusMinutes)} \u00B7 ${d.blocks} held \u00B7 ${Ui.formatDuration(d.passMinutes)} allowed"
                    hmReceiptBtn.visibility = View.VISIBLE
                }
            }
            bindSelectedDay(selectedDay)
            addView(ActivityHeatmapView(ctx, gridDays, goalMinutes) { day -> bindSelectedDay(day) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 12f))
                setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 10), Ui.dp(ctx, 8))
                addView(hmInfoTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 8) })
                addView(hmReceiptBtn)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 10)
            })
        }, cardLp(ctx, 14))

        // سجل المهام والجلسات مجمّع حسب اليوم.
        val sessionsByDate = sessions.groupBy { it.date }
        val allDates = (tasksByDate.map { it.first } + sessionsByDate.keys)
            .distinct()
            .sortedDescending()
            .take(60)

        val logCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(Ui.capsLabel(ctx, "Tasks & Sessions", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            })
        }

        if (allDates.isEmpty()) {
            logCard.addView(TextView(ctx).apply {
                text = "No completed or partial sessions logged yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8))
            })
        } else {
            val taskMap = tasksByDate.toMap()
            allDates.forEachIndexed { dateIdx, date ->
                if (dateIdx > 0) logCard.addView(Ui.divider(ctx, 12))
                logCard.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(ctx, 2), 0, Ui.dp(ctx, 6))
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = formatDateNice(date)
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12.5f
                        setTextColor(Ui.SAGE)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = "Receipt"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11f
                        setTextColor(Ui.MUTED)
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 99f), Ui.LINE, Ui.dp(ctx, 1).coerceAtLeast(1))
                        setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 3), Ui.dp(ctx, 10), Ui.dp(ctx, 3))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            IconAnim.tapBounce(this)
                            onOpenReceipt(date)
                        }
                    }))
                })

                val dayTasks = taskMap[date].orEmpty()
                for (t in dayTasks) {
                    val blocksLbl = if (t.sessionCount == 1) "1 block" else "${t.sessionCount} blocks"
                    val partialLbl = if (t.partialCount > 0) " \u00B7 Partial" else ""
                    logCard.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 5), 0, Ui.dp(ctx, 5))
                        addView(LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(TextView(ctx).apply {
                                text = t.task
                                typeface = Ui.SANS_MEDIUM
                                textSize = 13.5f
                                setTextColor(Ui.TEXT)
                                Ui.applySmartDirection(this, t.task)
                            })
                            addView(Ui.noBreak(TextView(ctx).apply {
                                text = "${Ui.formatDuration(t.totalMinutes)} \u00B7 $blocksLbl$partialLbl"
                                typeface = Ui.SANS
                                textSize = 11.5f
                                setTextColor(Ui.MUTED)
                            }))
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = Ui.dp(ctx, 8)
                        })
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = if (t.done) "Done \u2713" else "In progress"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11f
                            setTextColor(if (t.done) Ui.GREEN else Ui.MUTED)
                            background = Ui.roundRect(
                                if (t.done) (if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719")) else Ui.SURFACE_2,
                                Ui.dpf(ctx, 99f),
                                if (t.done) (if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2C3F28")) else Ui.LINE,
                                Ui.dp(ctx, 1).coerceAtLeast(1)
                            )
                            setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 4), Ui.dp(ctx, 9), Ui.dp(ctx, 4))
                        }))
                    })
                }

                // الجلسات اللي من غير تاسك مسمّى.
                val untitled = sessionsByDate[date].orEmpty().filter { it.task.isBlank() }
                for (s in untitled) {
                    val label = if (s.partial) "Focus session \u00B7 Partial" else "Focus session"
                    logCard.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = label
                            typeface = Ui.SANS
                            textSize = 13f
                            setTextColor(Ui.MUTED)
                        }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = Ui.formatDuration(s.minutes)
                            typeface = Ui.SANS_MEDIUM
                            textSize = 12f
                            setTextColor(Ui.TEXT)
                        }))
                    })
                }
            }
        }
        body.addView(logCard, cardLp(ctx, 12))
        return scroll
    }

    /** المستوى 2: قايمة كل التطبيقات بأرقامها المختصرة. */
    fun buildAllAppsDetailView(
        ctx: Context,
        apps: List<AppSummary>,
        iconProvider: (String) -> Drawable?,
        onBack: () -> Unit,
        onOpenApp: (AppSummary) -> Unit,
        is30dWindow: Boolean = false,
        onToggleWindow: (() -> Unit)? = null
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "All Apps", "${apps.size} tracked apps", onBack))
        if (onToggleWindow != null) {
            val segWrap = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(ctx, 99f), Ui.LINE, Ui.dp(ctx, 1).coerceAtLeast(1))
                setPadding(Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3))
            }
            fun winPill(lbl: String, active: Boolean): TextView = Ui.noBreak(TextView(ctx).apply {
                text = lbl
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(ctx, 99f)) else null
                setPadding(Ui.dp(ctx, 13), Ui.dp(ctx, 5), Ui.dp(ctx, 13), Ui.dp(ctx, 5))
                isClickable = !active
                if (!active) setOnClickListener { onToggleWindow?.invoke() }
            })
            segWrap.addView(winPill("Last 30d", is30dWindow))
            segWrap.addView(winPill("All time", !is30dWindow))
            body.addView(
                LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; addView(segWrap) },
                cardLp(ctx, 12)
            )
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 8), Ui.dp(ctx, 16), Ui.dp(ctx, 8))
        }

        if (apps.isEmpty()) {
            card.addView(TextView(ctx).apply {
                text = "No blocked opens or check-ins recorded yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(ctx, 22), 0, Ui.dp(ctx, 22))
            })
        } else {
            apps.forEachIndexed { idx, app ->
                if (idx > 0) card.addView(Ui.divider(ctx, 2))
                card.addView(appSummaryRow(ctx, app, iconProvider(app.pkg)) { onOpenApp(app) })
            }
        }

        body.addView(card, cardLp(ctx, 12))
        return scroll
    }

    fun appSummaryRow(
        ctx: Context,
        app: AppSummary,
        icon: Drawable?,
        maxHeldRatio: Float = -1f,
        onClick: () -> Unit
    ): LinearLayout {
        // الحجب والرفض مش حاجتين منفصلتين نجمعهما؛ كل محاولة بتتحسب مرة واحدة.
        val heldCount = maxOf(app.blocks, app.denials)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 10))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
            addView(ImageView(ctx).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(ctx, 34), Ui.dp(ctx, 34)).apply {
                marginEnd = Ui.dp(ctx, 12)
            })
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = app.appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = "$heldCount held \u00B7 ${app.passes} passes (${Ui.formatDuration(app.passMinutes)})"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }))
                if (maxHeldRatio >= 0f) {
                    val ratio = maxHeldRatio.coerceIn(0f, 1f)
                    val track = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 2f))
                        clipToOutline = true
                        if (ratio > 0f) {
                            addView(
                                View(ctx).apply {
                                    setBackgroundColor(Color.argb(185, Color.red(Ui.RED), Color.green(Ui.RED), Color.blue(Ui.RED)))
                                },
                                LinearLayout.LayoutParams(0, Ui.dp(ctx, 3), ratio)
                            )
                        }
                        if (ratio < 1f) {
                            addView(
                                View(ctx),
                                LinearLayout.LayoutParams(0, Ui.dp(ctx, 3), 1f - ratio)
                            )
                        }
                    }
                    addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 3)).apply {
                        topMargin = Ui.dp(ctx, 5)
                    })
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(ctx, 8)
            })
            addView(
                VectorIconView(ctx, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 2.0f),
                LinearLayout.LayoutParams(Ui.dp(ctx, 15), Ui.dp(ctx, 15))
            )
        }
    }

    /** المستوى 3: شاشة التطبيق الواحد بكل أرقامه وملخّص الختم وسجل الأعذار والردود كاملًا. */
    fun buildSingleAppDetailView(
        ctx: Context,
        appLabel: String,
        icon: Drawable?,
        summary: AppSummary?,
        checkIns: List<CheckInEntry>,
        onBack: () -> Unit,
        onStampOutcome: ((CheckInEntry, String) -> Unit)? = null
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, appLabel, null, onBack))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 20)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 14), Ui.dp(ctx, 16), Ui.dp(ctx, 14))
            addView(ImageView(ctx).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42)).apply {
                marginEnd = Ui.dp(ctx, 14)
            })
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 15.5f
                    setTextColor(Ui.TEXT)
                }))
                val em = summary?.emergencyCount ?: 0
                addView(TextView(ctx).apply {
                    text = if (em > 0) "Emergency unlocks used: $em" else "Tracked on-device"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(if (em > 0) Ui.AMBER else Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, cardLp(ctx, 12))

        val blocks = summary?.blocks ?: 0
        val denials = summary?.denials ?: 0
        val passes = summary?.passes ?: 0
        val passMin = summary?.passMinutes ?: 0

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, blocks.toString(), "Blocked opens", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, denials.toString(), "Refusals", Ui.RED),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 10))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, passes.toString(), "Passes granted", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, Ui.formatDuration(passMin), "Time allowed", Ui.ALLOW),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 12))

        // ملخص Follow-through هادي بأعداد فعلية (من غير رقم/سكور عشان ميبقاش جيم).
        val stamped = checkIns.filter { it.decision == "YES" && !it.emergency && it.outcome.isNotBlank() }
        if (stamped.isNotEmpty()) {
            val doneCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_DONE }
            val cutoffCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_CUTOFF }
            val driftedCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_DRIFTED }
            body.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(ctx, Ui.SURFACE, 20)
                setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 14), Ui.dp(ctx, 18), Ui.dp(ctx, 14))
                addView(Ui.capsLabel(ctx, "Follow-Through", Ui.MUTED))
                addView(TextView(ctx).apply {
                    text = "$doneCnt Done \u00B7 $cutoffCnt Cutoff \u00B7 $driftedCnt Drifted"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 10))
                })
                val bar = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21"), Ui.dpf(ctx, 4f))
                    clipToOutline = true
                }
                if (doneCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.GREEN) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), doneCnt.toFloat()))
                }
                if (cutoffCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.AMBER) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), cutoffCnt.toFloat()))
                }
                if (driftedCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.ALLOW) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), driftedCnt.toFloat()))
                }
                addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 7)))
            }, cardLp(ctx, 14))
        }

        val logCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(Ui.capsLabel(ctx, "Check-In Log (${checkIns.size})", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            })
        }
        val logRowsHolder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val initialCap = 40
        var expandedAll = false
        val showAllBtn = Ui.noBreak(TextView(ctx).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 99f), Ui.LINE_STRONG, Ui.dp(ctx, 1).coerceAtLeast(1))
            setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 8), Ui.dp(ctx, 14), Ui.dp(ctx, 8))
            isClickable = true
            isFocusable = true
        })

        if (checkIns.isEmpty()) {
            logCard.addView(TextView(ctx).apply {
                text = "No reasons submitted for this app yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8))
            })
        } else {
            fun renderLogRows() {
                logRowsHolder.removeAllViews()
                val slice = if (expandedAll || checkIns.size <= initialCap) checkIns else checkIns.take(initialCap)
                slice.forEachIndexed { idx, entry ->
                if (idx > 0) logRowsHolder.addView(Ui.divider(ctx, 12))
                val isYes = entry.decision == "YES"
                val badgeText = when {
                    entry.emergency -> "Emergency \u00B7 ${entry.minutes}m"
                    isYes -> "Allowed \u00B7 ${entry.minutes}m"
                    else -> "Held"
                }
                val badgeColor = when {
                    entry.emergency -> Ui.AMBER
                    isYes -> Ui.GREEN
                    else -> Ui.RED
                }
                val badgeBg = when {
                    entry.emergency -> if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14")
                    isYes -> if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719")
                    else -> Ui.ERROR_BG
                }

                logRowsHolder.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = formatTimeNice(entry.timestamp)
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.DIM)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    if (isYes && !entry.emergency && entry.outcome.isNotBlank()) {
                        val (oTxt, oColor, oBg) = when (entry.outcome) {
                            HistoryStore.OUTCOME_DONE -> Triple("Done \u2713", Ui.GREEN, if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719"))
                            HistoryStore.OUTCOME_CUTOFF -> Triple("Cutoff", Ui.AMBER, if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14"))
                            else -> Triple("Drifted", Ui.ALLOW, if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14"))
                        }
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = oTxt
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10.5f
                            setTextColor(oColor)
                            background = Ui.roundRect(oBg, Ui.dpf(ctx, 99f))
                            setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 3), Ui.dp(ctx, 8), Ui.dp(ctx, 3))
                        }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            marginEnd = Ui.dp(ctx, 6)
                        })
                    }
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = badgeText
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11f
                        setTextColor(badgeColor)
                        background = Ui.roundRect(badgeBg, Ui.dpf(ctx, 99f))
                        setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 3), Ui.dp(ctx, 9), Ui.dp(ctx, 3))
                    }))
                })

                if (entry.reason.isNotBlank()) {
                    logRowsHolder.addView(TextView(ctx).apply {
                        text = entry.reason
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                        setPadding(0, Ui.dp(ctx, 7), 0, 0)
                        Ui.applySmartDirection(this, entry.reason)
                    })
                }
                if (entry.reply.isNotBlank()) {
                    logRowsHolder.addView(TextView(ctx).apply {
                        text = entry.reply
                        typeface = Ui.SANS
                        textSize = 12.5f
                        setTextColor(Ui.MUTED)
                        setLineSpacing(Ui.dpf(ctx, 2f), 1.15f)
                        setPadding(0, Ui.dp(ctx, 4), 0, 0)
                        Ui.applySmartDirection(this, entry.reply)
                    })
                }
                val ageMs = System.currentTimeMillis() - entry.timestamp
                if (isYes && !entry.emergency && entry.outcome.isBlank() &&
                    ageMs in 0L..(48L * 60L * 60L * 1000L) && onStampOutcome != null
                ) {
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, Ui.dp(ctx, 8), 0, 0)
                    }
                    val choices = listOf(
                        Triple("Done", HistoryStore.OUTCOME_DONE, Ui.GREEN),
                        Triple("Cutoff", HistoryStore.OUTCOME_CUTOFF, Ui.AMBER),
                        Triple("Drifted", HistoryStore.OUTCOME_DRIFTED, Ui.ALLOW)
                    )
                    choices.forEachIndexed { cIdx, (lbl, code, col) ->
                        val pill = Ui.noBreak(TextView(ctx).apply {
                            text = lbl
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10.5f
                            setTextColor(col)
                            background = Ui.rippleRect(ctx, Ui.SURFACE_2, 99f, Ui.LINE_STRONG, Ui.dp(ctx, 1).coerceAtLeast(1))
                            setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 4), Ui.dp(ctx, 11), Ui.dp(ctx, 4))
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                IconAnim.tapBounce(this)
                                onStampOutcome?.invoke(entry, code)
                            }
                        })
                        row.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            if (cIdx < choices.lastIndex) marginEnd = Ui.dp(ctx, 6)
                        })
                    }
                    logRowsHolder.addView(row)
                }
                }
                if (checkIns.size > initialCap) {
                    showAllBtn.visibility = View.VISIBLE
                    showAllBtn.text = if (expandedAll) "Show recent $initialCap" else "Show all ${checkIns.size} entries"
                } else {
                    showAllBtn.visibility = View.GONE
                }
            }
            showAllBtn.setOnClickListener {
                IconAnim.tapBounce(showAllBtn)
                expandedAll = !expandedAll
                renderLogRows()
            }
            logCard.addView(logRowsHolder)
            logCard.addView(showAllBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12)
            })
            renderLogRows()
        }
        body.addView(logCard, cardLp(ctx, 12))
        return scroll
    }
}
