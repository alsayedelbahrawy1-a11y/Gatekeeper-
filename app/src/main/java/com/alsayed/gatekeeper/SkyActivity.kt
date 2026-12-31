package com.alsayed.gatekeeper

import android.app.Activity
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable

/**
 * سماء النجوم: لوحة غامقة بلون التطبيق، النجوم اللي اتجمّعت، والمستوى واللقب وغبار النجوم.
 * الخلفية المتحركة (starry) ورا السما بشفافية خفيفة، والكونستيليشن بيتعرض لحظة الترقية.
 */
class SkyActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var levelUpOverlay: View? = null

    private val obsidian = Color.parseColor("#07080A")
    private val obsidianSoft = Color.parseColor("#101208")
    private val gold = Color.parseColor("#DDB06A")
    private val cream = Color.parseColor("#F3EFE2")
    private val muted = Color.parseColor("#9AA08F")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)

        val stars = SkyStore.stars(this)
        val stardust = SkyStore.stardust(this)
        val (level, inLevel, need) = SkyStore.levelProgress(stardust)
        val title = SkyStore.titleFor(level)

        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(obsidian, obsidianSoft, obsidian)
            )
        }
        this.root = root

        val starry = LottieAnimationView(this).apply {
            setAnimation(R.raw.starry)
            repeatCount = LottieDrawable.INFINITE
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.20f
            playAnimation()
        }
        root.addView(
            starry,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val sky = SkyView(this).apply {
            setStars(stars)
        }
        root.addView(
            sky,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // شريط علوي: رجوع + اسم الشاشة + شارة المستوى.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SkyActivity, 16), Ui.dp(this@SkyActivity, 14), Ui.dp(this@SkyActivity, 16), Ui.dp(this@SkyActivity, 8))
        }
        val back = VectorIconView(this, IconKind.CLOSE, muted, strokeDp = 2.0f).apply {
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                finish()
            }
        }
        top.addView(back, LinearLayout.LayoutParams(Ui.dp(this@SkyActivity, 22), Ui.dp(this@SkyActivity, 22)))
        top.addView(TextView(this).apply {
            text = "Night Sky"
            typeface = Ui.SERIF
            textSize = 20f
            setTextColor(cream)
            setPadding(Ui.dp(this@SkyActivity, 12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(levelBadge(level, title))
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // بطاقة الحالة تحت: المستوى واللقب والغبار والتقدّم للمستوى اللي بعده.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(Color.parseColor("#1A1D15"), Ui.dpf(this@SkyActivity, 24f), Color.parseColor("#2C3126"), Ui.dp(this@SkyActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@SkyActivity, 18), Ui.dp(this@SkyActivity, 16), Ui.dp(this@SkyActivity, 18), Ui.dp(this@SkyActivity, 16))
        }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@SkyActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@SkyActivity).apply {
                    text = "Level $level"
                    typeface = Ui.SERIF
                    textSize = 26f
                    setTextColor(cream)
                })
                addView(TextView(this@SkyActivity).apply {
                    text = title
                    typeface = Ui.SERIF
                    textSize = 16f
                    setTextColor(gold)
                    setPadding(0, Ui.dp(this@SkyActivity, 2), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(LinearLayout(this@SkyActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                addView(TextView(this@SkyActivity).apply {
                    text = "$stardust"
                    typeface = Ui.SERIF
                    textSize = 24f
                    fontFeatureSettings = "tnum"
                    setTextColor(gold)
                    gravity = Gravity.END
                })
                addView(TextView(this@SkyActivity).apply {
                    text = "stardust"
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(muted)
                    gravity = Gravity.END
                })
            })
        })
        card.addView(progressBar(inLevel, need), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@SkyActivity, 4)).apply {
            topMargin = Ui.dp(this@SkyActivity, 12)
        })
        card.addView(TextView(this).apply {
            text = "${need - inLevel} to Level ${level + 1}"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(muted)
            setPadding(0, Ui.dp(this@SkyActivity, 7), 0, 0)
        })
        card.addView(Ui.divider(this, 12))
        card.addView(TextView(this).apply {
            text = if (stars.isEmpty()) {
                "No stars yet. Finish a focus session and one appears here."
            } else {
                "${stars.size} stars \u00B7 last one ${Ui.formatDuration(stars.last().minutes)}"
            }
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(muted)
        })
        root.addView(
            card,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(Ui.dp(this@SkyActivity, 16), 0, Ui.dp(this@SkyActivity, 16), Ui.dp(this@SkyActivity, 22))
            }
        )

        setContentView(root)
        Ui.applyStatusBarInset(root)

        // لحظة الترقية: لو المستوى طلع ومحدش شافه لسه، الكونستيليشن بيتكوّن مرة واحدة.
        val lastSeen = Prefs.skyLastLevelSeen(this)
        if (level > lastSeen && lastSeen > 0) {
            showLevelUp(level, title)
        } else if (lastSeen < level) {
            Prefs.setSkyLastLevelSeen(this, level)
        }
    }

    private fun levelBadge(level: Int, title: String): TextView {
        return TextView(this).apply {
            text = "$level \u00B7 $title"
            typeface = Ui.SANS_MEDIUM
            textSize = 11f
            setTextColor(gold)
            background = Ui.roundRect(Color.parseColor("#1F2218"), Ui.dpf(this@SkyActivity, 99f), Color.parseColor("#3A4030"), Ui.dp(this@SkyActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@SkyActivity, 11), Ui.dp(this@SkyActivity, 5), Ui.dp(this@SkyActivity, 11), Ui.dp(this@SkyActivity, 5))
        }
    }

    private fun progressBar(inLevel: Int, need: Int): View {
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Color.parseColor("#242A21"), Ui.dpf(this@SkyActivity, 3f))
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

    /** الكونستيليشن بيتكوّن فوق السما، وتحته سطر المستوى الجديد. */
    private fun showLevelUp(level: Int, title: String) {
        val overlay = FrameLayout(this).apply {
            background = ColorDrawable(Color.argb(150, 7, 8, 10))
            isClickable = true
        }
        val constellation = LottieAnimationView(this).apply {
            setAnimation(R.raw.constellation)
            repeatCount = 0
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.95f
            playAnimation()
        }
        overlay.addView(
            constellation,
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
                typeface = Ui.SERIF
                textSize = 19f
                setTextColor(gold)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@SkyActivity, 4), 0, 0)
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
