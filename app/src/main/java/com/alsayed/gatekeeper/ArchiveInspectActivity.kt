package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ArchiveInspectActivity : Activity(), SensorEventListener {

    private var foilCardRef: View? = null
    private var sheenOverlayRef: FoilSheenView? = null
    private var artifact3dRef: Artifact3DView? = null
    private var sensorManager: SensorManager? = null
    private var accelSensor: Sensor? = null
    private var tiltX = 0f
    private var tiltY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        val itemId = intent?.getStringExtra(EXTRA_ITEM_ID) ?: ""
        if (itemId.isBlank()) {
            finish()
            return
        }
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val unlock = ArchiveStore.unlockedMap(this)[itemId]
        if (ArchiveCatalog.isHadithItemId(itemId)) {
            val hid = ArchiveCatalog.parseHadithId(itemId)
            val entry = Hadith.entries(this).firstOrNull { it.id == hid }
            if (entry == null) {
                finish()
                return
            }
            buildHadithInspect(entry, unlock)
        } else {
            val item = ArchiveCatalog.itemById(this, itemId)
            if (item == null) {
                finish()
                return
            }
            buildPlateInspect(item, unlock)
        }
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFoilTilt(card: View, sheen: FoilSheenView) {
        foilCardRef = card
        sheenOverlayRef = sheen
        card.cameraDistance = 9000f * resources.displayMetrics.density
        card.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val nx = ((ev.x / v.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    val ny = ((ev.y / v.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                    applyTilt(nx, ny)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    card.animate().rotationX(0f).rotationY(0f).setDuration(260L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                    sheen.setLight(0.5f, 0.3f)
                    true
                }
                else -> false
            }
        }
    }

    private fun applyTilt(nx: Float, ny: Float) {
        foilCardRef?.rotationY = nx * 11f
        foilCardRef?.rotationX = -ny * 9f
        sheenOverlayRef?.setLight(0.5f + nx * 0.42f, 0.5f + ny * 0.42f)
    }

    override fun onResume() {
        super.onResume()
        artifact3dRef?.startRendering()
        accelSensor?.let { s ->
            sensorManager?.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(this)
        artifact3dRef?.pauseRendering()
        super.onPause()
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        artifact3dRef?.release()
        artifact3dRef = null
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || foilCardRef == null) return
        val nx = (-event.values[0] / 5.5f).coerceIn(-1f, 1f)
        val ny = ((event.values[1] - 4.5f) / 6.0f).coerceIn(-1f, 1f)
        tiltX += (nx - tiltX) * 0.14f
        tiltY += (ny - tiltY) * 0.14f
        applyTilt(tiltX, tiltY)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun buildTopRow(title: String, rarity: ArchiveRarity?): LinearLayout {
        val accent = rarity?.accentColor() ?: Ui.MUTED
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveInspectActivity, 14))
            addView(Ui.circleIconButton(this@ArchiveInspectActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(Ui.singleLineEllipsize(TextView(this@ArchiveInspectActivity).apply {
                text = title
                typeface = Ui.SERIF
                textSize = 20f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@ArchiveInspectActivity, 12), 0, 0, 0)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (rarity != null) {
                addView(Ui.noBreak(TextView(this@ArchiveInspectActivity).apply {
                    text = rarity.key
                    typeface = Ui.MONO
                    textSize = 10f
                    setTextColor(accent)
                    background = Ui.roundRect(rarity.softBgColor(), Ui.dpf(this@ArchiveInspectActivity, 99f), accent, hairline())
                    setPadding(Ui.dp(this@ArchiveInspectActivity, 10), Ui.dp(this@ArchiveInspectActivity, 4), Ui.dp(this@ArchiveInspectActivity, 10), Ui.dp(this@ArchiveInspectActivity, 4))
                }))
            }
        }
    }

    private fun buildPlateInspect(item: ArchiveItem, unlock: ArchiveUnlock?) {
        val rarity = unlock?.rarity ?: item.rarityPool
        val accent = rarity.accentColor()
        val has3d = item.is3d && ArchiveCatalog.hasModelAsset(this, item.model)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 24))
        }
        root.addView(buildTopRow(item.series.uppercase(Locale.US), if (unlock != null) rarity else null))

        val cardHost = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveInspectActivity, 22f), accent, Ui.dp(this@ArchiveInspectActivity, 2).coerceAtLeast(2))
            clipToOutline = true
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ArchiveInspectActivity, 12), Ui.dp(this@ArchiveInspectActivity, 12), Ui.dp(this@ArchiveInspectActivity, 12), Ui.dp(this@ArchiveInspectActivity, 14))
        }

        var loaded3d = false
        if (has3d && !item.model.isNullOrBlank()) {
            val view3d = Artifact3DView(this)
            loaded3d = view3d.loadGlbAsset(item.model, darkBg = !Ui.isLight)
            if (loaded3d) {
                artifact3dRef = view3d
                inner.addView(view3d, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 360)))
            }
        }
        if (!loaded3d) {
            val bmp = ArchiveCatalog.loadPlateBitmap(this, item.image, 960)
            val img = FrameLayout(this).apply {
                background = Ui.roundRect(Color.parseColor("#10140F"), Ui.dpf(this@ArchiveInspectActivity, 16f))
                clipToOutline = true
            }
            if (bmp != null) {
                img.addView(ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 360)))
            }
            inner.addView(img, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 360)))
        }

        inner.addView(TextView(this).apply {
            text = "PLATE ${item.number.toString().padStart(2, '0')} \u00B7 ${item.source}"
            typeface = Ui.MONO
            textSize = 9.5f
            setTextColor(accent)
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 12), 0, 0)
        })
        inner.addView(TextView(this).apply {
            text = item.title
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 2), 0, 0)
        })
        inner.addView(TextView(this).apply {
            text = listOfNotNull(item.date.takeIf { it.isNotBlank() }, item.culture.takeIf { it.isNotBlank() }).joinToString(" \u00B7 ")
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 2), 0, 0)
        })
        cardHost.addView(inner)

        val sheen = FoilSheenView(this, rarity)
        if (!loaded3d) {
            cardHost.addView(sheen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            attachFoilTilt(cardHost, sheen)
        }
        root.addView(cardHost)

        root.addView(TextView(this).apply {
            text = if (loaded3d) "Drag to orbit 360\u00B0 \u00B7 pinch to zoom" else "Tilt phone or drag card to move foil light"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 10), 0, 0)
        })

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        if (unlock != null) {
            val dt = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(unlock.unlockedAtMs))
            root.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@ArchiveInspectActivity, Ui.SURFACE, 18)
                setPadding(Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 12), Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 12))
                addView(TextView(this@ArchiveInspectActivity).apply {
                    text = "Collected $dt"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.TEXT)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val nextUp = rarity.nextUpgrade()
                addView(Ui.noBreak(TextView(this@ArchiveInspectActivity).apply {
                    text = if (nextUp != null) "Dupes ${unlock.copies}/2 \u2192 ${nextUp.label}" else "Max Edition"
                    typeface = Ui.MONO
                    textSize = 10f
                    setTextColor(accent)
                }))
            })
        }

        root.addView(Ui.creamButton(this, "Share Plate") {
            val safeId = Ui.safeFileToken(item.id, "plate")
            TicketShare.sharePng(
                this,
                fileName = "awareness-plate-$safeId.png",
                clipLabel = "Awareness Archive Plate",
                chooserTitle = "Share Archive Plate",
                errorFallback = "Could not share plate"
            ) { ctx -> renderShareBitmap(ctx, item, rarity) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)).apply {
            topMargin = Ui.dp(this@ArchiveInspectActivity, 12)
        })

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildHadithInspect(entry: Hadith.HadithEntry, unlock: ArchiveUnlock?) {
        val rarity = unlock?.rarity ?: ArchiveRarity.INK
        val accent = rarity.accentColor()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 24))
        }
        root.addView(buildTopRow("HADITH #${entry.id.toString().padStart(3, '0')}", rarity))

        val cardHost = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveInspectActivity, 22f), accent, Ui.dp(this@ArchiveInspectActivity, 2).coerceAtLeast(2))
            clipToOutline = true
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(rarity.softBgColor(), Ui.dpf(this@ArchiveInspectActivity, 20f))
            setPadding(Ui.dp(this@ArchiveInspectActivity, 22), Ui.dp(this@ArchiveInspectActivity, 32), Ui.dp(this@ArchiveInspectActivity, 22), Ui.dp(this@ArchiveInspectActivity, 28))
            addView(MeridianMarkView(this@ArchiveInspectActivity, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveInspectActivity, 52), Ui.dp(this@ArchiveInspectActivity, 52)))
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = if (entry.arabic.isNotBlank()) "\u00AB${entry.arabic.trim()}\u00BB \uFDFA" else entry.display
                typeface = Ui.ARABIC_SERIF
                textSize = 21f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
                textDirection = View.TEXT_DIRECTION_RTL
                setLineSpacing(Ui.dpf(this@ArchiveInspectActivity, 6f), 1.42f)
                setPadding(0, Ui.dp(this@ArchiveInspectActivity, 18), 0, Ui.dp(this@ArchiveInspectActivity, 14))
            })
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = Hadith.sourceLine(entry)
                typeface = Ui.ARABIC_SERIF
                textSize = 13f
                setTextColor(Ui.MUTED)
                gravity = Gravity.CENTER
                textDirection = View.TEXT_DIRECTION_RTL
            })
            addView(Ui.divider(this@ArchiveInspectActivity, 16))
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = "NO. ${entry.id.toString().padStart(3, '0')} / 100 \u00B7 ${rarity.key}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(accent)
            })
        }
        cardHost.addView(inner)
        val sheen = FoilSheenView(this, rarity)
        cardHost.addView(sheen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        attachFoilTilt(cardHost, sheen)
        root.addView(cardHost)

        root.addView(TextView(this).apply {
            text = "Tilt phone or drag card to move foil light"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 10), 0, 0)
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val favBtn = Ui.pillAction(this, if (Prefs.isFavoriteHadith(this, entry.id)) "\u2605 Saved" else "\u2606 Save", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
            val saved = Prefs.toggleFavoriteHadith(this, entry.id)
            Toast.makeText(this, if (saved) "Saved to Favorites" else "Removed from Favorites", Toast.LENGTH_SHORT).show()
            recreate()
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(favBtn, LinearLayout.LayoutParams(0, Ui.dp(this@ArchiveInspectActivity, 50), 1f).apply { marginEnd = Ui.dp(this@ArchiveInspectActivity, 8) })
            addView(Ui.creamButton(this@ArchiveInspectActivity, "Share Card") {
                HadithTicket.shareCard(this@ArchiveInspectActivity, entry, Ui.isLight)
            }, LinearLayout.LayoutParams(0, Ui.dp(this@ArchiveInspectActivity, 50), 1f))
        })

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun renderShareBitmap(ctx: Context, item: ArchiveItem, rarity: ArchiveRarity): Bitmap {
        Ui.initFonts(ctx)
        val w = 1080
        val h = 1520
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#0B0D0A"))
        val accent = rarity.accentColor(light = false)
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#141713")
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = accent
        }
        c.drawRoundRect(RectF(64f, 64f, (w - 64).toFloat(), (h - 64).toFloat()), 48f, 48f, framePaint)
        c.drawRoundRect(RectF(64f, 64f, (w - 64).toFloat(), (h - 64).toFloat()), 48f, 48f, strokePaint)
        val art = ArchiveCatalog.loadPlateBitmap(ctx, item.image, 960)
        if (art != null) {
            c.drawBitmap(art, null, RectF(112f, 120f, (w - 112).toFloat(), 1190f), null)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = accent
            typeface = Ui.MONO
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("${item.series.uppercase(Locale.US)} · PLATE ${item.number.toString().padStart(2, '0')} · ${rarity.key}", w * 0.5f, 1265f, p)
        p.color = Color.parseColor("#F3EFE2")
        p.typeface = Ui.SERIF
        p.textSize = 48f
        c.drawText(item.title, w * 0.5f, 1330f, p)
        p.color = Color.parseColor("#A8AEA2")
        p.typeface = Ui.SANS
        p.textSize = 28f
        c.drawText(listOfNotNull(item.date.takeIf { it.isNotBlank() }, item.source).joinToString(" · "), w * 0.5f, 1384f, p)
        return bmp
    }

    private class FoilSheenView(context: Context, private val rarity: ArchiveRarity) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lx = 0.5f
        private var ly = 0.3f

        fun setLight(x: Float, y: Float) {
            lx = x.coerceIn(0f, 1f)
            ly = y.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val peakAlpha = when (rarity) {
                ArchiveRarity.INK -> 24
                ArchiveRarity.SAGE -> 42
                ArchiveRarity.BRASS -> 62
                ArchiveRarity.GILDED -> 90
                ArchiveRarity.SECRET -> 102
            }
            val c = rarity.accentColor(light = false)
            paint.shader = LinearGradient(
                w * (lx - 0.55f), h * (ly - 0.55f),
                w * (lx + 0.55f), h * (ly + 0.55f),
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(peakAlpha, Color.red(c), Color.green(c), Color.blue(c)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.2f, 0.5f, 0.8f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
        }
    }

    companion object {
        const val EXTRA_ITEM_ID = "extra_archive_item_id"
    }
}
