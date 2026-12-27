package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * شاشة الحجب: بتظهر لما وقت التطبيق يخلص.
 * المستخدم بيكتب سببه ويبعت للمراجعة للـGatekeeper، أو يقفل ويرجع.
 */
class BlockActivity : Activity() {

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_LABEL = "extra_label"

        @Volatile
        var visible: Boolean = false
    }

    private var pkg: String = ""
    private var label: String = ""

    private lateinit var reasonInput: EditText
    private lateinit var answerView: TextView
    private lateinit var sendButton: Button
    private lateinit var closeButton: Button

    private val colorBg = Color.parseColor("#0B0F14")
    private val colorCard = Color.parseColor("#131A22")
    private val colorText = Color.parseColor("#E5E7EB")
    private val colorMuted = Color.parseColor("#94A3B8")
    private val colorAccent = Color.parseColor("#34D399")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        visible = true
        pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: ""
        label = intent.getStringExtra(EXTRA_LABEL) ?: pkg
        setContentView(buildUi())
    }

    override fun onDestroy() {
        visible = false
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildUi(): ScrollView {
        // الـroot جوّه ScrollView عشان الزراير متختفيش ورا الكيبورد على الشاشات الصغيرة.
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(colorBg)
        scroll.isFillViewport = true

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(dp(22), dp(48), dp(22), dp(32))
        scroll.addView(root)

        val badge = TextView(this)
        badge.text = "وقت " + label + " خلص"
        badge.setTextColor(colorText)
        badge.textSize = 24f
        badge.setTypeface(null, Typeface.BOLD)
        badge.gravity = Gravity.CENTER
        root.addView(badge)

        val used = Prefs.usageMinutesToday(this, pkg)
        val limit = Prefs.limitMinutes(this, pkg)
        val stats = TextView(this)
        stats.text = "استخدمت " + used + " من " + limit + " دقيقة النهاردة"
        stats.setTextColor(colorMuted)
        stats.textSize = 14f
        stats.gravity = Gravity.CENTER
        stats.setPadding(0, dp(8), 0, dp(24))
        root.addView(stats)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundColor(colorCard)
        card.setPadding(dp(16), dp(16), dp(16), dp(16))

        val question = TextView(this)
        question.text = "عايز تكمّل؟ اكتب السبب للـGatekeeper وهو اللي يقرر."
        question.setTextColor(colorText)
        question.textSize = 15f
        card.addView(question)

        reasonInput = EditText(this)
        reasonInput.hint = "مثال: عندي مكالمة شغل مهمة"
        reasonInput.setHintTextColor(colorMuted)
        reasonInput.setTextColor(colorText)
        reasonInput.textSize = 15f
        reasonInput.minLines = 2
        reasonInput.backgroundTintList = ColorStateList.valueOf(colorAccent)
        val reasonParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        reasonParams.topMargin = dp(10)
        card.addView(reasonInput, reasonParams)

        sendButton = Button(this)
        sendButton.text = "إرسال للمراجعة"
        sendButton.setTextColor(Color.parseColor("#0B0F14"))
        sendButton.backgroundTintList = ColorStateList.valueOf(colorAccent)
        sendButton.setOnClickListener { sendForReview() }
        val sendParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        sendParams.topMargin = dp(14)
        card.addView(sendButton, sendParams)

        closeButton = Button(this)
        closeButton.text = "خلاص هقفل"
        closeButton.setTextColor(colorText)
        closeButton.setOnClickListener { closeAndGoHome() }
        val closeParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        closeParams.topMargin = dp(6)
        card.addView(closeButton, closeParams)

        answerView = TextView(this)
        answerView.setTextColor(colorMuted)
        answerView.textSize = 14f
        answerView.setPadding(0, dp(14), 0, 0)
        card.addView(answerView)

        val cardParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardParams.topMargin = dp(8)
        root.addView(card, cardParams)

        val note = TextView(this)
        note.text = "القرار مش بنمره على سيرفر — المفتاح والبيانات على جهازك."
        note.setTextColor(colorMuted)
        note.textSize = 12f
        note.gravity = Gravity.CENTER
        note.setPadding(0, dp(20), 0, 0)
        root.addView(note)

        return scroll
    }

    private fun sendForReview() {
        val reason = reasonInput.text.toString().trim()
        if (reason.isEmpty()) {
            answerView.setTextColor(colorMuted)
            answerView.text = "اكتب سببك الأول."
            return
        }

        sendButton.isEnabled = false
        closeButton.isEnabled = false
        answerView.setTextColor(colorMuted)
        answerView.text = "الـGatekeeper بيفكر..."

        val used = Prefs.usageMinutesToday(this, pkg)
        val limit = Prefs.limitMinutes(this, pkg)
        val key = Prefs.apiKey(this)

        Thread {
            val verdict = GeminiClient.review(key, label, used, limit, reason)
            runOnUiThread {
                answerView.setTextColor(if (verdict.pass) colorAccent else colorText)
                answerView.text = verdict.message
                sendButton.isEnabled = true
                closeButton.isEnabled = true
                if (verdict.pass) {
                    val until = System.currentTimeMillis() + verdict.minutes * 60_000L
                    Prefs.setExpiry(this, pkg, until)
                    // أول ما نوافق، بنجدول الطرد مع نهاية المدة قبل ما الشاشة تقفل.
                    GatekeeperService.instance?.scheduleKickout(pkg)
                    answerView.postDelayed({ finish() }, 2000L)
                }
            }
        }.start()
    }

    private fun closeAndGoHome() {
        try {
            val home = Intent(Intent.ACTION_MAIN)
            home.addCategory(Intent.CATEGORY_HOME)
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(home)
        } catch (e: Exception) {
            // لو مفيش launcher، نقفل الشاشة وبس.
        }
        finish()
    }
}
