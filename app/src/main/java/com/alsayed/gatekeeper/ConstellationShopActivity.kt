package com.alsayed.gatekeeper

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * متجر الكوكبات: كل كوكبة باسمها وسعرها بالمستوى اللي بتتفتح عنده.
 * إما توصل مستواها، أو تشتريها بدري بغبار النجوم.
 */
class ConstellationShopActivity : Activity() {

    private val obsidian = Color.parseColor("#07080A")
    private val obsidianSoft = Color.parseColor("#101208")
    private val gold = Color.parseColor("#DDB06A")
    private val cream = Color.parseColor("#F3EFE2")
    private val muted = Color.parseColor("#8E9487")
    private val hair = Color.parseColor("#2A2F26")

    private var listHost: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)

        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(obsidian, obsidianSoft, obsidian)
            )
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ConstellationShopActivity, 18), Ui.dp(this@ConstellationShopActivity, 16), Ui.dp(this@ConstellationShopActivity, 18), Ui.dp(this@ConstellationShopActivity, 10))
        }
        val back = VectorIconView(this, IconKind.CLOSE, muted, strokeDp = 2.0f).apply {
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                finish()
            }
        }
        top.addView(back, LinearLayout.LayoutParams(Ui.dp(this@ConstellationShopActivity, 22), Ui.dp(this@ConstellationShopActivity, 22)))
        top.addView(TextView(this).apply {
            text = "Constellations"
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(cream)
            setPadding(Ui.dp(this@ConstellationShopActivity, 12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply {
            text = "${SkyStore.stardust(this@ConstellationShopActivity)} stardust"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(gold)
        })
        column.addView(top)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ConstellationShopActivity, 22), Ui.dp(this@ConstellationShopActivity, 6), Ui.dp(this@ConstellationShopActivity, 22), Ui.dp(this@ConstellationShopActivity, 40))
        }
        body.addView(TextView(this).apply {
            text = "One session fills one star of your active constellation."
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(muted)
            setPadding(0, 0, 0, Ui.dp(this@ConstellationShopActivity, 18))
        })
        listHost = body
        scroll.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        column.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
        Ui.applyStatusBarInset(root)
        renderList()
    }

    override fun onResume() {
        super.onResume()
        renderList()
    }

    private fun renderList() {
        val body = listHost ?: return
        body.removeAllViews()
        val balance = SkyStore.stardust(this)
        val level = SkyStore.levelFor(balance)
        val activeId = SkyStore.activeId(this)
        Constellations.ALL.forEachIndexed { index, def ->
            val owned = SkyStore.isOwned(this, def)
            val completed = SkyStore.isCompleted(this, def.id)
            val filled = if (completed) def.starCount else SkyStore.filledCount(this, def.id)
            val isActive = def.id == activeId && !completed
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(0, Ui.dp(this@ConstellationShopActivity, 16), 0, Ui.dp(this@ConstellationShopActivity, 16))
                setOnClickListener { onRowTapped(def, owned, completed) }
            }
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@ConstellationShopActivity).apply {
                    text = def.name
                    typeface = Ui.SERIF
                    textSize = 19f
                    setTextColor(if (owned || completed) cream else Color.parseColor("#B9BDB2"))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@ConstellationShopActivity).apply {
                    text = when {
                        completed -> "In your sky"
                        isActive -> "Filling $filled/${def.starCount}"
                        owned -> "Ready"
                        else -> "${def.price} stardust"
                    }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(if (completed || isActive) gold else muted)
                })
            })
            row.addView(TextView(this).apply {
                text = when {
                    completed -> "Complete \u00B7 ${def.starCount} stars"
                    owned -> "Owned \u00B7 tap to make it active"
                    level >= def.levelGate -> "Unlocked at level ${def.levelGate}"
                    else -> "Level ${def.levelGate} \u00B7 or buy early"
                }
                typeface = Ui.SANS
                textSize = 11f
                setTextColor(muted)
                setPadding(0, Ui.dp(this@ConstellationShopActivity, 4), 0, 0)
            })
            body.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            if (index < Constellations.ALL.lastIndex) {
                body.addView(View(this).apply { setBackgroundColor(hair) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
            }
        }
    }

    private fun onRowTapped(def: ConstellationDef, owned: Boolean, completed: Boolean) {
        IconAnim.tapBounce(window.decorView)
        if (completed) {
            Toast.makeText(this, "${def.name} is already in your sky.", Toast.LENGTH_SHORT).show()
            return
        }
        if (owned) {
            SkyStore.setActive(this, def.id)
            Toast.makeText(this, "${def.name} is now active.", Toast.LENGTH_SHORT).show()
            renderList()
            return
        }
        val balance = SkyStore.stardust(this)
        if (balance < def.price) {
            Toast.makeText(this, "Not enough stardust yet.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(def.name)
            .setMessage("Buy it early for ${def.price} stardust? It unlocks for free at level ${def.levelGate}.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Buy") { _, _ ->
                if (SkyStore.purchase(this, def)) {
                    SkyStore.setActive(this, def.id)
                    Toast.makeText(this, "${def.name} is in your sky.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Not enough stardust yet.", Toast.LENGTH_SHORT).show()
                }
                renderList()
            }
            .show()
    }
}
