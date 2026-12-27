package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * شاشة الحجب: بتظهر كل مرة تفتح تطبيق مقيد.
 * المستخدم بيكتب سببه ويبعته للمراجعة للـGatekeeper:
 *  - PASS: بيديه نافذة فتح بالدقايق، وبعدها زرار «افتح التطبيق».
 *  - HOLD: بيرجّعه للشاشة الرئيسية.
 * أول ما النافذة تخلص، الخدمة بتطرده بره التطبيق وأول فتح بعده بيرجع هنا تاني.
 */
class BlockActivity : Activity() {

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_LABEL = "extra_label"

        /** الدقايق الافتراضية لو الـGatekeeper وافق من غير رقم. */
        const val DEFAULT_UNLOCK_MINUTES = 5

        @Volatile
        var visible: Boolean = false
    }

    private var pkg: String = ""
    private var label: String = ""
    private var busy: Boolean = false

    private lateinit var reasonInput: EditText
    private lateinit var answerView: TextView
    private lateinit var sendButton: Button
    private lateinit var openButton: Button
    private lateinit var closeButton: Button

    private val colorBg = Color.parseColor("#0B0F14")
    private val colorCard = Color.parseColor("#131A22")
    private val colorText = Color.parseColor("#E5E7EB")
    private val colorMuted = Color.parseColor("#94A3B8")
    private val colorAccent = Color.parseColor("#34D399")
    private val colorWarn = Color.parseColor("#FCA5A5")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readExtras(intent)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        visible = true
    }

    override fun onPause() {
        // لو الشاشة اتخبت (رجعت للتطبيق أو للرئيسية) الخدمة لازم ترجع تحمي.
        visible = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // شاشة واحدة بس (singleInstance): لو جالها تطبيق تاني بنعيد بناء الواجهة عليه.
        if (intent == null) return
        setIntent(intent)
        readExtras(intent)
        setContentView(buildUi())
    }

    private fun readExtras(source: Intent) {
        pkg = source.getStringExtra(EXTRA_PACKAGE) ?: ""
        val passed = source.getStringExtra(EXTRA_LABEL) ?: ""
        label = passed.ifBlank { pkg }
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
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(22), dp(44), dp(22), dp(32))
        scroll.addView(root)

        val badge = TextView(this)
        badge.text = "🛡️ " + label + " مقفول"
        badge.setTextColor(colorText)
        badge.textSize = 24f
        badge.setTypeface(null, Typeface.BOLD)
        badge.gravity = Gravity.CENTER
        root.addView(badge)

        val used = Prefs.usageMinutesToday(this, pkg)
        val stats = TextView(this)
        stats.text = if (used > 0) {
            "الحارس بيفتح التطبيق بس لما يوافق على سببك. النهاردة خدت " + used + " دقيقة."
        } else {
            "الحارس بيفتح التطبيق بس لما يوافق على سببك."
        }
        stats.setTextColor(colorMuted)
        stats.textSize = 14f
        stats.gravity = Gravity.CENTER
        stats.setPadding(0, dp(8), 0, dp(22))
        root.addView(stats)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.layoutDirection = View.LAYOUT_DIRECTION_RTL
        card.setBackgroundColor(colorCard)
        card.setPadding(dp(16), dp(16), dp(16), dp(16))

        val question = TextView(this)
        question.text = "عايز تفتحه ليه؟ اكتب السبب بوضوح للـGatekeeper. لو وافق هيديك دقايق " +
            "تكمّل بيها، ولو قال استنى هيرجّعك للشاشة الرئيسية."
        question.setTextColor(colorText)
        question.textSize = 15f
        card.addView(question)

        reasonInput = EditText(this)
        reasonInput.hint = "مثال: عندي مكالمة شغل مهمة"
        reasonInput.setHintTextColor(colorMuted)
        reasonInput.setTextColor(colorText)
        reasonInput.textSize = 15f
        reasonInput.minLines = 3
        reasonInput.gravity = Gravity.TOP or Gravity.START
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

        openButton = Button(this)
        openButton.text = "افتح " + label
        openButton.setTextColor(Color.parseColor("#0B0F14"))
        openButton.backgroundTintList = ColorStateList.valueOf(colorAccent)
        openButton.visibility = View.GONE
        openButton.setOnClickListener { openTargetApp() }
        val openParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        openParams.topMargin = dp(14)
        card.addView(openButton, openParams)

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
        if (busy) return
        val reason = reasonInput.text.toString().trim()
        if (reason.isEmpty()) {
            answerView.setTextColor(colorMuted)
            answerView.text = "اكتب سببك الأول."
            return
        }

        busy = true
        sendButton.isEnabled = false
        closeButton.isEnabled = false
        answerView.setTextColor(colorMuted)
        answerView.text = "الـGatekeeper بيفكر..."

        val used = Prefs.usageMinutesToday(this, pkg)
        val key = Prefs.apiKey(this)
        val appContext = applicationContext

        Thread {
            val verdict = GeminiClient.review(appContext, key, label, used, reason)
            runOnUiThread {
                busy = false
                sendButton.isEnabled = true
                closeButton.isEnabled = true

                if (verdict.pass) {
                    val granted = if (verdict.minutes > 0) verdict.minutes else DEFAULT_UNLOCK_MINUTES
                    Prefs.setExpiry(this, pkg, granted)
                    GatekeeperService.instance?.onUnlockGranted(pkg)

                    answerView.setTextColor(colorAccent)
                    answerView.text = verdict.message + "\n\nمفتوح " + granted + " دقيقة — اضغط «افتح " + label + "»."
                    reasonInput.visibility = View.GONE
                    sendButton.visibility = View.GONE
                    openButton.visibility = View.VISIBLE
                } else {
                    answerView.setTextColor(colorWarn)
                    answerView.text = verdict.message + "\n\nهيرجّعك للشاشة الرئيسية..."
                    answerView.postDelayed({ closeAndGoHome() }, 2500L)
                }
            }
        }.start()
    }

    private fun openTargetApp() {
        if (pkg.isEmpty()) {
            closeAndGoHome()
            return
        }
        // لازم نعلّم إن الشاشة اتقفلت قبل ما نفتح التطبيق، عشان الخدمة متحجبهوش تاني.
        visible = false
        try {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
            } else {
                answerView.setTextColor(colorWarn)
                answerView.text = "مش قادر أفتح التطبيق ده — افتحه من الشاشة الرئيسية."
                visible = true
                return
            }
        } catch (e: Exception) {
            answerView.setTextColor(colorWarn)
            answerView.text = "مش قادر أفتح التطبيق ده — افتحه من الشاشة الرئيسية."
            visible = true
            return
        }
        finish()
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        closeAndGoHome()
    }
}
