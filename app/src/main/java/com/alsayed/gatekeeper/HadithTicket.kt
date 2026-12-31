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
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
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

    fun renderBitmap(
        context: Context,
        entry: Hadith.HadithEntry,
        darkTicket: Boolean = Ui.isLight
    ): Bitmap {
        Ui.initFonts(context)
        val pal = paletteFor(darkTicket)
        val scale = 3.5f
        val logW = 360f
        val px = 14f * scale
        val py = 14f * scale
        val pw = (logW - 28f) * scale
        val innerPad = 20f * scale
        val contentLeft = px + innerPad
        val contentRight = px + pw - innerPad
        val contentW = (contentRight - contentLeft).roundToInt()

        val quoteText = if (entry.arabic.isNotBlank()) {
            "\u00AB${entry.arabic.trim()}\u00BB"
        } else {
            entry.display.trim()
        }

        val hadithPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = pal.ink
            textSize = (if (quoteText.length > 180) 17.5f else 21f) * scale
            typeface = Ui.ARABIC_SERIF
        }
        val quoteLayout = buildCenteredArabicLayout(quoteText, contentW, hadithPaint, 1.38f)

        val narratorStr = if (entry.narrator.isNotBlank()) "عن ${entry.narrator.trim()}" else ""
        val sourceParts = ArrayList<String>(3)
        if (entry.attribution.isNotBlank()) {
            val num = entry.number.trim()
            sourceParts.add(if (num.isNotBlank()) "${entry.attribution} ($num)" else entry.attribution)
        } else if (entry.collection.isNotBlank()) {
            sourceParts.add(entry.collection)
        }
        if (entry.grade.isNotBlank()) sourceParts.add(entry.grade)
        val sourceStr = sourceParts.joinToString(" \u00B7 ")

        val narratorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = pal.ink
            textSize = 13.5f * scale
            typeface = Ui.ARABIC_SERIF
        }
        val sourcePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = pal.muted
            textSize = 10.5f * scale
            typeface = Ui.SANS
        }
        val narratorLayout = if (narratorStr.isNotEmpty()) buildCenteredArabicLayout(narratorStr, contentW, narratorPaint, 1.25f) else null
        val sourceLayout = if (sourceStr.isNotEmpty()) buildCenteredArabicLayout(sourceStr, contentW, sourcePaint, 1.25f) else null

        val headerH = 122f * scale
        val notchY = py + headerH + quoteLayout.height + 24f * scale
        val stubMetaH = (narratorLayout?.height ?: 0) + (sourceLayout?.height ?: 0) + 22f * scale
        val stubH = stubMetaH + 64f * scale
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
            strokeWidth = 1.0f * scale
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        drawGoldShield(canvas, totalW * 0.5f, py + 32f * scale, 46f * scale, pal)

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

        var y = py + 66f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = pal.ink
        textPaint.typeface = Ui.SERIF
        textPaint.textSize = 18.5f * scale
        textPaint.letterSpacing = 0.14f
        canvas.drawText("AWARENESS", totalW * 0.5f, y, textPaint)

        y += 15f * scale
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 9.0f * scale
        textPaint.color = pal.muted
        textPaint.letterSpacing = 0.08f
        val themeLabel = entry.theme.ifBlank { "VALUE OF TIME" }.uppercase(Locale.US)
        canvas.drawText("DAILY REMINDER \u00B7 $themeLabel", totalW * 0.5f, y, textPaint)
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
        quoteLayout.draw(canvas)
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
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = 8.8f * scale
        textPaint.color = pal.foot
        canvas.drawText("LOCAL ONLY \u00B7 NO SERVERS", contentLeft, footY, textPaint)
        canvas.drawText("AWARENESS " + Ui.appVersionName(context), contentLeft, footY + 12f * scale, textPaint)

        val stampLabel = "REFLECT"
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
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
    ): Result<Unit> {
        var bmp: Bitmap? = null
        return try {
            bmp = renderBitmap(context, entry, darkTicket)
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
            Result.failure(IllegalStateException(e.message ?: "Could not save hadith card."))
        } finally {
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
    }

    fun shareCard(
        activity: Activity,
        entry: Hadith.HadithEntry,
        darkTicket: Boolean = Ui.isLight
    ) {
        val appCtx = activity.applicationContext
        Thread {
            var bmp: Bitmap? = null
            try {
                bmp = renderBitmap(appCtx, entry, darkTicket)
                val dir = File(appCtx.cacheDir, "receipts").apply { mkdirs() }
                val file = File(dir, "awareness-hadith-${entry.id}.png")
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
                        clipData = ClipData.newRawUri("Awareness Hadith Card", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        activity.startActivity(Intent.createChooser(shareIntent, "Share Hadith Card"))
                    } catch (_: Throwable) {
                        Toast.makeText(activity, "No app available to share image", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Throwable) {
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    Toast.makeText(activity, e.message ?: "Could not share card", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (bmp != null && !bmp.isRecycled) bmp.recycle()
            }
        }.start()
    }

    fun showReadingDialog(
        activity: Activity,
        entry: Hadith.HadithEntry,
        onRequestSave: (Hadith.HadithEntry, Boolean) -> Unit
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val appCtx = activity.applicationContext
        val darkTicket = Ui.isLight
        var shownBitmap: Bitmap? = null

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
        refreshFavStyle(Prefs.isFavoriteHadith(activity, entry.id))
        favBtn.setOnClickListener {
            IconAnim.tapBounce(favBtn)
            val nowSaved = Prefs.toggleFavoriteHadith(activity, entry.id)
            refreshFavStyle(nowSaved)
            Toast.makeText(
                activity,
                if (nowSaved) "Saved to Favorites (shown on Hold screens)" else "Removed from Favorites",
                Toast.LENGTH_SHORT
            ).show()
        }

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
        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(favBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = Ui.dp(activity, 8)
        })
        headerRow.addView(Ui.circleIconButton(activity, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        card.addView(headerRow)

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
                (activity.resources.displayMetrics.heightPixels * 0.56f).roundToInt()
            ).apply {
                topMargin = Ui.dp(activity, 12)
            }
        }
        scroller.addView(previewImg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        card.addView(scroller)

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(activity, 12), 0, 0)
        }
        actionRow.addView(Ui.pillAction(activity, "Save PNG", Ui.CTA_BG, Ui.CTA_FG, null) {
            onRequestSave(entry, darkTicket)
        }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply { marginEnd = Ui.dp(activity, 8) })
        actionRow.addView(Ui.pillAction(activity, "Share", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
            shareCard(activity, entry, darkTicket)
        }, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f))
        card.addView(actionRow)

        val frame = FrameLayout(activity).apply {
            setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
        }
        frame.addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.setOnDismissListener {
            previewImg.setImageDrawable(null)
            val old = shownBitmap
            shownBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
        }
        dialog.show()

        Thread {
            val bmp = try {
                renderBitmap(appCtx, entry, darkTicket)
            } catch (_: Throwable) {
                null
            } ?: return@Thread
            activity.runOnUiThread {
                if (!dialog.isShowing) {
                    if (!bmp.isRecycled) bmp.recycle()
                    return@runOnUiThread
                }
                shownBitmap = bmp
                previewImg.setImageBitmap(bmp)
            }
        }.start()
        return dialog
    }
}
