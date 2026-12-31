package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The sky: a dark panel in the app's palette with the stars you have gathered,
 * the constellations you finished, and the one filling up.
 */
class SkyActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var levelUpOverlay: View? = null

    private val obsidian = Color.parseColor("#07080A")
    private val obsidianSoft = Color.parseColor("#101208")
    private val gold = Color.parseColor("#DDB06A")
    private val cream = Color.parseColor("#F3EFE2")
    private val muted = Color.parseColor("#8E9487")
    private val hair = Color.parseColor("#242A21")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        SkyStore.syncLevelUnlocks(this)
        val stars = SkyStore.stars(this)
        val shapes = SkyStore.shapes(this)
        val stardust = SkyStore.stardust(this)
        val (level, inLevel, need) = SkyStore.levelProgress(stardust)
        val title = SkyStore.titleFor(level)
        val activeId = SkyStore.activeId(this)
        val activeDef = Constellations.byId(activeId)
        val activeFilled = if (activeDef != null) SkyStore.filledCount(this, activeDef.id) else 0
        val activeDone = activeDef != null && SkyStore.isCompleted(this, activeDef.id)
        val completedCount = SkyStore.completedIds(this).size

        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(obsidian, obsidianSoft, obsidian)
            )
        }
        this.root = root

        root.addView(
            LottieViews.view(this, R.raw.starry, loop = true, alphaValue = 0.16f),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val sky = SkyView(this).apply { setSky(stars, shapes) }
        root.addView(
            sky,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SkyActivity, 20), Ui.dp(this@SkyActivity, 16), Ui.dp(this@SkyActivity, 20), 0)
        }
        val back = VectorIconView(this, IconKind.CLOSE, muted, strokeDp = 2.0f).apply {
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                finish()
            }
        }
        top.addView(back, LinearLayout.LayoutParams(Ui.dp(this@SkyActivity, 22), Ui.dp(this@SkyActivity, 22)))
        top.addView(Ui.capsLabel(this, "NIGHT SKY", muted, 10.5f).apply {
            setPadding(Ui.dp(this@SkyActivity, 14), 0, 0, 0)
            letterSpacing = 0.18f
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply {
            text = if (completedCount == 0) "${stars.size} stars" else "$completedCount constellations"
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(muted)
        })
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Bottom panel: one accent, thin hairlines, plenty of space.
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#E607080A"), obsidian)
            )
            setPadding(Ui.dp(this@SkyActivity, 24), Ui.dp(this@SkyActivity, 44), Ui.dp(this@SkyActivity, 24), Ui.dp(this@SkyActivity, 26))
        }
        panel.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            addView(LinearLayout(this@SkyActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@SkyActivity).apply {
                    text = "$level"
                    typeface = Ui.SERIF
                    textSize = 44f
                    setTextColor(cream)
                })
                addView(TextView(this@SkyActivity).apply {
                    text = title
                    typeface = Ui.SANS
                    textSize = 12.5f
                    letterSpacing = 0.08f
                    setTextColor(gold)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(LinearLayout(this@SkyActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                addView(TextView(this@SkyActivity).apply {
                    text = "$stardust"
                    typeface = Ui.SERIF
                    textSize = 22f
                    fontFeatureSettings = "tnum"
                    setTextColor(gold)
                    gravity = Gravity.END
                })
                addView(TextView(this@SkyActivity).apply {
                    text = "STARDUST"
                    typeface = Ui.SANS
                    textSize = 9.5f
                    letterSpacing = 0.16f
                    setTextColor(muted)
                    gravity = Gravity.END
                })
            })
        })
        panel.addView(progressBar(inLevel, need), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = Ui.dp(this@SkyActivity, 16)
        })
        panel.addView(TextView(this).apply {
            text = "${need - inLevel} to level ${level + 1}"
            typeface = Ui.SANS
            textSize = 10.5f
            setTextColor(muted)
            setPadding(0, Ui.dp(this@SkyActivity, 8), 0, 0)
        })

        panel.addView(View(this).apply { setBackgroundColor(hair) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = Ui.dp(this@SkyActivity, 18)
        })

        val activeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(0, Ui.dp(this@SkyActivity, 16), 0, 0)
            setOnClickListener {
                IconAnim.tapBounce(this)
                startActivity(Intent(this@SkyActivity, ConstellationShopActivity::class.java))
            }
        }
        activeRow.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.capsLabel(this@SkyActivity, "ACTIVE CONSTELLATION", muted, 9.5f).apply {
                letterSpacing = 0.16f
            })
            addView(TextView(this).apply {
                text = when {
                    activeDef == null -> "Choose one"
                    activeDone -> "${activeDef.name} \u00B7 complete"
                    else -> "${activeDef.name} \u00B7 $activeFilled of ${activeDef.starCount}"
                }
                typeface = Ui.SERIF
                textSize = 17f
                setTextColor(if (activeDef == null) muted else cream)
                setPadding(0, Ui.dp(this@SkyActivity, 5), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        activeRow.addView(TextView(this).apply {
            text = "CONSTELLATIONS"
            typeface = Ui.SANS_MEDIUM
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(gold)
        })
        panel.addView(activeRow)

        root.addView(
            panel,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                bottomMargin = Ui.dp(this@SkyActivity, 10)
            }
        )

        setContentView(root)
        Ui.applyStatusBarInset(root)

        val lastSeen = Prefs.skyLastLevelSeen(this)
        if (level > lastSeen && lastSeen > 0) {
            showLevelUp(level, title)
        } else if (lastSeen < level) {
            Prefs.setSkyLastLevelSeen(this, level)
        }
    }

    private fun progressBar(inLevel: Int, need: Int): View {
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ColorDrawable(Color.parseColor("#2A2F26"))
            clipToOutline = true
        }
        val ratio = if (need <= 0) 0f else (inLevel.toFloat() / need.toFloat()).coerceIn(0f, 1f)
        if (ratio > 0f) {
            track.addView(View(this).apply { setBackgroundColor(gold) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, ratio))
        }
        if (ratio < 1f) {
            track.addView(View(this), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - ratio))
        }
        return track
    }

    /** The constellation forms once, then the sky goes quiet again. */
    private fun showLevelUp(level: Int, title: String) {
        val overlay = FrameLayout(this).apply {
            background = ColorDrawable(Color.argb(150, 7, 8, 10))
            isClickable = true
        }
        overlay.addView(
            LottieViews.view(this, R.raw.constellation, loop = false, alphaValue = 0.95f),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@SkyActivity, 280), Gravity.CENTER)
        )
        overlay.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(TextView(this@SkyActivity).apply {
                text = "Level $level"
                typeface = Ui.SERIF
                textSize = 34f
                setTextColor(cream)
                gravity = Gravity.CENTER
            })
            addView(TextView(this@SkyActivity).apply {
                text = title
                typeface = Ui.SANS
                textSize = 12f
                letterSpacing = 0.14f
                setTextColor(gold)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@SkyActivity, 6), 0, 0)
            })
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        rootAdd(overlay)
        levelUpOverlay = overlay
        Prefs.setSkyLastLevelSeen(this, level)
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(260L).start()
        handler.postDelayed({
            overlay.animate().alpha(0f).setDuration(420L).withEndAction {
                rootRemove(overlay)
                levelUpOverlay = null
            }.start()
        }, 3000L)
    }

    private fun rootAdd(view: View) {
        root?.addView(
            view,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
    }

    private fun rootRemove(view: View) {
        (view.parent as? ViewGroup)?.removeView(view)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        levelUpOverlay = null
        super.onDestroy()
    }
}
