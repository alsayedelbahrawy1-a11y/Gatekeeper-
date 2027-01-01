package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * ورقة العيّنات: آخر ١٢ جلسة مكتملة، كل واحدة مطبوعة كطابع.
 * دي شاشة عرض بس، مفيش أي مكافأة بتتصرف هنا ومفيش أي حاجة بتتسجل.
 */
class StampSpecimenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)

        val specs = try {
            StampSpecs.recent(this, 12)
        } catch (_: Throwable) {
            emptyList()
        }

        val padH = Ui.dimenPx(this@StampSpecimenActivity, R.dimen.archive_pad_h)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(padH, Ui.dp(this@StampSpecimenActivity, 14), padH, Ui.dp(this@StampSpecimenActivity, 26))
        }

        root.addView(buildTopRow(specs.size))

        if (specs.isEmpty()) {
            root.addView(TextView(this).apply {
                text = "No completed sessions yet."
                typeface = Ui.SERIF
                textSize = 14f
                setTextColor(Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@StampSpecimenActivity, 40), 0, 0)
            })
        }

        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val usableW = Ui.usableWidthPx(this)
        val usableH = Ui.usableHeightPx(this)
        val gap = Ui.dimenPx(this, R.dimen.specimen_gap)
        val contentW = (usableW - padH * 2).coerceAtLeast(Ui.dp(this, 180))
        if (isLand) {
            val colW = ((contentW - gap) / 2).coerceAtLeast(Ui.dp(this, 140))
            val maxH = (usableH * 0.68f).toInt().coerceAtLeast(Ui.dp(this, 140))
            for (pair in specs.chunked(2)) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { idx, spec ->
                    row.addView(buildStampCard(spec, colW, maxH), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx == 0 && pair.size > 1) marginEnd = gap
                    })
                }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                root.addView(row)
            }
        } else {
            val maxH = (usableH * 0.72f).toInt().coerceAtLeast(Ui.dp(this, 180))
            for (spec in specs) {
                root.addView(buildStampCard(spec, contentW, maxH))
            }
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            addView(root)
        }
        setContentView(scroll)
        Ui.applyStatusBarInset(scroll)
    }

    private fun buildTopRow(count: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@StampSpecimenActivity, 14))
            addView(Ui.circleIconButton(this@StampSpecimenActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(LinearLayout(this@StampSpecimenActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@StampSpecimenActivity, 12), 0, 0, 0)
                addView(Ui.singleLineEllipsize(TextView(this@StampSpecimenActivity).apply {
                    text = "Specimen Sheet"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 16f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(this@StampSpecimenActivity).apply {
                    text = if (count == 1) "1 completed session" else "$count completed sessions"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun buildStampCard(spec: StampSpec, widthPx: Int, maxHeightPx: Int): LinearLayout {
        val aspect = SessionStamp.aspect(spec.format)
        val rawH = (widthPx * aspect).toInt().coerceAtLeast(1)
        val heightPx = minOf(rawH, maxHeightPx)
        val renderW = if (rawH > maxHeightPx) (heightPx / aspect).toInt().coerceAtLeast(1) else widthPx
        val bmp = try {
            SessionStamp.bitmap(spec, renderW, heightPx)
        } catch (_: Throwable) {
            null
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@StampSpecimenActivity, 16))
            addView(ImageView(this@StampSpecimenActivity).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = spec.task
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx))
            addView(LinearLayout(this@StampSpecimenActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(Ui.dp(this@StampSpecimenActivity, 2), Ui.dp(this@StampSpecimenActivity, 6), Ui.dp(this@StampSpecimenActivity, 2), 0)
                addView(Ui.capsLabel(this@StampSpecimenActivity, StampSpecs.gradeLabel(spec.grade), Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@StampSpecimenActivity).apply {
                    text = StampSpecs.issueLabel(spec.issue)
                    typeface = Ui.MONO
                    textSize = 9f
                    setTextColor(Ui.GOLD)
                }))
            })
        }
    }

    companion object {
        const val EXTRA_NONE = "extra_stamp_specimen_none"
    }
}
