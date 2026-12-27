package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var serviceStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var batteryBtn: Button
    private lateinit var overlayStatus: TextView
    private lateinit var overlayBtn: Button
    private lateinit var apiInput: EditText
    private lateinit var searchInput: EditText
    private lateinit var appsContainer: LinearLayout
    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        allApps = loadLaunchableApps()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBg(colorHex: String, radiusDp: Int = 12): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(packageName)
    }

    private fun hasOverlayPermission(): Boolean {
        return try {
            Settings.canDrawOverlays(this)
        } catch (_: Exception) {
            false
        }
    }

    private fun isBatteryUnrestricted(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun updateStatuses() {
        val active = isAccessibilityEnabled()
        serviceStatus.text = if (active) {
            "🟢 خدمة الحارس شغالة"
        } else {
            "🔴 خدمة الحارس متوقفة — اضغط تحت لتفعيلها"
        }
        serviceStatus.setTextColor(
            Color.parseColor(if (active) "#4ADE80" else "#F87171")
        )

        val unrestricted = isBatteryUnrestricted()
        batteryStatus.text = if (unrestricted) {
            "🟢 البطارية: غير مقيد (ممتاز لطرد التطبيق)"
        } else {
            "🟡 البطارية مقيدة — اضغط تحت عشان المؤقت ميقفش"
        }
        batteryStatus.setTextColor(
            Color.parseColor(if (unrestricted) "#4ADE80" else "#FBBF24")
        )
        batteryBtn.visibility = if (unrestricted) View.GONE else View.VISIBLE

        // صلاحية "العرض فوق التطبيقات": من غيرها شاشة الحجب مش هتظهر فوق التطبيق المقيد.
        val overlay = hasOverlayPermission()
        overlayStatus.text = if (overlay) {
            "🟢 العرض فوق التطبيقات: مفعّل"
        } else {
            "🟠 صلاحية العرض فوق التطبيقات مقفولة — من غيرها شاشة الحجب مش هتظهر"
        }
        overlayStatus.setTextColor(
            Color.parseColor(if (overlay) "#4ADE80" else "#FBBF24")
        )
        overlayBtn.visibility = if (overlay) View.GONE else View.VISIBLE
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val list = packageManager.queryIntentActivities(intent, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
        return list.sortedWith(
            compareByDescending<Pair<String, String>> { selectedPackages.contains(it.second) }
                .thenBy { it.first.lowercase() }
        )
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F1117"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(28), dp(18), dp(36))
        }

        val header = TextView(this).apply {
            text = "🛡️ إعدادات حارس التطبيقات"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(14))
        }

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#1A1D27", 16)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        serviceStatus = TextView(this).apply {
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        }

        val openAccBtn = Button(this).apply {
            text = "فتح إعدادات إمكانية الوصول (Accessibility)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg("#2563EB", 10)
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        batteryStatus = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(8))
        }

        batteryBtn = Button(this).apply {
            text = "إلغاء توفير البطارية (مهم)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg("#D97706", 10)
            setOnClickListener {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(i)
            }
        }

        overlayStatus = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(8))
        }

        overlayBtn = Button(this).apply {
            text = "السماح بالعرض فوق التطبيقات"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg("#DC2626", 10)
            setOnClickListener {
                val i = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                try {
                    startActivity(i)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            }
        }

        statusCard.addView(serviceStatus)
        statusCard.addView(openAccBtn)
        statusCard.addView(batteryStatus)
        statusCard.addView(batteryBtn)
        statusCard.addView(overlayStatus)
        statusCard.addView(overlayBtn)

        val apiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#1A1D27", 16)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val apiTitle = TextView(this).apply {
            text = "مفتاح Gemini API"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }

        apiInput = EditText(this).apply {
            hint = "الصق مفتاح API هنا..."
            setText(Prefs.getApiKey(this@MainActivity))
            setHintTextColor(Color.parseColor("#6E7686"))
            setTextColor(Color.WHITE)
            textSize = 13f
            isSingleLine = true
            background = roundedBg("#252936", 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val saveApiBtn = Button(this).apply {
            text = "حفظ المفتاح"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg("#16A34A", 10)
            setOnClickListener {
                Prefs.setApiKey(this@MainActivity, apiInput.text.toString())
                Toast.makeText(this@MainActivity, "تم حفظ المفتاح", Toast.LENGTH_SHORT).show()
            }
        }

        val smallMargin = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }

        apiCard.addView(apiTitle)
        apiCard.addView(apiInput)
        apiCard.addView(saveApiBtn, smallMargin)

        val appsTitle = TextView(this).apply {
            text = "اختر التطبيقات المقيدة (${selectedPackages.size})"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(8))
        }

        searchInput = EditText(this).apply {
            hint = "ابحث عن تطبيق..."
            setHintTextColor(Color.parseColor("#6E7686"))
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            background = roundedBg("#1A1D27", 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        appsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#1A1D27", 16)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        fun renderApps(query: String) {
            appsContainer.removeAllViews()
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) allApps else allApps.filter {
                it.first.lowercase().contains(q) || it.second.lowercase().contains(q)
            }
            for ((label, pkg) in filtered) {
                val cb = CheckBox(this).apply {
                    text = "$label\n$pkg"
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    isChecked = selectedPackages.contains(pkg)
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                        Prefs.setBlockedPackages(this@MainActivity, selectedPackages)
                        appsTitle.text = "اختر التطبيقات المقيدة (${selectedPackages.size})"
                    }
                }
                appsContainer.addView(cb)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderApps(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderApps("")

        val cardParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }

        root.addView(header)
        root.addView(statusCard)
        root.addView(apiCard, cardParams)
        root.addView(appsTitle)
        root.addView(searchInput)
        root.addView(appsContainer, cardParams)

        scroll.addView(root)
        setContentView(scroll)
    }
}
