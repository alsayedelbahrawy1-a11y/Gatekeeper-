package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class StampSpecimenActivity : Activity() {

    private var activeFilter = 0 // 0=All, 1=G4-G5, 2=Imperforate, 3=Kept
    private var allSpecs: List<StampSpec> = emptyList()
    private var keptIds: Set<String> = emptySet()

    private lateinit var countTv: TextView
    private lateinit var cardsHost: LinearLayout
    private val filterChips = ArrayList<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        allSpecs = try { StampSpecs.recent(this, 48) } catch (_: Throwable) { emptyList() }
        val kept = HashSet<String>()
        val monthKeys = allSpecs.mapNotNull { sp ->
            val yr = sp.yearLabel.trim()
            val monIdx = BookShelfStore.MONTH_SHORT.indexOf(sp.dayMonthLabel.substringAfter(' ', "").trim())
            if (yr.length == 4 && monIdx in 1..12) "$yr-${monIdx.toString().padStart(2, '0')}" else null
        }.toSet()
        for (mk in monthKeys) kept.addAll(ArchiveStore.keptForMonth(this, mk))
        keptIds = kept

        val padH = Ui.dimenPx(this, R.dimen.archive_pad_h)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(padH, Ui.dp(this@StampSpecimenActivity, 14), padH, Ui.dp(this@StampSpecimenActivity, 26))
        }
        root.addView(buildTopRow())
        root.addView(buildFilterBar())
        cardsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(cardsHost)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            addView(root)
        }
        setContentView(scroll)
        Ui.applyStatusBarInset(scroll)
        renderCards()
    }

    private fun buildTopRow(): LinearLayout {
        countTv = Ui.singleLineEllipsize(TextView(this).apply {
            typeface = Ui.SANS; textSize = 11.5f; setTextColor(Ui.MUTED)
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@StampSpecimenActivity, 10))
            addView(Ui.circleIconButton(this@StampSpecimenActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(LinearLayout(this@StampSpecimenActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(this@StampSpecimenActivity, 12), 0, 0, 0)
                addView(Ui.singleLineEllipsize(TextView(this@StampSpecimenActivity).apply {
                    text = "Specimen Sheet"; typeface = Ui.SANS_MEDIUM; textSize = 16f; setTextColor(Ui.TEXT)
                }))
                addView(countTv)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun buildFilterBar(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@StampSpecimenActivity, 14))
        }
        val labels = listOf("All", "G4\u2013G5", "Imperforate", "Kept")
        filterChips.clear()
        labels.forEachIndexed { idx, lbl ->
            val tv = Ui.noBreak(TextView(this).apply {
                text = lbl; typeface = Ui.MONO; textSize = 10f
                setPadding(Ui.dp(this@StampSpecimenActivity, 12), Ui.dp(this@StampSpecimenActivity, 6), Ui.dp(this@StampSpecimenActivity, 12), Ui.dp(this@StampSpecimenActivity, 6))
                isClickable = true; isFocusable = true
                setOnClickListener {
                    if (activeFilter != idx) { IconAnim.tapBounce(this); activeFilter = idx; refreshChipStyles(); renderCards() }
                }
            })
            filterChips.add(tv)
            row.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (idx < labels.lastIndex) marginEnd = Ui.dp(this@StampSpecimenActivity, 7)
            })
        }
        refreshChipStyles()
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    private fun refreshChipStyles() {
        filterChips.forEachIndexed { idx, tv ->
            val active = activeFilter == idx
            tv.background = Ui.roundRect(if (active) Ui.CTA_BG else Ui.SURFACE, Ui.dpf(this, 99f), if (active) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(this, 1).coerceAtLeast(1))
            tv.setTextColor(if (active) Ui.CTA_FG else Ui.MUTED)
        }
    }

    private fun renderCards() {
        cardsHost.removeAllViews()
        val filtered = when (activeFilter) {
            1 -> allSpecs.filter { it.grade >= 4 }
            2 -> allSpecs.filter { it.isImperforate || (it.minutes >= 150 && it.passes.isEmpty()) }
            3 -> allSpecs.filter { it.sessionId in keptIds }
            else -> allSpecs
        }
        countTv.text = when {
            allSpecs.isEmpty() -> "No completed sessions"
            activeFilter == 0 -> "${filtered.size} completed sessions"
            else -> "${filtered.size} of ${allSpecs.size} shown"
        }
        if (filtered.isEmpty()) {
            cardsHost.addView(TextView(this).apply {
                text = if (activeFilter == 0) "No completed sessions yet." else "No specimens match this filter."
                typeface = Ui.SERIF; textSize = 14f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@StampSpecimenActivity, 36), 0, 0)
            })
            return
        }
        val padH = Ui.dimenPx(this, R.dimen.archive_pad_h)
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val usableW = Ui.usableWidthPx(this); val usableH = Ui.usableHeightPx(this)
        val gap = Ui.dimenPx(this, R.dimen.specimen_gap)
        val contentW = (usableW - padH * 2).coerceAtLeast(Ui.dp(this, 180))
        if (isLand) {
            val colW = ((contentW - gap) / 2).coerceAtLeast(Ui.dp(this, 140))
            val maxH = (usableH * 0.68f).toInt().coerceAtLeast(Ui.dp(this, 140))
            for (pair in filtered.chunked(2)) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { idx, spec ->
                    row.addView(buildStampCard(spec, colW, maxH), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx == 0 && pair.size > 1) marginEnd = gap
                    })
                }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                cardsHost.addView(row)
            }
        } else {
            val maxH = (usableH * 0.72f).toInt().coerceAtLeast(Ui.dp(this, 180))
            for (spec in filtered) cardsHost.addView(buildStampCard(spec, contentW, maxH))
        }
    }

    private fun buildStampCard(spec: StampSpec, widthPx: Int, maxHeightPx: Int): LinearLayout {
        val aspect = SessionStamp.aspect(spec.format)
        val rawH = (widthPx * aspect).toInt().coerceAtLeast(1)
        val heightPx = minOf(rawH, maxHeightPx)
        val renderW = if (rawH > maxHeightPx) (heightPx / aspect).toInt().coerceAtLeast(1) else widthPx
        val bmp = try { SessionStamp.bitmap(spec, renderW, heightPx) } catch (_: Throwable) { null }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@StampSpecimenActivity, 16))
            addView(ImageView(this@StampSpecimenActivity).apply {
                setImageBitmap(bmp); scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = spec.task
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx))
            addView(LinearLayout(this@StampSpecimenActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(Ui.dp(this@StampSpecimenActivity, 2), Ui.dp(this@StampSpecimenActivity, 6), Ui.dp(this@StampSpecimenActivity, 2), 0)
                addView(Ui.capsLabel(this@StampSpecimenActivity, StampSpecs.gradeLabel(spec.grade), Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@StampSpecimenActivity).apply {
                    text = StampSpecs.issueLabel(spec.issue); typeface = Ui.MONO; textSize = 9.5f; setTextColor(Ui.GOLD)
                }))
            })
        }
    }

    companion object { const val EXTRA_NONE = "extra_stamp_specimen_none" }
}
