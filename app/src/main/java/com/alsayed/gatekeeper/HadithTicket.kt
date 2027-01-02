package com.alsayed.gatekeeper

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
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
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object HadithTicket {

    private data class TicketPalette(
        val desk: Int,
        val paper: Int,
        val border: Int,
        val ink: Int,
        val muted: Int,
        val dash: Int,
        val div: Int,
        val foot: Int,
        val goldTop: Int,
        val goldMid: Int,
        val goldBot: Int
    )

    private fun paletteFor(darkTicket: Boolean): TicketPalette = if (darkTicket) {
        TicketPalette(
            desk = Color.parseColor("#E2DDD0"),
            paper = Color.parseColor("#191D16"),
            border = Color.argb(38, 242, 241, 232),
            ink = Color.parseColor("#F3EFE2"),
            muted = Color.parseColor("#A9AFA2"),
            dash = Color.parseColor("#4D5347"),
            div = Color.parseColor("#353B30"),
            foot = Color.parseColor("#7E8577"),
            goldTop = Color.parseColor("#F0D587"),
            goldMid = Color.parseColor("#C99D3E"),
            goldBot = Color.parseColor("#966E1E")
        )
    } else {
        TicketPalette(
            desk = Color.parseColor("#0B0D0A"),
            paper = Color.parseColor("#F3EFE2"),
            border = Color.parseColor("#D9D2BE"),
            ink = Color.parseColor("#16180F"),
            muted = Color.parseColor("#6E6856"),
            dash = Color.parseColor("#C2BAA4"),
            div = Color.parseColor("#D9D2BE"),
            foot = Color.parseColor("#847D6A"),
            goldTop = Color.parseColor("#C89B3C"),
            goldMid = Color.parseColor("#9B7220"),
            goldBot = Color.parseColor("#6E4E10")
        )
    }

    private fun drawGoldShield(canvas: Canvas, cx: Float, cy: Float, sizePx: Float, pal: TicketPalette) {
        val left = ShieldPaths.createLeftBlade()
        val right = ShieldPaths.createRightBlade()
        val torso = ShieldPaths.createTorso()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                50f, 15.5f, 50f, 77.5f,
                intArrayOf(pal.goldTop, pal.goldMid, pal.goldBot),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val s = sizePx / 100f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(s, s)
        canvas.translate(-50f, -46f)
        canvas.drawPath(left, fillPaint)
        canvas.drawPath(right, fillPaint)
        canvas.drawPath(torso, fillPaint)
        canvas.drawCircle(50f, 32.0f, 7.0f, fillPaint)
        canvas.restore()
    }

    private fun buildCenteredArabicLayout(text: String, widthPx: Int, paint: TextPaint, lineMult: Float): StaticLayout {
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setIncludePad(false)
            .setLineSpacing(2f, lineMult)
            .build()
    }

    private fun translateCollectionAr(raw: String): String {
        val t = raw.trim()
        if (t.isBlank()) return ""
        if (Ui.containsArabic(t)) return t
        val l = t.lowercase(Locale.US)
        return when {
            l.contains("bukhari") && l.contains("muslim") -> "متفق عليه"
            l.contains("adab") && l.contains("mufrad") -> "الأدب المفرد"
            l.contains("bukhari") -> "صحيح البخاري"
            l.contains("muslim") -> "صحيح مسلم"
            l.contains("tirmidhi") -> "سنن الترمذي"
            l.contains("abi dawud") || l.contains("abu dawud") -> "سنن أبي داود"
            l.contains("nasa") -> "سنن النسائي"
            l.contains("majah") -> "سنن ابن ماجه"
            l.contains("riyad") -> "رياض الصالحين"
            l.contains("nawawi") -> "الأربعون النووية"
            l.contains("muwatta") || l.contains("malik") -> "موطأ مالك"
            l.contains("ahmad") -> "مسند أحمد"
            else -> ""
        }
    }

    private fun translateGradeAr(raw: String): String {
        val t = raw.trim()
        if (t.isBlank()) return ""
        if (Ui.containsArabic(t)) return t
        val l = t.lowercase(Locale.US)
        return when {
            l.contains("agreed") || l.contains("muttafaq") -> "متفق عليه"
            l.contains("hasan") && l.contains("sahih") -> "حسن صحيح"
            l.contains("sahih") -> "صحيح"
            l.contains("hasan") -> "حسن"
            l.contains("da'if") || l.contains("daif") || l.contains("weak") -> "ضعيف"
            else -> ""
        }
    }

    private fun translateBookAr(raw: String): String {
        val t = raw.trim()
        if (t.isBlank()) return ""
        if (Ui.containsArabic(t)) return t
        val l = t.lowercase(Locale.US)
        return when {
            l.contains("riqaq") || l.contains("heart-melting") || l.contains("softening") -> "كتاب الرقاق"
            l.contains("knowledge") || l.contains("ilm") -> "كتاب العلم"
            l.contains("faith") || l.contains("iman") -> "كتاب الإيمان"
            l.contains("prayer") || l.contains("salat") -> "كتاب الصلاة"
            l.contains("fasting") || l.contains("sawm") -> "كتاب الصيام"
            l.contains("charity") || l.contains("zakat") -> "كتاب الزكاة"
            l.contains("manner") || l.contains("adab") -> "كتاب الأدب"
            l.contains("supplication") || l.contains("invocation") || l.contains("du'a") || l.contains("dua") -> "كتاب الدعوات"
            l.contains("remembrance") || l.contains("dhikr") -> "كتاب الذكر والدعاء"
            l.contains("virtue") || l.contains("fada'il") -> "كتاب الفضائل"
            l.contains("zuhd") || l.contains("ascetic") -> "كتاب الزهد"
            l.contains("patience") || l.contains("sabr") -> "كتاب الصبر"
            l.contains("repentance") || l.contains("tawbah") -> "كتاب التوبة"
            l.contains("purification") || l.contains("taharah") -> "كتاب الطهارة"
            l.contains("quran") -> "كتاب فضائل القرآن"
            l.contains("revelation") -> "كتاب بدء الوحي"
            l.contains("business") || l.contains("sales") -> "كتاب البيوع"
            l.contains("oath") || l.contains("vow") -> "كتاب الأيمان والنذور"
            l.contains("medicine") || l.contains("tib") -> "كتاب الطب"
            l.contains("dream") -> "كتاب التعبير"
            l.contains("paradise") || l.contains("jannah") -> "كتاب صفة الجنة"
            l.contains("trial") || l.contains("fitan") -> "كتاب الفتن"
            else -> ""
        }
    }

    private const val PREVIEW_SCALE = 3.5f
    private const val EXPORT_SCALE = 5.0f
    private const val MAX_PREVIEW_HEIGHT_PX = 4096
    private const val MAX_EXPORT_HEIGHT_PX = 10000

    fun renderBitmap(
        context: Context,
        entry: Hadith.HadithEntry,
        darkTicket: Boolean = Ui.isLight,
        forExport: Boolean = false
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteFor(darkTicket)
        val logW = 360f
        val maxH = if (forExport) MAX_EXPORT_HEIGHT_PX else MAX_PREVIEW_HEIGHT_PX
        val quoteText = if (entry.arabic.isNotBlank()) {
            "\u00AB${entry.arabic.trim()}\u00BB"
        } else {
            entry.display.trim()
        }
        val narratorStr = if (entry.narrator.isNotBlank()) "عن ${entry.narrator.trim()}" else ""
        val sourceParts = ArrayList<String>(4)
        val baseCol = if (entry.attribution.isNotBlank()) {
            entry.attribution.trim()
        } else {
            translateCollectionAr(entry.collection)
        }
        if (baseCol.isNotBlank()) {
            val num = entry.number.trim()
            sourceParts.add(if (num.isNotBlank()) "$baseCol ($num)" else baseCol)
        }
        val bookAr = translateBookAr(entry.book)
        if (bookAr.isNotBlank() && !baseCol.contains(bookAr)) sourceParts.add(bookAr)
        val gradeAr = translateGradeAr(entry.grade)
        if (gradeAr.isNotBlank() && !baseCol.contains(gradeAr)) sourceParts.add(gradeAr)
        val sourceStr = sourceParts.joinToString(" \u00B7 ")

        var scale = if (forExport) EXPORT_SCALE else PREVIEW_SCALE
        var px = 0f
        var py = 0f
        var pw = 0f
        var contentLeft = 0f
        var contentRight = 0f
        var quoteLayout: StaticLayout? = null
        var narratorLayout: StaticLayout? = null
        var sourceLayout: StaticLayout? = null
        var notchY = 0f
        var paperBottom = 0f
        var totalW = 1
        var totalH = 1

        for (attempt in 0 until 4) {
            px = 14f * scale
            py = 14f * scale
            pw = (logW - 28f) * scale
            val innerPad = 20f * scale
            contentLeft = px + innerPad
            contentRight = px + pw - innerPad
            val contentW = (contentRight - contentLeft).roundToInt()

            val hadithPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                color = pal.ink
                textSize = (if (quoteText.length > 180) 17.5f else 21f) * scale
                typeface = Ui.ARABIC_SERIF
            }
            quoteLayout = buildCenteredArabicLayout(quoteText, contentW, hadithPaint, 1.38f)

            val narratorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                color = pal.ink
                textSize = 13.5f * scale
                typeface = Ui.ARABIC_SERIF
            }
            val sourcePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                color = pal.muted
                textSize = 11f * scale
                typeface = Ui.ARABIC_SERIF
            }
            narratorLayout = if (narratorStr.isNotEmpty()) buildCenteredArabicLayout(narratorStr, contentW, narratorPaint, 1.25f) else null
            sourceLayout = if (sourceStr.isNotEmpty()) buildCenteredArabicLayout(sourceStr, contentW, sourcePaint, 1.25f) else null

            val headerH = 122f * scale
            notchY = py + headerH + quoteLayout.height + 24f * scale
            val stubMetaH = (narratorLayout?.height ?: 0) + (sourceLayout?.height ?: 0) + 22f * scale
            val stubH = stubMetaH + 64f * scale
            paperBottom = notchY + stubH
            val bottomMargin = 16f * scale

            totalW = (logW * scale).roundToInt().coerceAtLeast(1)
            totalH = (paperBottom + bottomMargin).roundToInt().coerceAtLeast(1)
            if (totalH <= maxH || scale <= 0.75f) break
            scale = (scale * (maxH * 0.96f) / totalH.toFloat()).coerceAtLeast(0.75f)
        }
        totalH = totalH.coerceAtMost(maxH)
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
            strokeWidth = 1.0f * scale
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        drawGoldShield(canvas, totalW * 0.5f, py + 32f * scale, 46f * scale, pal)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.div
            strokeWidth = 1f * scale
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.dash
            strokeWidth = 1.35f * scale
            pathEffect = DashPathEffect(floatArrayOf(4.5f * scale, 4f * scale), 0f)
        }

        var y = py + 66f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.ink
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 18.5f * scale
        textPaint.letterSpacing = 0.14f
        canvas.drawText("AWARENESS", totalW * 0.5f, y, textPaint)

        y += 15f * scale
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 9.0f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        canvas.drawText("DAILY REMINDER", totalW * 0.5f, y, textPaint)
        textPaint.letterSpacing = 0f

        y += 13f * scale
        canvas.drawLine(contentLeft, y, contentRight, y, divPaint)

        y += 19f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Ui.ARABIC_SERIF
        textPaint.textSize = 14f * scale
        textPaint.color = pal.muted
        canvas.drawText("قال النبي \uFDFA", totalW * 0.5f, y, textPaint)

        y += 10f * scale
        canvas.save()
        canvas.translate(contentLeft, y)
        quoteLayout?.draw(canvas)
        canvas.restore()

        canvas.drawLine(px + notchR + 6f * scale, notchY, px + pw - notchR - 6f * scale, notchY, dashPaint)

        var sy = notchY + 20f * scale
        if (narratorLayout != null) {
            canvas.save()
            canvas.translate(contentLeft, sy)
            narratorLayout.draw(canvas)
            canvas.restore()
            sy += narratorLayout.height + 5f * scale
        }
        if (sourceLayout != null) {
            canvas.save()
            canvas.translate(contentLeft, sy)
            sourceLayout.draw(canvas)
            canvas.restore()
        }

        val footY = paperBottom - 26f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Ui.MONO
        textPaint.textSize = 8.8f * scale
        textPaint.color = pal.foot
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, footY, textPaint)
        canvas.drawText("AWARENESS " + Ui.appVersionName(context), contentLeft, footY + 12f * scale, textPaint)

        val stampLabel = "REFLECT"
        textPaint.typeface = Typeface.create(Ui.MONO, Typeface.BOLD)
        textPaint.textSize = 9.8f * scale
        textPaint.letterSpacing = 0.11f
        val boxW = maxOf(84f * scale, textPaint.measureText(stampLabel) + 22f * scale)
        val boxH = 25f * scale
        val rad = Math.toRadians(6.0)
        val rotHalfW = (boxW * 0.5f * cos(rad) + boxH * 0.5f * sin(rad)).toFloat()
        val stampCx = contentRight - rotHalfW - 2f * scale
        val stampCy = footY + 4f * scale
        val fm = textPaint.fontMetrics
        val baseline = -(fm.descent + fm.ascent) * 0.5f

        canvas.save()
        canvas.translate(stampCx, stampCy)
        canvas.rotate(-6f)
        val stampStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.goldMid
            style = Paint.Style.STROKE
            strokeWidth = 1.9f * scale
        }
        canvas.drawRoundRect(RectF(-boxW * 0.5f, -boxH * 0.5f, boxW * 0.5f, boxH * 0.5f), 4f * scale, 4f * scale, stampStroke)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.goldMid
        canvas.drawText(stampLabel, 0f, baseline, textPaint)
        textPaint.letterSpacing = 0f
        canvas.restore()

        return bmp
    }

    fun savePngToUri(
        context: Context,
        uri: Uri,
        entry: Hadith.HadithEntry,
        darkTicket: Boolean = Ui.isLight
    ): Result<Unit> = TicketShare.savePngToUri(context, uri, "Could not save hadith card.") {
        renderBitmap(context, entry, darkTicket, forExport = true)
    }

    fun shareCard(
        activity: Activity,
        entry: Hadith.HadithEntry,
        darkTicket: Boolean = Ui.isLight
    ) {
        TicketShare.sharePng(
            activity = activity,
            fileName = "awareness-hadith-${entry.id}.png",
            clipLabel = "Awareness Hadith Card",
            chooserTitle = "Share Hadith Card",
            errorFallback = "Could not share card"
        ) { appCtx ->
            renderBitmap(appCtx, entry, darkTicket, forExport = true)
        }
    }

    fun showReadingDialog(
        activity: Activity,
        entry: Hadith.HadithEntry,
        onRequestSave: (Hadith.HadithEntry, Boolean) -> Unit
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val appCtx = activity.applicationContext
        var darkTicket = Ui.isLight
        var activeEntry = entry
        var showingSavedList = false
        var shownBitmap: Bitmap? = null
        var renderToken = 0

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(activity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(activity, 18), Ui.dp(activity, 16), Ui.dp(activity, 18), Ui.dp(activity, 16))
        }

        val favBtn = TextView(activity).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6), Ui.dp(activity, 12), Ui.dp(activity, 6))
            isClickable = true
            isFocusable = true
        }
        Ui.noBreak(favBtn)

        fun refreshFavStyle(saved: Boolean) {
            favBtn.text = if (saved) "\u2605 Saved" else "\u2606 Save"
            favBtn.setTextColor(if (saved) Ui.CTA_FG else Ui.TEXT)
            favBtn.background = Ui.roundRect(
                if (saved) Ui.CTA_BG else Ui.SURFACE_2,
                Ui.dpf(activity, 99f),
                if (saved) Ui.CTA_BG else Ui.LINE_STRONG,
                Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
            )
        }
        refreshFavStyle(Prefs.isFavoriteHadith(activity, activeEntry.id))
        val modeRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(activity).apply {
            text = "Daily Hadith"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
        }
        Ui.singleLineEllipsize(titleTv)
        val previewImg = ImageView(activity).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val scroller = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            background = Ui.roundRect(
                paletteFor(darkTicket).desk,
                Ui.dpf(activity, 16f),
                Ui.LINE,
                Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
            )
            setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (Ui.usableHeightPx(activity) * 0.56f).roundToInt()
            ).apply {
                topMargin = Ui.dp(activity, 12)
            }
        }
        scroller.addView(previewImg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        fun rerender() {
            val token = ++renderToken
            val dk = darkTicket
            scroller.background = Ui.roundRect(
                paletteFor(dk).desk,
                Ui.dpf(activity, 16f),
                Ui.LINE,
                Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
            )
            Thread {
                val bmp = try {
                    renderBitmap(appCtx, activeEntry, dk, forExport = false)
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

        val paperBtn = Ui.noBreak(TextView(activity).apply {
            text = if (darkTicket) "Obsidian \u25D0" else "Cream \u25D0"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.TEXT)
            background = Ui.rippleRect(
                activity,
                Ui.SURFACE_2,
                99f,
                Ui.LINE_STRONG,
                Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
            )
            setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6), Ui.dp(activity, 10), Ui.dp(activity, 6))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                darkTicket = !darkTicket
                text = if (darkTicket) "Obsidian \u25D0" else "Cream \u25D0"
                rerender()
            }
        })

        val savedScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (Ui.usableHeightPx(activity) * 0.56f).roundToInt()
            ).apply {
                topMargin = Ui.dp(activity, 12)
            }
        }
        val savedListBody = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        savedScroll.addView(savedListBody)

        val tabCurrentBtn = Ui.noBreak(TextView(activity).apply {
            text = "Reading"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setPadding(Ui.dp(activity, 12), Ui.dp(activity, 5), Ui.dp(activity, 12), Ui.dp(activity, 5))
            isClickable = true
            isFocusable = true
        })
        val tabSavedBtn = Ui.noBreak(TextView(activity).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setPadding(Ui.dp(activity, 12), Ui.dp(activity, 5), Ui.dp(activity, 12), Ui.dp(activity, 5))
            isClickable = true
            isFocusable = true
        })

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(activity, 12), 0, 0)
        }

        val segBg = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(activity, 99f), Ui.LINE, Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1))
            setPadding(Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3))
            addView(tabCurrentBtn)
            addView(tabSavedBtn)
        }

        fun refreshBookmarkTabs() {
            val favIds = Prefs.favoriteHadithIds(activity)
            tabSavedBtn.text = "Saved (${favIds.size})"
            segBg.visibility = if (favIds.isNotEmpty() || showingSavedList) View.VISIBLE else View.GONE
            tabCurrentBtn.background = if (!showingSavedList) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(activity, 99f)) else null
            tabCurrentBtn.setTextColor(if (!showingSavedList) Ui.TEXT else Ui.MUTED)
            tabSavedBtn.background = if (showingSavedList) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(activity, 99f)) else null
            tabSavedBtn.setTextColor(if (showingSavedList) Ui.TEXT else Ui.MUTED)
            scroller.visibility = if (showingSavedList) View.GONE else View.VISIBLE
            savedScroll.visibility = if (showingSavedList) View.VISIBLE else View.GONE
            paperBtn.visibility = if (showingSavedList) View.GONE else View.VISIBLE
            modeRow.visibility = if (segBg.visibility == View.VISIBLE || paperBtn.visibility == View.VISIBLE) View.VISIBLE else View.GONE
            favBtn.visibility = if (showingSavedList) View.GONE else View.VISIBLE
            actionRow.visibility = if (showingSavedList) View.GONE else View.VISIBLE
        }

        fun populateSavedList() {
            savedListBody.removeAllViews()
            val favIds = Prefs.favoriteHadithIds(activity)
            val items = Hadith.entries(appCtx).filter { it.id in favIds }
            if (items.isEmpty()) {
                savedListBody.addView(TextView(activity).apply {
                    text = "No saved hadiths."
                    typeface = Ui.SANS
                    textSize = 13f
                    setTextColor(Ui.DIM)
                    gravity = Gravity.CENTER
                    setPadding(0, Ui.dp(activity, 24), 0, Ui.dp(activity, 24))
                })
                return
            }
            for (item in items) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.cardBg(activity, Ui.SURFACE, 14, Ui.LINE)
                    setPadding(Ui.dp(activity, 13), Ui.dp(activity, 11), Ui.dp(activity, 13), Ui.dp(activity, 10))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        activeEntry = item
                        showingSavedList = false
                        refreshFavStyle(Prefs.isFavoriteHadith(activity, activeEntry.id))
                        refreshBookmarkTabs()
                        rerender()
                    }
                    addView(TextView(activity).apply {
                        text = if (item.arabic.isNotBlank()) "\u00AB${item.arabic.trim()}\u00BB" else item.display
                        typeface = Ui.ARABIC_SERIF
                        textSize = 14.5f
                        setTextColor(Ui.TEXT)
                        textDirection = View.TEXT_DIRECTION_RTL
                        gravity = Gravity.END
                        maxLines = 3
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    addView(LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(activity, 6), 0, 0)
                        addView(Ui.noBreak(TextView(activity).apply {
                            text = "Remove"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11f
                            setTextColor(Ui.MUTED)
                            isClickable = true
                            setOnClickListener {
                                Prefs.toggleFavoriteHadith(activity, item.id)
                                refreshFavStyle(Prefs.isFavoriteHadith(activity, activeEntry.id))
                                populateSavedList()
                                refreshBookmarkTabs()
                            }
                        }))
                        addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
                        addView(Ui.noBreak(TextView(activity).apply {
                            text = item.attribution.ifBlank { "Hadith" }
                            typeface = Ui.ARABIC_SERIF
                            textSize = 11f
                            setTextColor(Ui.SAGE)
                            textDirection = View.TEXT_DIRECTION_RTL
                        }))
                    })
                }
                savedListBody.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(activity, 8)
                })
            }
        }

        favBtn.setOnClickListener {
            IconAnim.tapBounce(favBtn)
            val nowSaved = Prefs.toggleFavoriteHadith(activity, activeEntry.id)
            refreshFavStyle(nowSaved)
            refreshBookmarkTabs()
            Toast.makeText(
                activity,
                if (nowSaved) "Saved to Favorites (shown on Hold screens)" else "Removed from Favorites",
                Toast.LENGTH_SHORT
            ).show()
        }
        tabCurrentBtn.setOnClickListener { showingSavedList = false; refreshBookmarkTabs() }
        tabSavedBtn.setOnClickListener { showingSavedList = true; populateSavedList(); refreshBookmarkTabs() }
        modeRow.setPadding(0, Ui.dp(activity, 8), 0, 0)
        modeRow.addView(segBg)
        modeRow.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        modeRow.addView(paperBtn)

        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(favBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = Ui.dp(activity, 6)
        })
        headerRow.addView(Ui.circleIconButton(activity, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        card.addView(headerRow)
        card.addView(modeRow)
        card.addView(scroller)
        card.addView(savedScroll)

        actionRow.addView(Ui.pillAction(activity, "Save PNG", Ui.CTA_BG, Ui.CTA_FG, null) {
            onRequestSave(activeEntry, darkTicket)
        }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply { marginEnd = Ui.dp(activity, 8) })
        actionRow.addView(Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
            shareCard(activity, activeEntry, darkTicket)
        }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f))
        card.addView(actionRow)
        refreshBookmarkTabs()

        val outerScroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val frame = FrameLayout(activity).apply {
            setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
            addView(outerScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.setOnDismissListener {
            renderToken++
            previewImg.setImageDrawable(null)
            val old = shownBitmap
            shownBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
        }
        dialog.show()
        Ui.applyDialogSafeArea(activity, dialog, frame, outerScroll, 14, 12)
        Ui.animateDialogIn(card)
        rerender()
        return dialog
    }
}
