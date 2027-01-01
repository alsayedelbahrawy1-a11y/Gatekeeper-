package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class ArchiveInspectActivity : Activity() {

    private var foilCardRef: View? = null
    private var sheenOverlayRef: FoilSheenView? = null
    private var artifact3dRef: Artifact3DView? = null
    private var tiltX = 0f
    private var tiltY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        val itemId = intent?.getStringExtra(EXTRA_ITEM_ID) ?: ""
        val weekId = intent?.getStringExtra(EXTRA_WEEK_ID) ?: ""
        val stampKey = intent?.getStringExtra(EXTRA_STAMP_KEY) ?: ""
        val monthKey = intent?.getStringExtra(EXTRA_MONTH_KEY) ?: ""


        when {
            itemId.startsWith("trophy_") -> {
                val trophy = ArchiveCatalog.trophyById(this, itemId)
                if (trophy != null) buildTrophyInspect(trophy) else finish()
            }
            stampKey.isNotBlank() && monthKey.isNotBlank() -> {
                buildStampInspect(monthKey, stampKey)
            }
            weekId.isNotBlank() -> {
                buildWeekInspect(weekId)
            }
            ArchiveCatalog.isHadithItemId(itemId) -> {
                val hid = ArchiveCatalog.parseHadithId(itemId)
                val entry = Hadith.entries(this).firstOrNull { it.id == hid }
                if (entry != null) {
                    val unlock = ArchiveStore.unlockedMap(this)[itemId]
                    buildHadithInspect(entry, unlock)
                } else finish()
            }
            else -> finish()
        }
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    /** البريق ثابت: مفيش ميل مع الإيد ولا مع حركة الموبايل، والطابع ما بيتحركش خالص. */
    private fun attachFoilTilt(card: View, sheen: FoilSheenView) {
        foilCardRef = card
        sheenOverlayRef = sheen
        card.cameraDistance = 9000f * resources.displayMetrics.density
        card.rotationX = 0f
        card.rotationY = 0f
        sheen.setLight(0.5f, 0.3f)
    }

    override fun onResume() {
        super.onResume()
        artifact3dRef?.startRendering()
    }

    override fun onPause() {
        artifact3dRef?.pauseRendering()
        super.onPause()
    }

    override fun onDestroy() {
        artifact3dRef?.release()
        artifact3dRef = null
        super.onDestroy()
    }


    private fun buildTopRow(title: String, tag: String?, tagColor: Int): LinearLayout {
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
            if (tag != null) {
                addView(Ui.noBreak(TextView(this@ArchiveInspectActivity).apply {
                    text = tag
                    typeface = Ui.MONO
                    textSize = 10f
                    setTextColor(tagColor)
                    background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveInspectActivity, 99f), tagColor, hairline())
                    setPadding(Ui.dp(this@ArchiveInspectActivity, 10), Ui.dp(this@ArchiveInspectActivity, 4), Ui.dp(this@ArchiveInspectActivity, 10), Ui.dp(this@ArchiveInspectActivity, 4))
                }))
            }
        }
    }

    private fun buildTrophyInspect(trophy: Trophy3DItem) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 24))
        }
        val unlocked = ArchiveStore.isTrophyUnlocked(this, trophy.milestone)
        root.addView(buildTopRow(trophy.title, if (unlocked) "EARNED \u00B7 3D" else "MILESTONE LOCKED", if (unlocked) Ui.GOLD else Ui.MUTED))
        val midScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val midBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val cardHost = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveInspectActivity, 22f), if (unlocked) Ui.GOLD_BORDER else Ui.LINE, Ui.dp(this@ArchiveInspectActivity, 2).coerceAtLeast(2))
            clipToOutline = true
        }

        val isLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val usableH = Ui.usableHeightPx(this)
        val view3dH = if (isLand) (usableH * 0.44f).roundToInt().coerceAtLeast(Ui.dp(this, 180)) else Ui.dp(this, 380)

        var loaded3d = false
        if (ArchiveCatalog.hasModelAsset(this, trophy.model)) {
            val view3d = Artifact3DView(this)
            loaded3d = view3d.loadGlbAsset(trophy.model, darkBg = !Ui.isLight)
            if (loaded3d) {
                artifact3dRef = view3d
                cardHost.addView(view3d, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, view3dH))
            }
        }
        if (!loaded3d) {
            val fallback = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(MeridianMarkView(this@ArchiveInspectActivity, MeridianState.IDLE, 1f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveInspectActivity, 64), Ui.dp(this@ArchiveInspectActivity, 64)))
            }
            cardHost.addView(fallback, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, view3dH))
        }

        midBody.addView(cardHost)
        midBody.addView(TextView(this).apply {
            text = "Drag to orbit 360\u00B7 pinch to zoom"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@ArchiveInspectActivity, 10), 0, 0)
        })
        midBody.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        midBody.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveInspectActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 14))
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = trophy.title
                typeface = Ui.SERIF
                textSize = 21f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = trophy.description
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@ArchiveInspectActivity, 3), 0, 0)
            })
        })
        midScroll.addView(midBody)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Ui.creamButton(this, "Close") { finish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)).apply {
            topMargin = Ui.dp(this@ArchiveInspectActivity, 12)
        })

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildStampInspect(monthKey: String, stampKey: String) {
        val ledger = ArchiveStore.getMonthLedger(this, monthKey)
        val stamp = ArchiveStore.computeMonthlyStamps(ledger).firstOrNull { it.id == stampKey } ?: run {
            finish(); return
        }
        val rarity = stamp.tier ?: ArchiveRarity.INK
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 24))
        }
        root.addView(buildTopRow("${stamp.name.uppercase(Locale.US)} STAMP", stamp.tier?.key ?: "LOCKED", rarity.accentColor()))
        val midScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val midBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val cardHost = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveInspectActivity, 22f), rarity.accentColor(), Ui.dp(this@ArchiveInspectActivity, 2).coerceAtLeast(2))
            clipToOutline = true
        }

        val stampView = MonthlyStampView(this).apply {
            setStamp(stamp, ledger)
        }
        cardHost.addView(stampView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        val sheen = FoilSheenView(this, rarity)
        cardHost.addView(sheen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        attachFoilTilt(cardHost, sheen)

        val isLandS = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val usableW = Ui.usableWidthPx(this)
        val usableH = Ui.usableHeightPx(this)
        val padH = Ui.dimenPx(this, R.dimen.screen_pad_h)
        val metaCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveInspectActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 12), Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 12))
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = "${stamp.name} \u00B7 ${stamp.denomination}"
                typeface = Ui.SERIF
                textSize = 18f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = stamp.centerDetail
                typeface = Ui.MONO
                textSize = 11f
                setTextColor(Ui.GOLD)
                setPadding(0, Ui.dp(this@ArchiveInspectActivity, 2), 0, 0)
            })
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = "Month: ${ledger.label} \u00B7 ${ledger.roman}"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@ArchiveInspectActivity, 2), 0, 0)
            })
        }
        if (isLandS) {
            val targetH = (usableH - Ui.dp(this, 138)).coerceAtLeast(Ui.dp(this, 140))
            val cardW = (targetH / MonthlyStampView.BOX_ASPECT).toInt().coerceIn(Ui.dp(this, 110), (usableW * 0.42f).toInt())
            midBody.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(FrameLayout(this@ArchiveInspectActivity).apply {
                    addView(cardHost, FrameLayout.LayoutParams(cardW, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                }, LinearLayout.LayoutParams(cardW, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@ArchiveInspectActivity, 16)
                })
                addView(metaCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            val contentW = (usableW - padH * 2).coerceAtLeast(Ui.dp(this, 180))
            val targetH = usableH * 0.54f
            val cardW = minOf(contentW, (targetH / MonthlyStampView.BOX_ASPECT).toInt()).coerceAtLeast(Ui.dp(this, 180))
            midBody.addView(FrameLayout(this).apply {
                addView(cardHost, FrameLayout.LayoutParams(cardW, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            midBody.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
            midBody.addView(metaCard)
        }
        midScroll.addView(midBody)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Ui.creamButton(this, "Close") { finish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)).apply {
            topMargin = Ui.dp(this@ArchiveInspectActivity, 12)
        })

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildWeekInspect(weekId: String) {
        val offset = intent.getIntExtra(EXTRA_WEEK_OFFSET, 0).coerceIn(0, 12)
        val relief = ArchiveStore.getWeeklyRelief(this, offset)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.32f)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 20), Ui.dp(this@ArchiveInspectActivity, 24))
        }
        root.addView(buildTopRow("RELIEF ATLAS \u00B7 $weekId", relief.focusTotalDuration, Ui.GOLD))
        val midScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val midBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val cardHost = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveInspectActivity, 22f), Ui.GOLD_BORDER, Ui.dp(this@ArchiveInspectActivity, 2).coerceAtLeast(2))
            clipToOutline = true
        }

        val atlas = ReliefAtlasView(this).apply {
            setRelief(relief)
        }
        val isLandW = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val usableH = Ui.usableHeightPx(this)
        val atlasH = if (isLandW) minOf(Ui.dp(this, 220), (usableH * 0.44f).toInt()) else Ui.dp(this, 300)
        cardHost.addView(atlas, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, atlasH))
        midBody.addView(cardHost)

        midBody.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        midBody.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveInspectActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 14), Ui.dp(this@ArchiveInspectActivity, 16), Ui.dp(this@ArchiveInspectActivity, 14))
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = "Live 24h Hourly Contour Elevation"
                typeface = Ui.SERIF
                textSize = 18f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@ArchiveInspectActivity).apply {
                text = "${relief.dateRange} \u00B7 ${relief.passesTotal} passes granted"
                typeface = Ui.SANS
                textSize = 12f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@ArchiveInspectActivity, 2), 0, 0)
            })
        })
        midScroll.addView(midBody)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Ui.creamButton(this, "Close") { finish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)).apply {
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
        root.addView(buildTopRow("HADITH #${entry.id.toString().padStart(3, '0')}", rarity.key, accent))
        val midScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val midBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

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
        midBody.addView(cardHost)

        midBody.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val favBtn = Ui.pillAction(this, if (Prefs.isFavoriteHadith(this, entry.id)) "\u2605 Saved" else "\u2606 Save", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
            val saved = Prefs.toggleFavoriteHadith(this, entry.id)
            Toast.makeText(this, if (saved) "Saved to Favorites" else "Removed from Favorites", Toast.LENGTH_SHORT).show()
            recreate()
        }
        midScroll.addView(midBody)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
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
        const val EXTRA_WEEK_ID = "extra_archive_week_id"
        const val EXTRA_WEEK_OFFSET = "extra_archive_week_offset"
        const val EXTRA_STAMP_KEY = "extra_archive_stamp_key"
        const val EXTRA_MONTH_KEY = "extra_archive_month_key"
    }
}
