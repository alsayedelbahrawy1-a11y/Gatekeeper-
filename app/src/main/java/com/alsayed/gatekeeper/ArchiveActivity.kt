package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ArchiveActivity : Activity() {

    private var activeTab = 0 // 0=Plates, 1=Hadith 100, 2=Passport
    private var selectedSeriesId = "celestial"
    private var lastSig = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeTab = savedInstanceState?.getInt(STATE_TAB, 0) ?: intent?.getIntExtra(EXTRA_TAB, 0) ?: 0
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, activeTab)
    }

    override fun onResume() {
        super.onResume()
        val sig = ArchiveStore.signature(this)
        if (lastSig.isNotEmpty() && sig != lastSig) {
            render()
        }
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    private fun render() {
        lastSig = ArchiveStore.signature(this)
        val totalOwned = ArchiveStore.unlockedCount(this)
        val totalAll = ArchiveCatalog.totalCollectibles(this)
        val pending = ArchiveStore.pendingCount(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 10))
            addView(Ui.circleIconButton(this@ArchiveActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@ArchiveActivity, 12), 0, 0, 0)
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "The Obsidian Archive"
                    typeface = Ui.SERIF
                    textSize = 21f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "Permanent collection \u00B7 100% offline"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "$totalOwned/$totalAll"
                typeface = Ui.MONO
                textSize = 11.5f
                setTextColor(Ui.GOLD)
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveActivity, 99f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5))
            }))
        }
        root.addView(header)

        if (pending > 0) {
            val banner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveActivity, 16f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 10))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    startActivity(Intent(this@ArchiveActivity, DispatchActivity::class.java))
                }
                addView(MeridianMarkView(this@ArchiveActivity, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 26), Ui.dp(this@ArchiveActivity, 26)).apply {
                    marginEnd = Ui.dp(this@ArchiveActivity, 10)
                })
                addView(TextView(this@ArchiveActivity).apply {
                    text = "$pending Sealed Dispatch${if (pending == 1) "" else "es"} ready to tear"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.GOLD)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.GOLD, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 15), Ui.dp(this@ArchiveActivity, 15)))
            }
            root.addView(banner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@ArchiveActivity, 20)
                marginEnd = Ui.dp(this@ArchiveActivity, 20)
                bottomMargin = Ui.dp(this@ArchiveActivity, 10)
            })
        }

        val segWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 99f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3))
        }
        val tabs = listOf("Plates", "Hadith 100", "Passport")
        tabs.forEachIndexed { idx, label ->
            val active = activeTab == idx
            val tv = Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this@ArchiveActivity, 99f)) else null
                setPadding(Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 7), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 7))
                isClickable = true
                setOnClickListener {
                    if (activeTab != idx) {
                        activeTab = idx
                        render()
                    }
                }
            })
            segWrap.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(segWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@ArchiveActivity, 20)
            marginEnd = Ui.dp(this@ArchiveActivity, 20)
            bottomMargin = Ui.dp(this@ArchiveActivity, 10)
        })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 4), Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 32))
        }
        when (activeTab) {
            0 -> buildPlatesTab(body)
            1 -> buildHadithTab(body)
            else -> buildPassportTab(body)
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildPlatesTab(body: LinearLayout) {
        val catalog = ArchiveCatalog.loadCatalog(this)
        val unlocked = ArchiveStore.unlockedMap(this)
        val seriesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 10))
        }
        catalog.series.forEachIndexed { idx, s ->
            val sel = selectedSeriesId == s.id
            val chip = Ui.noBreak(TextView(this).apply {
                text = if (s.active) s.title.split(" ").first() else "${s.title.split(" ").first()} \u00B7 S${s.season}"
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(if (sel) Ui.CTA_FG else Ui.MUTED)
                background = Ui.roundRect(if (sel) Ui.CTA_BG else Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 99f), if (sel) Ui.CTA_BG else Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 6))
                isClickable = true
                setOnClickListener {
                    selectedSeriesId = s.id
                    render()
                }
            })
            seriesRow.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < catalog.series.lastIndex) marginEnd = Ui.dp(this@ArchiveActivity, 6)
            })
        }
        body.addView(seriesRow)

        val currentSeries = catalog.series.firstOrNull { it.id == selectedSeriesId } ?: catalog.series.firstOrNull() ?: return
        val items = catalog.items.filter { it.series == currentSeries.id }.sortedBy { it.number }
        val regulars = items.filter { it.rarityPool != ArchiveRarity.SECRET }
        val secretItem = items.firstOrNull { it.rarityPool == ArchiveRarity.SECRET }
        val ownedCount = regulars.count { unlocked.containsKey(it.id) }

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 6))
            addView(Ui.capsLabel(this@ArchiveActivity, currentSeries.title, Ui.GOLD, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = if (currentSeries.active) "$ownedCount / 12 + 1" else "VAULTED \u00B7 S${currentSeries.season}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(if (currentSeries.active) Ui.GOLD else Ui.DIM)
            }))
        })

        val chunked = regulars.chunked(3)
        for (rowItems in chunked) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (col in 0 until 3) {
                val item = rowItems.getOrNull(col)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (col < 2) marginEnd = Ui.dp(this@ArchiveActivity, 7)
                    bottomMargin = Ui.dp(this@ArchiveActivity, 8)
                }
                if (item == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val u = unlocked[item.id]
                val tile = buildPlateTile(item, u, currentSeries.active)
                row.addView(tile, lp)
            }
            body.addView(row)
        }

        if (secretItem != null) {
            val su = unlocked[secretItem.id]
            val secretCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(
                    if (su != null) Ui.ERROR_BG else Ui.SURFACE,
                    Ui.dpf(this@ArchiveActivity, 18f),
                    if (su != null) ArchiveRarity.SECRET.accentColor() else Ui.LINE_STRONG,
                    hairline()
                )
                setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12))
                isClickable = true
                setOnClickListener {
                    if (su != null) {
                        startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                            putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, secretItem.id)
                        })
                    } else {
                        Toast.makeText(this@ArchiveActivity, "Complete 12/12, 10x 90m sessions, or reach Sovereign rank", Toast.LENGTH_LONG).show()
                    }
                }
                val thumb = FrameLayout(this@ArchiveActivity).apply {
                    background = Ui.roundRect(Color.parseColor("#10140F"), Ui.dpf(this@ArchiveActivity, 10f))
                    clipToOutline = true
                }
                if (su != null) {
                    ArchiveCatalog.loadPlateBitmap(this@ArchiveActivity, secretItem.image, 240)?.let { b ->
                        thumb.addView(ImageView(this@ArchiveActivity).apply {
                            setImageBitmap(b)
                            scaleType = ImageView.ScaleType.CENTER_CROP
                        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    }
                } else {
                    thumb.addView(TextView(this@ArchiveActivity).apply {
                        text = "?"
                        typeface = Ui.SERIF
                        textSize = 20f
                        setTextColor(Ui.RED)
                        gravity = Gravity.CENTER
                    }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                }
                addView(thumb, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 46), Ui.dp(this@ArchiveActivity, 58)).apply { marginEnd = Ui.dp(this@ArchiveActivity, 12) })
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.capsLabel(this@ArchiveActivity, "#13 \u00B7 Secret Chase", Ui.RED, 9.5f))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (su != null) secretItem.title else "Mastery Locked"
                        typeface = Ui.SERIF
                        textSize = 15.5f
                        setTextColor(Ui.TEXT)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (su != null) "Tap to inspect foil edition" else "12/12 plates \u00B7 10\u00D7 90m \u00B7 or Sovereign rank"
                        typeface = Ui.SANS
                        textSize = 10.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            body.addView(secretCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@ArchiveActivity, 4)
            })
        }
    }

    private fun buildPlateTile(item: ArchiveItem, unlock: ArchiveUnlock?, seriesActive: Boolean): LinearLayout {
        val rarity = unlock?.rarity ?: item.rarityPool
        val borderColor = if (unlock != null) rarity.accentColor() else Ui.LINE
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), borderColor, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 8))
            alpha = if (unlock != null) 1f else if (seriesActive) 0.62f else 0.45f
            isClickable = unlock != null
            if (unlock != null) {
                setOnClickListener {
                    startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                        putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, item.id)
                    })
                }
            }
            val thumb = FrameLayout(this@ArchiveActivity).apply {
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 9f))
                clipToOutline = true
            }
            if (unlock != null) {
                val bmp = ArchiveCatalog.loadPlateBitmap(this@ArchiveActivity, item.image, 320)
                if (bmp != null) {
                    thumb.addView(ImageView(this@ArchiveActivity).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                }
            } else {
                thumb.addView(TextView(this@ArchiveActivity).apply {
                    text = if (seriesActive) "?" else "S"
                    typeface = Ui.MONO
                    textSize = 14f
                    setTextColor(Ui.DIM)
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            addView(thumb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@ArchiveActivity, 108)))
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(Ui.dp(this@ArchiveActivity, 2), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 2), 0)
                addView(TextView(this@ArchiveActivity).apply {
                    text = "#${item.number.toString().padStart(2, '0')}"
                    typeface = Ui.MONO
                    textSize = 8.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@ArchiveActivity).apply {
                    text = if (unlock != null) unlock.rarity.key else if (seriesActive) "LOCK" else "VAULT"
                    typeface = Ui.MONO
                    textSize = 8f
                    setTextColor(if (unlock != null) rarity.accentColor() else Ui.DIM)
                })
            })
            addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                text = if (unlock != null) item.title else if (seriesActive) "????" else "Vaulted"
                typeface = Ui.SANS_MEDIUM
                textSize = 10f
                setTextColor(if (unlock != null) Ui.TEXT else Ui.DIM)
                setPadding(Ui.dp(this@ArchiveActivity, 2), Ui.dp(this@ArchiveActivity, 1), Ui.dp(this@ArchiveActivity, 2), 0)
            }))
        }
    }

    private fun buildHadithTab(body: LinearLayout) {
        val entries = Hadith.entries(this)
        val unlocked = ArchiveStore.unlockedMap(this)
        val favs = Prefs.favoriteHadithIds(this)
        val owned = entries.count { unlocked.containsKey(ArchiveCatalog.hadithItemId(it.id)) }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 8))
            addView(Ui.capsLabel(this@ArchiveActivity, "Hadith 100 Album", Ui.GOLD, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "$owned / ${entries.size}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(Ui.GOLD)
            }))
        })

        for (rowEntries in entries.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 2) {
                val entry = rowEntries.getOrNull(c)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c == 0) marginEnd = Ui.dp(this@ArchiveActivity, 6)
                    bottomMargin = Ui.dp(this@ArchiveActivity, 8)
                }
                if (entry == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val itemId = ArchiveCatalog.hadithItemId(entry.id)
                val u = unlocked[itemId]
                val isFav = entry.id in favs
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.roundRect(
                        if (u != null) u.rarity.softBgColor() else Ui.SURFACE,
                        Ui.dpf(this@ArchiveActivity, 14f),
                        if (u != null) u.rarity.accentColor() else Ui.LINE,
                        hairline()
                    )
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10))
                    alpha = if (u != null) 1f else 0.56f
                    isClickable = u != null
                    if (u != null) {
                        setOnClickListener {
                            startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                                putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, itemId)
                            })
                        }
                    }
                    addView(LinearLayout(this@ArchiveActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(TextView(this@ArchiveActivity).apply {
                            text = "#${entry.id.toString().padStart(3, '0')}${if (isFav) " \u2605" else ""}"
                            typeface = Ui.MONO
                            textSize = 9.5f
                            setTextColor(if (u != null) u.rarity.accentColor() else Ui.DIM)
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        if (u != null) {
                            addView(TextView(this@ArchiveActivity).apply {
                                text = u.rarity.key
                                typeface = Ui.MONO
                                textSize = 8.5f
                                setTextColor(u.rarity.accentColor())
                            })
                        }
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (u != null) (entry.arabic.ifBlank { entry.display }) else "????"
                        typeface = if (u != null) Ui.ARABIC_SERIF else Ui.MONO
                        textSize = if (u != null) 13.5f else 12f
                        setTextColor(if (u != null) Ui.TEXT else Ui.DIM)
                        textDirection = if (u != null) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
                    })
                }
                row.addView(tile, lp)
            }
            body.addView(row)
        }
    }

    private fun buildPassportTab(body: LinearLayout) {
        val rank = ArchiveStore.trustRank(this)
        val (done, cutoff, drifted) = HistoryStore.followThrough30d(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14))
            addView(Ui.capsLabel(this@ArchiveActivity, "Gatekeeper Trust Dossier", Ui.GOLD, 10f))
            addView(TextView(this@ArchiveActivity).apply {
                text = rank.label
                typeface = Ui.SERIF
                textSize = 24f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@ArchiveActivity, 3), 0, 0)
            })
            addView(TextView(this@ArchiveActivity).apply {
                text = "30d follow-through: $done Done \u00B7 $cutoff Cutoff \u00B7 $drifted Drifted"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
            })
            addView(TextView(this@ArchiveActivity).apply {
                text = rank.perk
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.SAGE)
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, 0)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        val stamps = ArchiveStore.passportStamps(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 6))
            addView(Ui.capsLabel(this@ArchiveActivity, "Focus Passport", Ui.MUTED, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@ArchiveActivity).apply {
                text = "${stamps.count { it.unlockedAtMs > 0L }} / ${stamps.size}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(Ui.GOLD)
            })
        })
        for (pair in stamps.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until 2) {
                val st = pair.getOrNull(i)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i == 0) marginEnd = Ui.dp(this@ArchiveActivity, 6)
                    bottomMargin = Ui.dp(this@ArchiveActivity, 8)
                }
                if (st == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val ok = st.unlockedAtMs > 0L
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 16f), if (ok) Ui.GOLD_BORDER else Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12))
                    isClickable = true
                    setOnClickListener {
                        val msg = if (ok) "${st.title}: earned" else if (st.secret) "Hidden seal — keep exploring" else st.requirement
                        Toast.makeText(this@ArchiveActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                    addView(TextView(this@ArchiveActivity).apply {
                        text = st.symbol
                        typeface = Ui.MONO
                        textSize = 11.5f
                        gravity = Gravity.CENTER
                        setTextColor(if (ok) Ui.GOLD else Ui.DIM)
                        background = Ui.roundRect(if (ok) Ui.GOLD_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 24f), if (ok) Ui.GOLD_BORDER else Ui.LINE_STRONG, hairline())
                    }, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 44), Ui.dp(this@ArchiveActivity, 44)))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (!ok && st.secret) "????" else st.title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(if (ok) Ui.TEXT else Ui.DIM)
                        setPadding(0, Ui.dp(this@ArchiveActivity, 7), 0, 0)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (ok) SimpleDateFormat("MMM d", Locale.US).format(Date(st.unlockedAtMs)) else "locked"
                        typeface = Ui.SANS
                        textSize = 10f
                        setTextColor(Ui.MUTED)
                    })
                }
                row.addView(cell, lp)
            }
            body.addView(row)
        }

        val unlockedPapers = ArchiveStore.unlockedPaperStyles(this)
        val curPaper = ArchiveStore.paperStyle(this)
        body.addView(Ui.capsLabel(this, "Receipt Paper Styles", Ui.MUTED, 10f).apply {
            setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, Ui.dp(this@ArchiveActivity, 6))
        })
        val paperSpecs = listOf(
            Triple("standard", "Classic", "Default"),
            Triple("indigo", "Celestial Indigo", "12 Celestial or Trusted rank"),
            Triple("parchment", "Aged Parchment", "15 Hadith or 18 Archive cards"),
            Triple("obsidian_gold", "Obsidian Gold", "Sovereign rank or 30 cards")
        )
        for ((key, title, req) in paperSpecs) {
            val isUnlocked = key in unlockedPapers
            val isEquipped = key == curPaper
            body.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(if (isEquipped) Ui.GOLD_SOFT else Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), if (isEquipped) Ui.GOLD_BORDER else Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10))
                alpha = if (isUnlocked) 1f else 0.55f
                isClickable = true
                setOnClickListener {
                    if (!isUnlocked) {
                        Toast.makeText(this@ArchiveActivity, "Requires: $req", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    ArchiveStore.setPaperStyle(this@ArchiveActivity, key)
                    render()
                }
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(this@ArchiveActivity).apply {
                        text = title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13f
                        setTextColor(Ui.TEXT)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = req
                        typeface = Ui.SANS
                        textSize = 10.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = when {
                        isEquipped -> "EQUIPPED"
                        isUnlocked -> "USE"
                        else -> "LOCKED"
                    }
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (isEquipped) Ui.GOLD else if (isUnlocked) Ui.SAGE else Ui.DIM)
                }))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 6)
            })
        }

        val drafts = ArchiveStore.recentDrafts(this, 6)
        if (drafts.isNotEmpty()) {
            body.addView(Ui.capsLabel(this, "Recent Draft Sketches (Early Exits)", Ui.RED, 10f).apply {
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, Ui.dp(this@ArchiveActivity, 6))
            })
            for (d in drafts) {
                body.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), Ui.ERROR_LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (d.task.isNotBlank()) d.task else "Draft Sketch"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12.5f
                        setTextColor(Ui.TEXT)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = "${d.elapsedMinutes}m / ${d.plannedMinutes}m"
                        typeface = Ui.MONO
                        textSize = 10f
                        setTextColor(Ui.RED)
                    }))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@ArchiveActivity, 6)
                })
            }
        }
    }

    companion object {
        const val EXTRA_TAB = "extra_archive_tab"
        private const val STATE_TAB = "archive_tab"
    }
}

