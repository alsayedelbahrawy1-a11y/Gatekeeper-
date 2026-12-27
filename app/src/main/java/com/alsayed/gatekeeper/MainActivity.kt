package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        /** بصمة النسخة: بتتكتب في اللوج وبتظهر في شاشة التطبيق. */
        const val BUILD_TAG = "gatekeeper-1.4-model-resolution"
    }

    private val selectedPackages = mutableSetOf<String>()
    private lateinit var appsContainer: LinearLayout
    private lateinit var appsTitle: TextView
    private lateinit var statusText: TextView
    private lateinit var apiInput: EditText
    private lateinit var batteryNote: TextView
    private lateinit var batteryButton: Button
    private var allApps: List<Pair<String, String>> = emptyList()
    private var query: String = ""

    /**
     * أسماء عربية للبحث: "يوتيوب" تلاقي youtube، وهكذا.
     * مفتاح = اللي ممكن يكتبه، قيمة = جزء من اسم الباكدج الإنجليزي.
     */
    private val searchAliases = mapOf(
        "يوتيوب" to "youtube",
        "يوتوب" to "youtube",
        "واتساب" to "whatsapp",
        "واتس" to "whatsapp",
        "انستجرام" to "instagram",
        "انستا" to "instagram",
        "فيسبوك" to "facebook",
        "فيس" to "facebook",
        "تيك توك" to "tiktok",
        "تيكتوك" to "tiktok",
        "سناب" to "snapchat",
        "تويتر" to "twitter",
        "تلجرام" to "telegram",
        "تليجرام" to "telegram",
        "تلغرام" to "telegram",
        "جيميل" to "gmail",
        "خريطة" to "maps",
        "خرايط" to "maps",
        "نتفلكس" to "netflix",
        "سبوتيفاي" to "spotify",
        "بلاي ستور" to "vending",
        "شات جي بي تي" to "chatgpt"
    )

    private val colorBg = Color.parseColor("#0B0F14")
    private val colorCard = Color.parseColor("#131A22")
    private val colorText = Color.parseColor("#E5E7EB")
    private val colorMuted = Color.parseColor("#94A3B8")
    private val colorAccent = Color.parseColor("#34D399")
    private val colorWarn = Color.parseColor("#FCA5A5")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i("Gatekeeper", "build " + BUILD_TAG)
        selectedPackages.addAll(Prefs.blockedPackages(this))
        allApps = loadApps()
        setContentView(buildUi())
        renderApps("")
    }

    override fun onResume() {
        super.onResume()
        val on = isServiceEnabled()
        statusText.text = if (on) {
            "الحماية شغالة ✅"
        } else {
            "الحماية مقفولة ❌ — اضغط الزرار ده وفعّل «حارس التطبيقات» من إعدادات إمكانية الوصول"
        }
        statusText.setTextColor(if (on) colorAccent else colorWarn)

        // سامسونج بيقفل التطبيقات في الخلفية، فلازم البطارية تبقى Unrestricted عشان المؤقت يعيش.
        val unrestricted = batteryUnrestricted()
        batteryNote.visibility = if (unrestricted) View.GONE else View.VISIBLE
        batteryButton.visibility = if (unrestricted) View.GONE else View.VISIBLE
        batteryNote.text = if (unrestricted) {
            "البطارية: Unrestricted ✅ — المؤقت مش هيتقفل في الخلفية."
        } else {
            "البطارية لسه متحسّنة (Optimized) — سامسونج بيقفل التطبيق في الخلفية والمؤقت بيقف، فالتطبيق مش هيطردك في وقته."
        }
        batteryNote.setTextColor(if (unrestricted) colorAccent else colorWarn)

        // نوافذ الفتح بتتغيّر مع الوقت، فبنعيد رسم القائمة كل مرة نرجع للتطبيق.
        if (::appsContainer.isInitialized) renderApps(query)
    }

    // ---------------- الواجهة ----------------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildUi(): ScrollView {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(colorBg)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(20), dp(24), dp(20), dp(32))
        scroll.addView(root)

        val header = TextView(this)
        header.text = "حارس التطبيقات"
        header.setTextColor(colorText)
        header.textSize = 26f
        header.setTypeface(null, Typeface.BOLD)
        root.addView(header)

        val sub = TextView(this)
        sub.text = "التطبيقات اللي تعلّم عليها مقفولة من الأول: كل مرة تفتحها تطلعلك شاشة الحارس، " +
            "ولو وافق على سببك بيديك دقايق تكمّل بيها، وأول ما الدقايق تخلص بيتقفل تاني."
        sub.setTextColor(colorMuted)
        sub.textSize = 14f
        sub.setPadding(0, dp(6), 0, dp(6))
        root.addView(sub)

        val version = TextView(this)
        version.text = "نسخة 1.4"
        version.setTextColor(colorMuted)
        version.textSize = 11f
        version.setPadding(0, 0, 0, dp(12))
        root.addView(version)

        // ---- status card ----
        val statusCard = LinearLayout(this)
        statusCard.orientation = LinearLayout.VERTICAL
        statusCard.setBackgroundColor(colorCard)
        statusCard.setPadding(dp(16), dp(16), dp(16), dp(16))

        statusText = TextView(this)
        statusText.setTextColor(colorWarn)
        statusText.textSize = 14f
        statusCard.addView(statusText)

        val openSettings = Button(this)
        openSettings.text = "افتح إعدادات إمكانية الوصول"
        openSettings.setTextColor(Color.parseColor("#0B0F14"))
        openSettings.backgroundTintList = ColorStateList.valueOf(colorAccent)
        openSettings.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "مش قادر أفتح الإعدادات", Toast.LENGTH_SHORT).show()
            }
        }
        val openParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        openParams.topMargin = dp(12)
        statusCard.addView(openSettings, openParams)

        batteryNote = TextView(this)
        batteryNote.setTextColor(colorWarn)
        batteryNote.textSize = 12f
        batteryNote.setPadding(0, dp(12), 0, 0)
        statusCard.addView(batteryNote)

        batteryButton = Button(this)
        batteryButton.text = "افتح إعدادات البطارية وخليها Unrestricted"
        batteryButton.setTextColor(Color.parseColor("#0B0F14"))
        batteryButton.backgroundTintList = ColorStateList.valueOf(colorAccent)
        batteryButton.setOnClickListener { openBatterySettings() }
        val batteryParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        batteryParams.topMargin = dp(8)
        statusCard.addView(batteryButton, batteryParams)

        val cardParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardParams.topMargin = dp(16)
        root.addView(statusCard, cardParams)

        // ---- api card ----
        val apiCard = LinearLayout(this)
        apiCard.orientation = LinearLayout.VERTICAL
        apiCard.setBackgroundColor(colorCard)
        apiCard.setPadding(dp(16), dp(16), dp(16), dp(16))

        val apiLabel = TextView(this)
        apiLabel.text = "مفتاح Gemini API"
        apiLabel.setTextColor(colorText)
        apiLabel.textSize = 15f
        apiLabel.setTypeface(null, Typeface.BOLD)
        apiCard.addView(apiLabel)

        val apiHint = TextView(this)
        apiHint.text = "من aistudio.google.com/apikey — بيتحفظ على جهازك بس، ومش موجود في كود التطبيق."
        apiHint.setTextColor(colorMuted)
        apiHint.textSize = 12f
        apiHint.setPadding(0, dp(4), 0, dp(8))
        apiCard.addView(apiHint)

        apiInput = EditText(this)
        apiInput.hint = "AIza..."
        apiInput.setText(Prefs.apiKey(this))
        apiInput.setTextColor(colorText)
        apiInput.setHintTextColor(colorMuted)
        apiInput.textSize = 14f
        apiInput.inputType = InputType.TYPE_CLASS_TEXT
        apiInput.backgroundTintList = ColorStateList.valueOf(colorAccent)
        apiCard.addView(apiInput)

        val saveKey = Button(this)
        saveKey.text = "احفظ المفتاح"
        saveKey.setTextColor(Color.parseColor("#0B0F14"))
        saveKey.backgroundTintList = ColorStateList.valueOf(colorAccent)
        saveKey.setOnClickListener {
            val key = apiInput.text.toString().trim()
            Prefs.setApiKey(this, key)
            Toast.makeText(
                this,
                if (key.isEmpty()) "اتمسح المفتاح — هشتغل بقواعد محلية" else "اتحفظ المفتاح",
                Toast.LENGTH_SHORT
            ).show()
        }
        val saveParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        saveParams.topMargin = dp(10)
        apiCard.addView(saveKey, saveParams)

        root.addView(apiCard, cardParams)

        // ---- apps ----
        appsTitle = TextView(this)
        appsTitle.text = "اختر التطبيقات المقيدة (${selectedPackages.size})"
        appsTitle.setTextColor(colorText)
        appsTitle.textSize = 16f
        appsTitle.setTypeface(null, Typeface.BOLD)
        appsTitle.setPadding(0, dp(20), 0, dp(8))
        root.addView(appsTitle)

        val searchInput = EditText(this)
        searchInput.hint = "دوّر على تطبيق..."
        searchInput.setHintTextColor(colorMuted)
        searchInput.setTextColor(colorText)
        searchInput.textSize = 14f
        searchInput.backgroundTintList = ColorStateList.valueOf(colorAccent)
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderApps(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        root.addView(searchInput)

        val hint = TextView(this)
        hint.text = "كل تطبيق متعلم عليه مقفول من الأول. لو فيه نافذة فتح شغالة بتظهر جنبه بالدقايق الباقية."
        hint.setTextColor(colorMuted)
        hint.textSize = 12f
        hint.setPadding(0, dp(8), 0, dp(4))
        root.addView(hint)

        appsContainer = LinearLayout(this)
        appsContainer.orientation = LinearLayout.VERTICAL
        root.addView(appsContainer, cardParams)

        return scroll
    }

    private fun renderApps(text: String) {
        query = text
        appsContainer.removeAllViews()
        val q = query.trim().lowercase()
        val shown = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter { matches(it, q) }
        }

        if (shown.isEmpty()) {
            val empty = TextView(this)
            empty.text = "مفيش تطبيقات بالاسم ده."
            empty.setTextColor(colorMuted)
            empty.textSize = 14f
            appsContainer.addView(empty)
            return
        }

        for (app in shown) {
            val pkg = app.first
            val label = app.second

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(2), 0, dp(2))

            val cb = CheckBox(this)
            cb.text = label
            cb.setTextColor(colorText)
            cb.textSize = 15f
            cb.isChecked = selectedPackages.contains(pkg)
            cb.buttonTintList = ColorStateList.valueOf(colorAccent)
            cb.setOnCheckedChangeListener { _, checked ->
                if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                Prefs.setBlockedPackages(this, selectedPackages)
                appsTitle.text = "اختر التطبيقات المقيدة (${selectedPackages.size})"
                // بنأجّل الرسم لما القايمة تخلص من اللمسة نفسها.
                cb.post { renderApps(query) }
            }
            row.addView(
                cb,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )

            val state = TextView(this)
            state.textSize = 12f
            state.gravity = Gravity.CENTER_VERTICAL
            val unlocked = Prefs.unlockRemainingMillis(this, pkg)
            when {
                unlocked > 0L -> {
                    state.text = "مفتوح " + minutesLeft(unlocked) + " د"
                    state.setTextColor(colorAccent)
                }
                selectedPackages.contains(pkg) -> {
                    state.text = "مقفول"
                    state.setTextColor(colorMuted)
                }
                else -> {
                    state.text = ""
                }
            }
            row.addView(state)

            appsContainer.addView(row)
        }
    }

    private fun minutesLeft(millis: Long): Int = ((millis + 59_000L) / 60_000L).toInt().coerceAtLeast(1)

    /** البحث بالاسم أو بالباكدج أو بالاسم العربي (يوتيوب ← youtube). */
    private fun matches(app: Pair<String, String>, q: String): Boolean {
        val pkg = app.first.lowercase()
        val label = app.second.lowercase()
        if (label.contains(q) || pkg.contains(q)) return true
        for ((arabic, english) in searchAliases) {
            if (!pkg.contains(english)) continue
            if (arabic.contains(q) || q.contains(arabic)) return true
        }
        return false
    }

    // ---------------- بيانات النظام ----------------

    /**
     * قائمة التطبيقات: كل حاجة ليها أيقونة في اللانشر (بما فيها تطبيقات النظام
     * المثبتة زي يوتيوب) + أي تطبيق مثبت عنده intent فتح + أي تطبيق متعلم عليه قبل كده.
     */
    private fun loadApps(): List<Pair<String, String>> {
        val pm = packageManager
        val found = LinkedHashMap<String, String>()

        // ١) كل أنشطة اللانشر للمستخدم الحالي — LauncherApps بتشوف تطبيقات النظام كمان.
        try {
            val launcherApps = getSystemService(LauncherApps::class.java)
            if (launcherApps != null) {
                for (activity in launcherApps.getActivityList(null, Process.myUserHandle())) {
                    val pkg = activity.applicationInfo.packageName
                    if (pkg == packageName) continue
                    val label = activity.label?.toString()
                    if (label.isNullOrBlank()) continue
                    found[pkg] = label
                }
            }
        } catch (e: Exception) {
            // مش متاح على الجهاز ده — بنكمل بالطريقة التانية.
        }

        // ٢) كل التطبيقات المثبتة اللي ليها intent فتح (بتغطي تطبيقات النظام المخفية من اللانشر).
        try {
            val flags = PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS
            for (app in pm.getInstalledApplications(flags)) {
                val pkg = app.packageName
                if (pkg == packageName) continue
                if (found.containsKey(pkg)) continue
                val launchable = try {
                    pm.getLaunchIntentForPackage(pkg) != null
                } catch (e: Exception) {
                    false
                }
                if (!launchable) continue
                val label = try {
                    pm.getApplicationLabel(app).toString()
                } catch (e: Exception) {
                    pkg
                }
                if (label.isBlank()) continue
                found[pkg] = label
            }
        } catch (e: Exception) {
        }

        // ٣) أي تطبيق متعلم عليه لازم يفضل في القائمة، حتى لو مش ظاهر في اللانشر.
        for (pkg in Prefs.blockedPackages(this)) {
            if (found.containsKey(pkg)) continue
            found[pkg] = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                pkg
            }
        }

        return found.entries
            .map { it.key to it.value }
            .sortedBy { it.second.lowercase() }
    }

    private fun batteryUnrestricted(): Boolean = try {
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(packageName) ?: false
    } catch (e: Exception) {
        false
    }

    private fun openBatterySettings() {
        val targets = listOf(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + packageName)
            ),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        )
        for (target in targets) {
            try {
                target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(target)
                return
            } catch (e: Exception) {
                // جرّب اللي بعده.
            }
        }
        Toast.makeText(this, "مش قادر أفتح إعدادات البطارية — افتحها من إعدادات الجهاز", Toast.LENGTH_LONG).show()
    }

    private fun isServiceEnabled(): Boolean {
        val expected = packageName + "/" + GatekeeperService::class.java.name
        val enabled = try {
            Settings.Secure.getString(
                contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        } catch (e: Exception) {
            null
        } ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
