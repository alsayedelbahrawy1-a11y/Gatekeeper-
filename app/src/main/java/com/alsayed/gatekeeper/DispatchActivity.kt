package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class DispatchActivity : Activity() {

    private var activeDispatchId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeDispatchId = intent?.getStringExtra(EXTRA_DISPATCH_ID)
        showNextOrEmpty()
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    private fun showNextOrEmpty() {
        val list = ArchiveStore.pendingDispatches(this)
        val dispatch = if (!activeDispatchId.isNullOrBlank()) {
            list.firstOrNull { it.id == activeDispatchId } ?: list.firstOrNull()
        } else {
            list.firstOrNull()
        }
        if (dispatch == null) {
            renderEmptyState()
            return
        }
        activeDispatchId = dispatch.id
        renderEnvelopeScreen(dispatch, list.size)
    }

    private fun buildHeader(title: String, badgeText: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@DispatchActivity, 14))
            addView(Ui.circleIconButton(this@DispatchActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(Ui.singleLineEllipsize(TextView(this@DispatchActivity).apply {
                text = title
                typeface = Ui.SERIF
                textSize = 22f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@DispatchActivity, 12), 0, 0, 0)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@DispatchActivity).apply {
                text = badgeText
                typeface = Ui.MONO
                textSize = 10.5f
                setTextColor(Ui.GOLD)
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@DispatchActivity, 99f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@DispatchActivity, 10), Ui.dp(this@DispatchActivity, 4), Ui.dp(this@DispatchActivity, 10), Ui.dp(this@DispatchActivity, 4))
            }))
        }
    }

    private fun renderEmptyState() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
            setPadding(Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 22))
        }
        root.addView(buildHeader("Sealed Dispatch", "0 waiting"))
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardBg(this@DispatchActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@DispatchActivity, 22), Ui.dp(this@DispatchActivity, 26), Ui.dp(this@DispatchActivity, 22), Ui.dp(this@DispatchActivity, 26))
            addView(MeridianMarkView(this@DispatchActivity, MeridianState.IDLE, 0.6f), LinearLayout.LayoutParams(Ui.dp(this@DispatchActivity, 52), Ui.dp(this@DispatchActivity, 52)))
            addView(TextView(this@DispatchActivity).apply {
                text = "No sealed dispatches waiting"
                typeface = Ui.SERIF
                textSize = 20f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@DispatchActivity, 12), 0, 0)
            })
            addView(TextView(this@DispatchActivity).apply {
                text = "Complete a 25m+ focus session or earn 5 clean deflections on a blocked app."
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@DispatchActivity, 6), 0, 0)
            })
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(Ui.creamButton(this, "Open The Archive") {
            startActivity(Intent(this, ArchiveActivity::class.java))
            finish()
        })
        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun renderEnvelopeScreen(dispatch: PendingDispatch, queueCount: Int) {
        val (pBrass, pGold) = ArchiveStore.pityProgress(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
            setPadding(Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 24))
        }
        root.addView(buildHeader("Sealed Dispatch", "$queueCount waiting"))
        root.addView(TextView(this).apply {
            text = "Earned through real focus — drag PULL right to break the wax seal."
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(Ui.MUTED)
            setPadding(0, 0, 0, Ui.dp(this@DispatchActivity, 18))
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 0.35f))

        val tearView = DispatchTearView(this, dispatch) {
            ArchiveStore.tearDispatch(this, dispatch.id)
        }
        root.addView(tearView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 206)))

        root.addView(TextView(this).apply {
            text = "Drag right past 72% to reveal your Archive plate"
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@DispatchActivity, 14), 0, 0)
        })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@DispatchActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@DispatchActivity, 16), Ui.dp(this@DispatchActivity, 12), Ui.dp(this@DispatchActivity, 16), Ui.dp(this@DispatchActivity, 12))
            addView(TextView(this@DispatchActivity).apply {
                text = "Pity guarantee"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.MUTED)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@DispatchActivity).apply {
                text = "Brass $pBrass/5 \u00B7 Gilded $pGold/15"
                typeface = Ui.MONO
                textSize = 10.5f
                setTextColor(Ui.GOLD)
            }))
        })

        val origTear = tearView
        val replacementHost = FrameLayout(this)
        setContentView(root)
        Ui.applyStatusBarInset(root)

        // Swap in result view when DispatchTearView triggers completion
        root.removeView(origTear)
        val wiredTear = DispatchTearView(this, dispatch) {
            val result = ArchiveStore.tearDispatch(this, dispatch.id)
            if (result != null) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) renderRevealScreen(result)
                }
            }
            result
        }
        val insertIndex = 2 + 1
        root.addView(wiredTear, insertIndex.coerceAtMost(root.childCount), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 206)))
        replacementHost.removeAllViews()
    }

    private fun renderRevealScreen(result: TearResult) {
        val accent = result.rarity.accentColor()
        val softBg = result.rarity.softBgColor()
        val remaining = ArchiveStore.pendingCount(this)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 26))
        }

        val statusLabel = when {
            result.upgradedFrom != null -> "Upgraded \u00B7 ${result.upgradedFrom.label} \u2192 ${result.rarity.label}"
            result.isNew -> "New Edition"
            else -> "Duplicate +1 (${result.copies}/2)"
        }
        root.addView(buildHeader(statusLabel, result.rarity.key))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@DispatchActivity, 22f), accent, Ui.dp(this@DispatchActivity, 2).coerceAtLeast(2))
            setPadding(Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 16))
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@DispatchActivity, ArchiveInspectActivity::class.java).apply {
                    putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, result.itemId)
                })
            }
        }

        if (result.isHadith) {
            val hid = ArchiveCatalog.parseHadithId(result.itemId)
            val entry = Hadith.entries(this).firstOrNull { it.id == hid }
            val artBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = Ui.roundRect(softBg, Ui.dpf(this@DispatchActivity, 16f), accent, hairline())
                setPadding(Ui.dp(this@DispatchActivity, 18), Ui.dp(this@DispatchActivity, 24), Ui.dp(this@DispatchActivity, 18), Ui.dp(this@DispatchActivity, 24))
                addView(MeridianMarkView(this@DispatchActivity, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(this@DispatchActivity, 44), Ui.dp(this@DispatchActivity, 44)))
                addView(TextView(this@DispatchActivity).apply {
                    text = if (entry != null && entry.arabic.isNotBlank()) "\u00AB${entry.arabic.trim()}\u00BB \uFDFA" else entry?.display ?: "Daily Hadith"
                    typeface = Ui.ARABIC_SERIF
                    textSize = 18f
                    setTextColor(Ui.TEXT)
                    gravity = Gravity.CENTER
                    textDirection = View.TEXT_DIRECTION_RTL
                    setLineSpacing(Ui.dpf(this@DispatchActivity, 5f), 1.35f)
                    setPadding(0, Ui.dp(this@DispatchActivity, 14), 0, Ui.dp(this@DispatchActivity, 10))
                })
                if (entry != null) {
                    addView(TextView(this@DispatchActivity).apply {
                        text = Hadith.sourceLine(entry)
                        typeface = Ui.ARABIC_SERIF
                        textSize = 12f
                        setTextColor(Ui.MUTED)
                        gravity = Gravity.CENTER
                        textDirection = View.TEXT_DIRECTION_RTL
                    })
                }
            }
            card.addView(artBox)
            card.addView(TextView(this).apply {
                text = "HADITH 100 \u00B7 NO. ${(hid ?: 0).toString().padStart(3, '0')}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(accent)
                setPadding(0, Ui.dp(this@DispatchActivity, 12), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = entry?.theme?.ifBlank { "Curated Hadith" } ?: "Curated Hadith"
                typeface = Ui.SERIF
                textSize = 20f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@DispatchActivity, 2), 0, 0)
            })
        } else {
            val item = ArchiveCatalog.itemById(this, result.itemId)
            val bmp = item?.let { ArchiveCatalog.loadPlateBitmap(this, it.image, 960) }
            val imgHolder = FrameLayout(this).apply {
                background = Ui.roundRect(Color.parseColor("#10140F"), Ui.dpf(this@DispatchActivity, 16f))
                clipToOutline = true
            }
            if (bmp != null) {
                imgHolder.addView(ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 320)))
            } else {
                imgHolder.addView(MeridianMarkView(this, MeridianState.IDLE, 1f), FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.CENTER))
            }
            card.addView(imgHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 320)))
            card.addView(TextView(this).apply {
                text = "${item?.series?.uppercase(java.util.Locale.US) ?: "ARCHIVE"} \u00B7 PLATE ${(item?.number ?: 0).toString().padStart(2, '0')}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(accent)
                setPadding(0, Ui.dp(this@DispatchActivity, 12), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = item?.title ?: result.itemId
                typeface = Ui.SERIF
                textSize = 21f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@DispatchActivity, 2), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = listOfNotNull(
                    item?.date?.takeIf { it.isNotBlank() },
                    item?.culture?.takeIf { it.isNotBlank() },
                    "The Met CC0"
                ).joinToString(" \u00B7 ")
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@DispatchActivity, 3), 0, 0)
            })
        }

        card.alpha = 0f
        card.scaleX = 0.88f
        card.scaleY = 0.88f
        root.addView(card)
        card.post {
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
        }

        if (result.secretAlsoUnlockedId != null) {
            root.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.roundRect(Ui.ERROR_BG, Ui.dpf(this@DispatchActivity, 16f), Ui.ERROR_LINE, hairline())
                setPadding(Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 12), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 12))
                addView(Ui.capsLabel(this@DispatchActivity, "Secret Chase Unlocked", Ui.RED, 10f))
                addView(TextView(this@DispatchActivity).apply {
                    val sItem = ArchiveCatalog.itemById(this@DispatchActivity, result.secretAlsoUnlockedId)
                    text = "${sItem?.title ?: result.secretAlsoUnlockedId} is now in your Archive."
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(this@DispatchActivity, 3), 0, 0)
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@DispatchActivity, 12)
            })
        }

        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@DispatchActivity, 16), 0, 0)
            addView(Ui.pillAction(this@DispatchActivity, "Inspect Foil", Ui.GOLD_SOFT, Ui.GOLD, Ui.GOLD_BORDER) {
                startActivity(Intent(this@DispatchActivity, ArchiveInspectActivity::class.java).apply {
                    putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, result.itemId)
                })
            }, LinearLayout.LayoutParams(0, Ui.dp(this@DispatchActivity, 46), 1f).apply { marginEnd = Ui.dp(this@DispatchActivity, 8) })
            addView(Ui.pillAction(this@DispatchActivity, "Open Archive", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                startActivity(Intent(this@DispatchActivity, ArchiveActivity::class.java))
                finish()
            }, LinearLayout.LayoutParams(0, Ui.dp(this@DispatchActivity, 46), 1f))
        })

        if (remaining > 0) {
            root.addView(
                Ui.creamButton(this, "Tear Next Dispatch ($remaining left)") {
                    activeDispatchId = null
                    showNextOrEmpty()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)).apply {
                    topMargin = Ui.dp(this@DispatchActivity, 10)
                }
            )
        } else {
            root.addView(
                Ui.ghostButton(this, "Done", Ui.MUTED) { finish() },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@DispatchActivity, 6)
                }
            )
        }

        scroll.addView(root)
        setContentView(scroll)
        Ui.applyStatusBarInset(root)
    }

    companion object {
        const val EXTRA_DISPATCH_ID = "extra_dispatch_id"
    }
}
