package com.alsayed.gatekeeper

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Ui {
    /** نسخة التطبيق من packageManager — المصدر الوحيد لرقم النسخة في الواجهة والتذاكر. */
    /**
     * تاريخ بصيغة YYYY-MM-DD بالظبط، أو null لو أي حاجة تانية.
     * أي Intent من بره التطبيق ممكن يجيب تاريخ مزيّف، فبنفلتره قبل ما يستخدم في مسار ملف.
     */
    private val DATE_KEY_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    fun safeDateKey(raw: String?): String? {
        val v = raw?.trim() ?: return null
        return if (DATE_KEY_RE.matches(v)) v else null
    }

    /** نفس فحص [safeDateKey] بس بشكل boolean، للاستخدام في مسارات المشاركة. */
    fun isValidDateKey(raw: String?): Boolean = safeDateKey(raw) != null

    /** اسم ملف آمن من تاريخ أو نص: بيفضل التاريخ لو صح، وإلا بيتنضف من أي حاجة غريبة. */
    fun safeFileToken(raw: String, fallback: String): String {
        if (isValidDateKey(raw)) return raw
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_-]"), "").take(32)
        return cleaned.ifBlank { fallback }
    }

    /**
     * رقم النسخة اللي التطبيق بيعرضه. بيتقرا من الـbuild نفسه ([BuildConfig.VERSION_NAME])،
     * فمستحيل يطلع رقم قديم محفور في الكود؛ والـpackageManager احتياطي بس.
     */
    fun appVersionName(ctx: Context): String = BuildConfig.VERSION_NAME.ifBlank {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /** الوضع الحالي بعد [applyTheme]: true لما الثيم فاتح. */
    var isLight: Boolean = false
    var use24HourClock: Boolean = false

    var BG: Int = Color.parseColor("#0B0D0A")
    var SURFACE: Int = Color.parseColor("#141713")
    var SURFACE_2: Int = Color.parseColor("#1B1F19")
    var SURFACE_3: Int = Color.parseColor("#22271F")
    var LINE: Int = Color.parseColor("#14F2F1E8")
    var LINE_STRONG: Int = Color.parseColor("#24F2F1E8")
    var TEXT: Int = Color.parseColor("#F2F1E8")
    var MUTED: Int = Color.parseColor("#A8AEA2")
    var DIM: Int = Color.parseColor("#82897D")
    val CREAM: Int = Color.parseColor("#F3EFE2")
    val INK: Int = Color.parseColor("#16180F")
    var SAGE: Int = Color.parseColor("#C6D5B0")
    var GREEN: Int = Color.parseColor("#8FB56A")
    var ALLOW: Int = Color.parseColor("#D99B66")
    var AMBER: Int = Color.parseColor("#DDB06A")
    var GOLD: Int = Color.parseColor("#E2BE78")
    var GOLD_SOFT: Int = Color.parseColor("#24E2BE78")
    var GOLD_BORDER: Int = Color.parseColor("#6BE2BE78")
    var RED: Int = Color.parseColor("#D9756B")
    var ERROR_BG: Int = Color.parseColor("#251715")
    var ERROR_LINE: Int = Color.parseColor("#4D2B27")

    // رموز الثيم الفاتح/الغامق المشتركة (تتغيّر كلها من applyTheme).
    var CTA_BG: Int = Color.parseColor("#F3EFE2")
    var CTA_FG: Int = Color.parseColor("#16180F")
    var TICKET_BG: Int = Color.parseColor("#F3EFE2")
    var TICKET_FG: Int = Color.parseColor("#16180F")
    var TICKET_MUTED: Int = Color.parseColor("#6E6856")
    var TICKET_DIV: Int = Color.parseColor("#DDD6C2")
    var TICKET_HOLD: Int = Color.parseColor("#B5544A")
    var TICKET_GREEN: Int = Color.parseColor("#3D6B2A")
    var TICKET_BTN_BG: Int = Color.parseColor("#16180F")
    var TICKET_BTN_FG: Int = Color.parseColor("#F3EFE2")
    var USER_BUBBLE_BG: Int = Color.parseColor("#C6D5B0")
    var USER_BUBBLE_FG: Int = Color.parseColor("#16180F")
    var TAB_BG: Int = Color.parseColor("#EB121511")
    var TAB_ACTIVE: Int = Color.parseColor("#232A20")
    var RING_TRACK: Int = Color.parseColor("#1C221A")
    var WARN_BG: Int = Color.parseColor("#1E1A12")
    var WARN_BORDER: Int = Color.parseColor("#473A21")
    var SAGE_SOFT: Int = Color.parseColor("#1F281C")
    var SAGE_BORDER: Int = Color.parseColor("#33442F")

    var SERIF: Typeface = Typeface.create("serif", Typeface.NORMAL)
    var ARABIC_SERIF: Typeface = Typeface.create("serif", Typeface.NORMAL)
    var SANS: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    var SANS_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    var MONO: Typeface = Typeface.MONOSPACE
    private var fontsLoaded = false

    val SMOOTH_INTERPOLATOR: Interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    fun initFonts(ctx: Context) {
        if (fontsLoaded) return
        fontsLoaded = true
        val res = ctx.applicationContext.resources
        val pkg = ctx.packageName
        fun loadByName(name: String): Typeface? {
            val id = res.getIdentifier(name, "font", pkg)
            if (id == 0) return null
            return try {
                res.getFont(id)
            } catch (_: Throwable) {
                null
            }
        }
        loadByName("lora_regular")?.let { SERIF = it }
        loadByName("amiri_regular")?.let { ARABIC_SERIF = it }
        loadByName("dm_sans_regular")?.let { SANS = it }
        loadByName("dm_sans_medium")?.let { SANS_MEDIUM = it }
        loadByName("ibm_plex_mono_regular")?.let { MONO = it }
    }

    fun dp(ctx: Context, value: Int): Int = (value * ctx.resources.displayMetrics.density).roundToInt()

    fun dpf(ctx: Context, value: Float): Float = value * ctx.resources.displayMetrics.density

    fun dimenPx(ctx: Context, resId: Int): Int =
        ctx.resources.getDimensionPixelSize(resId)

    fun hairlinePx(ctx: Context): Int =
        dpf(ctx, 0.75f).roundToInt().coerceAtLeast(1)

    @Suppress("DEPRECATION")
    fun applyOpenTransition(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 34) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    fun openSmooth(activity: Activity, intent: android.content.Intent) {
        activity.startActivity(intent)
        applyOpenTransition(activity)
    }

    fun animateDialogIn(card: View) {
        card.alpha = 0f
        card.scaleX = 0.96f
        card.scaleY = 0.96f
        card.translationY = dpf(card.context, 14f)
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(240L)
            .setInterpolator(SMOOTH_INTERPOLATOR)
            .start()
    }

    private fun findActivity(ctx: Context): Activity? {
        var cur: Context? = ctx
        while (cur is android.content.ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return null
    }

    /** عرض النافذة الصافي بدون أشرطة النظام والقطع (Cutout). */
    fun usableWidthPx(ctx: Context): Int {
        val act = findActivity(ctx)
        if (act != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = act.windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1)
        }
        val dm = ctx.resources.displayMetrics
        val rootInsets = act?.window?.decorView?.rootWindowInsets
        val px = if (rootInsets != null) insetPx(rootInsets) else intArrayOf(0, 0, 0, 0, 0)
        return (dm.widthPixels - px[1] - px[2]).coerceAtLeast(1)
    }

    /** ارتفاع النافذة الصافي بدون الستاتس بار والناف بار والقطع (Cutout). */
    fun usableHeightPx(ctx: Context): Int {
        val act = findActivity(ctx)
        if (act != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = act.windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
        }
        val dm = ctx.resources.displayMetrics
        val rootInsets = act?.window?.decorView?.rootWindowInsets
        val px = if (rootInsets != null) insetPx(rootInsets) else intArrayOf(0, 0, 0, 0, 0)
        return (dm.heightPixels - px[0] - px[3]).coerceAtLeast(1)
    }

    /** يحسم Light / Dark / System من الإعدادات (وضع النظام لو مختار System). */
    fun resolveIsLight(ctx: Context): Boolean = when (Prefs.themeMode(ctx)) {
        "light" -> true
        "dark" -> false
        else -> {
            val mode = ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            mode != android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }

    /** بيضبط كل ألوان Ui حسب الثيم المختار. لازم تتنادى قبل أي شاشة ترسم. */
    fun applyTheme(ctx: Context) {
        initFonts(ctx)
        isLight = resolveIsLight(ctx)
        use24HourClock = Prefs.is24HourClock(ctx)
        if (isLight) {
            BG = Color.parseColor("#EFEBE0")
            SURFACE = Color.parseColor("#FAF8F1")
            SURFACE_2 = Color.parseColor("#E8E3D4")
            SURFACE_3 = Color.parseColor("#DBD5C3")
            LINE = Color.parseColor("#2116180F")
            LINE_STRONG = Color.parseColor("#3816180F")
            TEXT = Color.parseColor("#16180F")
            MUTED = Color.parseColor("#52584B")
            DIM = Color.parseColor("#5B6154")
            SAGE = Color.parseColor("#446437")
            GREEN = Color.parseColor("#4C7534")
            ALLOW = Color.parseColor("#944F1E")
            AMBER = Color.parseColor("#7F5512")
            GOLD = Color.parseColor("#8A6112")
            GOLD_SOFT = Color.parseColor("#1C8A6112")
            GOLD_BORDER = Color.parseColor("#5C8A6112")
            RED = Color.parseColor("#963E35")
            ERROR_BG = Color.parseColor("#F4E4E1")
            ERROR_LINE = Color.parseColor("#DFBDB6")
            CTA_BG = Color.parseColor("#16180F")
            CTA_FG = Color.parseColor("#F3EFE2")
            TICKET_BG = Color.parseColor("#191D16")
            TICKET_FG = Color.parseColor("#F3EFE2")
            TICKET_MUTED = Color.parseColor("#A9AFA2")
            TICKET_DIV = Color.argb(48, 242, 241, 232)
            TICKET_HOLD = Color.parseColor("#E58A80")
            TICKET_GREEN = Color.parseColor("#A7CE88")
            TICKET_BTN_BG = Color.parseColor("#F3EFE2")
            TICKET_BTN_FG = Color.parseColor("#16180F")
            USER_BUBBLE_BG = Color.parseColor("#1D231A")
            USER_BUBBLE_FG = Color.parseColor("#F3EFE2")
            TAB_BG = Color.parseColor("#F5FAF8F1")
            TAB_ACTIVE = Color.parseColor("#E1E8D7")
            RING_TRACK = Color.parseColor("#E0DAC9")
            WARN_BG = Color.parseColor("#FAF0DC")
            WARN_BORDER = Color.parseColor("#E2C58E")
            SAGE_SOFT = Color.parseColor("#DFE7D4")
            SAGE_BORDER = Color.parseColor("#BCC9AB")
        } else {
            BG = Color.parseColor("#0B0D0A")
            SURFACE = Color.parseColor("#141713")
            SURFACE_2 = Color.parseColor("#1B1F19")
            SURFACE_3 = Color.parseColor("#22271F")
            LINE = Color.parseColor("#14F2F1E8")
            LINE_STRONG = Color.parseColor("#24F2F1E8")
            TEXT = Color.parseColor("#F2F1E8")
            MUTED = Color.parseColor("#A8AEA2")
            DIM = Color.parseColor("#8E9589")
            SAGE = Color.parseColor("#C6D5B0")
            GREEN = Color.parseColor("#8FB56A")
            ALLOW = Color.parseColor("#D99B66")
            AMBER = Color.parseColor("#DDB06A")
            GOLD = Color.parseColor("#E2BE78")
            GOLD_SOFT = Color.parseColor("#24E2BE78")
            GOLD_BORDER = Color.parseColor("#6BE2BE78")
            RED = Color.parseColor("#D9756B")
            ERROR_BG = Color.parseColor("#251715")
            ERROR_LINE = Color.parseColor("#4D2B27")
            CTA_BG = Color.parseColor("#F3EFE2")
            CTA_FG = Color.parseColor("#16180F")
            TICKET_BG = Color.parseColor("#F3EFE2")
            TICKET_FG = Color.parseColor("#16180F")
            TICKET_MUTED = Color.parseColor("#6E6856")
            TICKET_DIV = Color.parseColor("#DDD6C2")
            TICKET_HOLD = Color.parseColor("#B5544A")
            TICKET_GREEN = Color.parseColor("#3D6B2A")
            TICKET_BTN_BG = Color.parseColor("#16180F")
            TICKET_BTN_FG = Color.parseColor("#F3EFE2")
            USER_BUBBLE_BG = Color.parseColor("#C6D5B0")
            USER_BUBBLE_FG = Color.parseColor("#16180F")
            TAB_BG = Color.parseColor("#EB121511")
            TAB_ACTIVE = Color.parseColor("#232A20")
            RING_TRACK = Color.parseColor("#1C221A")
            WARN_BG = Color.parseColor("#1E1A12")
            WARN_BORDER = Color.parseColor("#473A21")
            SAGE_SOFT = Color.parseColor("#1F281C")
            SAGE_BORDER = Color.parseColor("#33442F")
        }
    }

    /** إضاءة علوية خفيفة بتتدرج مع الساعة (Circadian Glow) مع ثبات لون الخلفية. */
    fun circadianGlowColor(light: Boolean = isLight): Int {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (light) when (h) {
            in 4..6 -> Color.parseColor("#D8E4E8")
            in 7..11 -> Color.parseColor("#DBE5D0")
            in 12..16 -> Color.parseColor("#DFDFD0")
            in 17..19 -> Color.parseColor("#E9DCCB")
            else -> Color.parseColor("#D8DDD6")
        } else when (h) {
            in 4..6 -> Color.parseColor("#1A242B")
            in 7..11 -> Color.parseColor("#1E2D1D")
            in 12..16 -> Color.parseColor("#1B261A")
            in 17..19 -> Color.parseColor("#262017")
            else -> Color.parseColor("#121813")
        }
    }

    /** عدّاد أرقام متدحرج ناعم. */
    fun animateIntText(tv: TextView, target: Int, durationMs: Long = 460L, formatter: (Int) -> String = { it.toString() }) {
        if (target <= 0) {
            tv.text = formatter(0)
            return
        }
        ValueAnimator.ofInt(0, target).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = formatter(it.animatedValue as Int) }
            start()
        }
    }

    @Suppress("DEPRECATION")
    fun applyWindowBars(activity: Activity, dark: Boolean, navColor: Int, bgColor: Int = navColor) {
        val w = activity.window
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = navColor
        w.setBackgroundDrawable(ColorDrawable(bgColor))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false)
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val desired = if (dark) 0 else mask
            val decor = w.decorView
            decor.windowInsetsController?.setSystemBarsAppearance(desired, mask)
            decor.post {
                decor.windowInsetsController?.setSystemBarsAppearance(desired, mask)
            }
        } else {
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            if (!dark) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            w.decorView.systemUiVisibility = flags
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            w.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    fun applyDarkWindow(activity: Activity, navColor: Int = BG) {
        applyTheme(activity)
        val nav = if (navColor == BG) BG else navColor
        applyWindowBars(activity, dark = !isLight, navColor = nav, bgColor = BG)
    }

    /**
     * حالة الأوتسيتس لكل view: البادينج الأصلي + اللي اتطلب (بارات النظام و/أو الكيبورد)،
     * عشان لو الاتنين اتطلبوا على نفس الـview ما يلغوش بعض.
     */
    private class InsetState {
        var initL = 0
        var initT = 0
        var initR = 0
        var initB = 0
        var bars = false
        var ime = false
        var onImeVisible: ((Boolean) -> Unit)? = null
        var imeShown: Boolean? = null
    }

    private val insetStates = java.util.WeakHashMap<View, InsetState>()

    /**
     * الستاتس بار والناف بار والكَت أوت والجناب. الكيبورد مش جزء من ده:
     * الـIME بيتحط لوحده على الكونتينر اللي فيه خانة كتابة عن طريق [applyImeBottomPadding]،
     * عشان أي بار ثابت تحت ميطيرش لفوق مع الكيبورد.
     */
    fun applyStatusBarInset(view: View) {
        bindInsets(view, bars = true, ime = false, onImeVisible = null)
    }

    /**
     * بادينج تحت بس بمقدار الكيبورد، للـview اللي شايل خانة الكتابة.
     * [onImeVisible] بيتنادى لما الكيبورد يفتح أو يقفل، من نفس الـlistener.
     */
    fun applyImeBottomPadding(view: View, onImeVisible: ((Boolean) -> Unit)? = null) {
        bindInsets(view, bars = false, ime = true, onImeVisible = onImeVisible)
    }

    private fun bindInsets(
        view: View,
        bars: Boolean,
        ime: Boolean,
        onImeVisible: ((Boolean) -> Unit)?
    ) {
        val state = insetStates[view] ?: InsetState().also {
            it.initL = view.paddingLeft
            it.initT = view.paddingTop
            it.initR = view.paddingRight
            it.initB = view.paddingBottom
            insetStates[view] = it
        }
        if (bars) state.bars = true
        if (ime) {
            state.ime = true
            if (onImeVisible != null) state.onImeVisible = onImeVisible
        }
        view.setOnApplyWindowInsetsListener { v, insets ->
            val px = insetPx(insets)
            val top = if (state.bars) px[0] else 0
            val left = if (state.bars) px[1] else 0
            val right = if (state.bars) px[2] else 0
            val navBottom = if (state.bars) px[3] else 0
            val imeBottom = if (state.ime) px[4] else 0
            v.setPadding(
                state.initL + left,
                state.initT + top,
                state.initR + right,
                state.initB + maxOf(navBottom, imeBottom)
            )
            val shown = imeBottom > 0
            if (state.ime && state.imeShown != shown) {
                state.imeShown = shown
                state.onImeVisible?.invoke(shown)
            }
            insets
        }
        if (view.isAttachedToWindow) {
            view.requestApplyInsets()
        } else {
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    v.requestApplyInsets()
                }
                override fun onViewDetachedFromWindow(v: View) {}
            })
        }
    }

    /** [top, left, right, navigationBarBottom, imeBottom] */
    private fun insetPx(insets: WindowInsets): IntArray {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sysBars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
            return intArrayOf(sysBars.top, sysBars.left, sysBars.right, sysBars.bottom, ime)
        }
        return legacyInsetPx(insets)
    }

    @Suppress("DEPRECATION")
    private fun legacyInsetPx(insets: WindowInsets): IntArray {
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            insets.displayCutout
        } else {
            null
        }
        val top = maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0)
        val left = maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0)
        val right = maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0)
        // قبل أندرويد 11 الكيبورد بيتقرا جوه systemWindowInsetBottom، والـstable inset هو الناف بار.
        // النظام على النسخ دي بيصغّر الشباك للكيبورد (adjustResize)، فالبادينج بياخد الناف بار بس
        // ومفيش بادينج زيادة للكيبورد (وإلا المحتوى هيتزق مرتين).
        val navBottom = maxOf(
            minOf(insets.systemWindowInsetBottom, insets.stableInsetBottom),
            cutout?.safeInsetBottom ?: 0
        )
        return intArrayOf(top, left, right, navBottom, 0)
    }

    /**
     * Applies Activity cutout + systemBar insets and caps dialog width/height so
     * no button inside a Dialog clips off-screen in landscape or behind a camera cutout.
     * Call right after dialog.show().
     */
    fun applyDialogSafeArea(
        activity: Activity,
        dialog: Dialog,
        frame: View,
        scrollContainer: View? = null,
        horizontalPadDp: Int = 14,
        verticalPadDp: Int = 12
    ) {
        val dm = activity.resources.displayMetrics
        val rootInsets = activity.window?.decorView?.rootWindowInsets
        val px = if (rootInsets != null) insetPx(rootInsets) else intArrayOf(0, 0, 0, 0, 0)
        val baseH = dp(activity, horizontalPadDp)
        val baseV = dp(activity, verticalPadDp)
        frame.setPadding(baseH + px[1], baseV + px[0], baseH + px[2], baseV + px[3])
        val safeW = (dm.widthPixels - px[1] - px[2] - dp(activity, 8)).coerceAtLeast(dp(activity, 240))
        val safeH = (dm.heightPixels - px[0] - px[3] - dp(activity, 16)).coerceAtLeast(dp(activity, 200))
        dialog.window?.apply {
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setLayout(minOf(safeW, dp(activity, 560)), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        if (scrollContainer != null) {
            scrollContainer.post {
                val maxInner = (safeH - baseV * 2).coerceAtLeast(dp(activity, 160))
                if (scrollContainer.height > maxInner) {
                    val lp = scrollContainer.layoutParams
                    lp.height = maxInner
                    scrollContainer.layoutParams = lp
                }
            }
        }
    }

    /** Single-line auto-sizing label for constrained-width buttons (API 26+). */
    fun fitSingleLine(tv: TextView, minSp: Int = 9, maxSp: Int = 13): TextView {
        noBreak(tv)
        val sMin = minSp.coerceAtLeast(7)
        val sMax = maxSp.coerceAtLeast(sMin)
        tv.setAutoSizeTextTypeUniformWithConfiguration(sMin, sMax, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        return tv
    }

    fun roundRect(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int? = null,
        strokeWidthPx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokeColor != null && strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

/**
 * شريط التصريح اللي بيتنفّد: بيرسم مستطيل بحواف مدوّرة بالكانفس مع كل تغيّر في النسبة،
 * بدل ما نغيّر layoutParams كل ثانية (وده كان بيجبر النظام يعيد تخطيط الشاشة كلها)،
 * وبدل scaleX اللي بيمدّد الحواف المدوّرة لما الشريط يقصر.
 */
class DrainBarView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var radius = 0f
    private var colorA = Color.WHITE
    private var colorB = Color.WHITE
    private var shader: LinearGradient? = null

    var fraction: Float = 1f
        set(value) {
            val v = value.coerceIn(0f, 1f)
            if (v != field) {
                field = v
                invalidate()
            }
        }

    fun setColors(a: Int, b: Int, radiusPx: Float) {
        colorA = a
        colorB = b
        radius = radiusPx
        shader = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (fraction <= 0f) return
        val fullW = width.toFloat()
        if (fullW <= 0f) return
        val w = (fullW * fraction).coerceAtLeast(0.5f)
        val g = shader ?: LinearGradient(
            0f, 0f, fullW, 0f, colorA, colorB, Shader.TileMode.CLAMP
        ).also { shader = it }
        paint.shader = g
        val r = radius.coerceAtMost(w / 2f)
        canvas.drawRoundRect(0f, 0f, w, height.toFloat(), r, r, paint)
        paint.shader = null
    }
}

    fun gradientRect(
        colors: IntArray,
        radiusPx: Float,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TOP_BOTTOM
    ): GradientDrawable {
        return GradientDrawable(orientation, colors).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
        }
    }

    fun cardBg(ctx: Context, color: Int = SURFACE, radiusDp: Int = 16, border: Int = LINE): GradientDrawable {
        return roundRect(color, dpf(ctx, radiusDp.toFloat()), border, dpf(ctx, 0.75f).roundToInt().coerceAtLeast(1))
    }

    fun rippleRect(
        ctx: Context,
        fillColor: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeWidthPx: Int = 0,
        rippleColor: Int = if (isLight) Color.argb(26, 22, 24, 15) else Color.argb(36, 243, 239, 226)
    ): Drawable {
        val radiusPx = dpf(ctx, radiusDp)
        val content = roundRect(fillColor, radiusPx, strokeColor, strokeWidthPx)
        val mask = roundRect(Color.WHITE, radiusPx)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun rippleGhost(
        ctx: Context,
        radiusDp: Float = 20f,
        rippleColor: Int = if (isLight) Color.argb(20, 22, 24, 15) else Color.argb(28, 243, 239, 226)
    ): Drawable {
        val mask = roundRect(Color.WHITE, dpf(ctx, radiusDp))
        return RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
    }

    fun iconChip(
        ctx: Context,
        kind: IconKind,
        sizeDp: Int = 38,
        iconDp: Int = 17,
        tint: Int = SAGE,
        bg: Int = SURFACE_2,
        border: Int = LINE,
        radiusDp: Int = 12
    ): FrameLayout {
        return FrameLayout(ctx).apply {
            background = roundRect(bg, dpf(ctx, radiusDp.toFloat()), border, dp(ctx, 1).coerceAtLeast(1))
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
            addView(
                VectorIconView(ctx, kind, tint),
                FrameLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp), Gravity.CENTER)
            )
        }
    }

    fun creamButton(
        ctx: Context,
        label: String,
        leadingIcon: IconKind? = null,
        enabled: Boolean = true,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val ctaRipple = if (isLight) Color.argb(44, 243, 239, 226) else Color.argb(30, 22, 24, 15)
            background = if (enabled) {
                rippleRect(ctx, CTA_BG, 28f, rippleColor = ctaRipple)
            } else {
                roundRect(if (isLight) Color.parseColor("#C9C4B4") else Color.parseColor("#474E41"), dpf(ctx, 28f))
            }
            isClickable = enabled
            isFocusable = enabled
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 54))
            val fg = if (enabled) CTA_FG else if (isLight) Color.parseColor("#8A8577") else Color.parseColor("#3B4036")
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, fg, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 17), dp(ctx, 17)).apply { marginEnd = dp(ctx, 8) }
                )
            }
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 15f
                setTextColor(fg)
            }))
            if (enabled) {
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    onClick()
                }
            }
        }
    }

    fun sageButton(ctx: Context, label: String, leadingIcon: IconKind? = null, onClick: () -> Unit): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val sageBg = if (isLight) SAGE_SOFT else SAGE
            val sageFg = if (isLight) TEXT else INK
            val sageRipple = Color.argb(30, 22, 24, 15)
            background = rippleRect(ctx, sageBg, 28f, rippleColor = sageRipple)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 54))
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, sageFg, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 17), dp(ctx, 17)).apply { marginEnd = dp(ctx, 8) }
                )
            }
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 15f
                setTextColor(sageFg)
            }))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun ghostButton(ctx: Context, label: String, textColor: Int = MUTED, onClick: () -> Unit): TextView {
        return singleLineEllipsize(TextView(ctx).apply {
            text = label
            typeface = SANS_MEDIUM
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = rippleGhost(ctx, 20f)
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        })
    }

    fun pillAction(
        ctx: Context,
        label: String,
        bgColor: Int = SURFACE_2,
        textColor: Int = TEXT,
        borderColor: Int? = LINE,
        leadingIcon: IconKind? = null,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rippleRect(
                ctx,
                bgColor,
                20f,
                borderColor,
                if (borderColor != null) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            setPadding(dp(ctx, 13), dp(ctx, 8), dp(ctx, 13), dp(ctx, 8))
            isClickable = true
            isFocusable = true
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, textColor, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 13), dp(ctx, 13)).apply { marginEnd = dp(ctx, 5) }
                )
            }
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 12f
                setTextColor(textColor)
            }))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun statusBadge(ctx: Context, label: String, ok: Boolean): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val okBg = if (isLight) SAGE_SOFT else Color.parseColor("#1A2719")
            val okBorder = if (isLight) SAGE_BORDER else Color.parseColor("#2C3F28")
            val warnBg = if (isLight) WARN_BG else AMBER
            val warnBorder = if (isLight) WARN_BORDER else null
            background = roundRect(
                if (ok) okBg else warnBg,
                dpf(ctx, 99f),
                if (ok) okBorder else warnBorder,
                if (ok || isLight) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5))
            if (ok) {
                addView(
                    VectorIconView(ctx, IconKind.CHECK, GREEN, strokeDp = 2.4f),
                    LinearLayout.LayoutParams(dp(ctx, 12), dp(ctx, 12)).apply { marginEnd = dp(ctx, 4) }
                )
            }
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 11f
                setTextColor(if (ok) GREEN else if (isLight) AMBER else INK)
            }))
        }
    }

    fun circleIconButton(
        ctx: Context,
        kind: IconKind,
        sizeDp: Int = 40,
        iconDp: Int = 17,
        bgColor: Int = SURFACE_2,
        borderColor: Int? = LINE,
        tintColor: Int = TEXT,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(ctx).apply {
            background = rippleRect(
                ctx,
                bgColor,
                sizeDp / 2f,
                borderColor,
                if (borderColor != null) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
            addView(
                VectorIconView(ctx, kind, tintColor, strokeDp = 2.0f),
                FrameLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp), Gravity.CENTER)
            )
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun capsLabel(ctx: Context, label: String, color: Int = DIM, sizeSp: Float = 11f): TextView {
        return singleLineEllipsize(TextView(ctx).apply {
            text = label.uppercase(Locale.US)
            typeface = SANS_MEDIUM
            textSize = sizeSp
            letterSpacing = 0.16f
            setTextColor(color)
        })
    }

    fun dotLabel(ctx: Context, dotColor: Int, label: String, textColor: Int = MUTED, sizeSp: Float = 12f): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(View(ctx).apply {
                background = roundRect(dotColor, dpf(ctx, 4f))
            }, LinearLayout.LayoutParams(dp(ctx, 7), dp(ctx, 7)).apply { marginEnd = dp(ctx, 6) })
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = sizeSp
                setTextColor(textColor)
            }))
        }
    }

    fun divider(ctx: Context, marginVerticalDp: Int = 12, insetHDp: Int = 14): View {
        return View(ctx).apply {
            setBackgroundColor(LINE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                hairlinePx(ctx)
            ).apply {
                topMargin = dp(ctx, marginVerticalDp)
                bottomMargin = dp(ctx, marginVerticalDp)
                if (insetHDp > 0) {
                    marginStart = dp(ctx, insetHDp)
                    marginEnd = dp(ctx, insetHDp)
                }
            }
        }
    }

    fun brandRow(ctx: Context, name: String = "Awareness", markSizeDp: Int = 18): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(MeridianMarkView(ctx), LinearLayout.LayoutParams(dp(ctx, markSizeDp), dp(ctx, markSizeDp)))
            addView(singleLineEllipsize(TextView(ctx).apply {
                text = name
                typeface = SANS_MEDIUM
                textSize = 12.5f
                setTextColor(MUTED)
                setPadding(dp(ctx, 8), 0, 0, 0)
            }))
        }
    }

    fun stepProgressBar(ctx: Context, progress: Float, heightDp: Int = 3): View {
        return StepProgressView(ctx, progress, heightDp)
    }

    fun toggleSwitch(ctx: Context, checked: Boolean, onToggle: (Boolean) -> Unit): PillToggleView {
        return PillToggleView(ctx, checked, onToggle)
    }

    fun makeCustomGoalEditor(
        ctx: Context,
        initialMinutes: Int,
        todayFocusMinutes: Int? = null,
        onMinutesChanged: (Int) -> Unit
    ): LinearLayout {
        var goalMinutes = initialMinutes.coerceIn(5, 960)
        var customOpen = false
        val presets = listOf(45, 90, 120, 180)
        var updatingInputs = false

        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val bigVal = TextView(ctx).apply {
            text = formatDuration(goalMinutes)
            typeface = SERIF
            textSize = 50f
            setTextColor(TEXT)
            gravity = Gravity.CENTER
            fitSingleLine(this, 26, 50)
        }

        val subLbl = TextView(ctx).apply {
            text = "every day"
            typeface = SANS
            textSize = 12f
            setTextColor(MUTED)
            gravity = Gravity.CENTER
            setPadding(0, dp(ctx, 4), 0, 0)
            noBreak(this)
        }

        val previewTv = TextView(ctx).apply {
            typeface = SANS
            textSize = 12.5f
            setTextColor(MUTED)
            gravity = Gravity.CENTER
            background = cardBg(ctx, if (isLight) SURFACE_2 else Color.parseColor("#0AFFFFFF"), 16, LINE)
            setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
            visibility = if (todayFocusMinutes != null) View.VISIBLE else View.GONE
        }

        val customHintTv = TextView(ctx).apply {
            typeface = SANS
            textSize = 11.5f
            setTextColor(AMBER)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(ctx, 8), 0, 0)
        }

        val hrsIn = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((goalMinutes / 60).toString())
            setTextColor(TEXT)
            typeface = SERIF
            textSize = 24f
            background = null
            isSingleLine = true
        }

        val minsIn = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((goalMinutes % 60).toString())
            setTextColor(TEXT)
            typeface = SERIF
            textSize = 24f
            background = null
            isSingleLine = true
        }

        val customRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            fun box(lbl: String, field: EditText): LinearLayout {
                return LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = cardBg(ctx, SURFACE, 16, LINE_STRONG)
                    setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
                    addView(capsLabel(ctx, lbl, DIM, 10f))
                    addView(field)
                }
            }
            addView(box("Hours", hrsIn), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(ctx, 5) })
            addView(box("Minutes", minsIn), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(ctx, 5) })
        }

        val slider = SeekBar(ctx).apply {
            max = 93 // (480 - 15) / 5
            progress = ((goalMinutes.coerceIn(15, 480) - 15) / 5)
            progressDrawable = roundRect(if (isLight) RING_TRACK else Color.parseColor("#232A20"), dpf(ctx, 4f))
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(dp(ctx, 22), dp(ctx, 22))
                setColor(CREAM)
                setStroke(dp(ctx, 3), SAGE)
            }
            splitTrack = false
        }

        val chipButtons = mutableListOf<Pair<Int, TextView>>()

        fun syncUi(skipInputs: Boolean = false) {
            bigVal.text = formatDuration(goalMinutes)
            val p = ((goalMinutes.coerceIn(15, 480) - 15) / 5)
            if (slider.progress != p) slider.progress = p
            if (!skipInputs) {
                updatingInputs = true
                hrsIn.setText((goalMinutes / 60).toString())
                minsIn.setText((goalMinutes % 60).toString())
                updatingInputs = false
                customHintTv.visibility = View.GONE
            }
            customRow.visibility = if (customOpen) View.VISIBLE else View.GONE
            if (!customOpen) {
                customHintTv.visibility = View.GONE
            }
            chipButtons.forEach { (preset, tv) ->
                val active = if (preset == -1) (customOpen || !presets.contains(goalMinutes)) else (!customOpen && goalMinutes == preset)
                tv.background = roundRect(
                    if (active) CTA_BG else SURFACE,
                    dpf(ctx, 99f),
                    if (active) CTA_BG else LINE,
                    dp(ctx, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) CTA_FG else TEXT)
            }
            if (todayFocusMinutes != null) {
                val pct = ((todayFocusMinutes.toFloat() / goalMinutes.toFloat()) * 100f).roundToInt()
                previewTv.text = "With today\u2019s ${formatDuration(todayFocusMinutes)} focused, your ring shows $pct%."
            }
            onMinutesChanged(goalMinutes)
        }

        val stepperRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(ctx, 16), 0, dp(ctx, 18))
            fun stepBtn(symbol: String, delta: Int): TextView {
                return TextView(ctx).apply {
                    text = symbol
                    typeface = SANS_MEDIUM
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setTextColor(TEXT)
                    background = roundRect(SURFACE, dpf(ctx, 23f), LINE_STRONG, dp(ctx, 1).coerceAtLeast(1))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        goalMinutes = (goalMinutes + delta).coerceIn(5, 960)
                        syncUi()
                    }
                }
            }
            addView(stepBtn("\u2212", -15), LinearLayout.LayoutParams(dp(ctx, 46), dp(ctx, 46)))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(bigVal, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(subLbl)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(ctx, 8)
                marginEnd = dp(ctx, 8)
            })
            addView(stepBtn("+", 15), LinearLayout.LayoutParams(dp(ctx, 46), dp(ctx, 46)))
        }
        wrap.addView(stepperRow)

        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                if (!fromUser) return
                goalMinutes = 15 + prog * 5
                syncUi()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        wrap.addView(slider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 32)))

        val rangeLbls = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(ctx, 2), 0, dp(ctx, 16))
            listOf("15m", "2h", "4h", "6h", "8h").forEachIndexed { idx, txt ->
                addView(TextView(ctx).apply {
                    text = txt
                    typeface = SANS
                    textSize = 11f
                    setTextColor(DIM)
                    gravity = when (idx) {
                        0 -> Gravity.START
                        4 -> Gravity.END
                        else -> Gravity.CENTER
                    }
                    noBreak(this)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        wrap.addView(rangeLbls)

        val chipsWrap = WrapLayout(ctx, dp(ctx, 7), dp(ctx, 7))
        (presets + -1).forEach { m ->
            val tv = TextView(ctx).apply {
                text = if (m == -1) "Custom" else formatDuration(m)
                typeface = SANS_MEDIUM
                textSize = 12.5f
                setPadding(dp(ctx, 15), dp(ctx, 9), dp(ctx, 15), dp(ctx, 9))
                isClickable = true
                isFocusable = true
                noBreak(this)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        customOpen = !customOpen
                    } else {
                        customOpen = false
                        goalMinutes = m
                    }
                    syncUi()
                }
            }
            chipButtons.add(m to tv)
            chipsWrap.addView(tv)
        }
        wrap.addView(chipsWrap)

        val customWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updatingInputs) return
                val rawH = hrsIn.text.toString().toIntOrNull() ?: 0
                val rawM = minsIn.text.toString().toIntOrNull() ?: 0
                val h = rawH.coerceIn(0, 16)
                val m = rawM.coerceIn(0, 59)
                val rawTotal = h * 60 + m
                val hint = when {
                    rawH > 16 || rawTotal > 960 -> "Maximum daily goal is 16h."
                    rawM > 59 -> "Minutes capped at 59."
                    rawTotal < 5 -> "Minimum daily goal is 5m."
                    else -> null
                }
                if (hint != null) {
                    customHintTv.text = hint
                    customHintTv.visibility = View.VISIBLE
                } else {
                    customHintTv.visibility = View.GONE
                }
                val clampedH = if (rawTotal > 960) 16 else h
                val clampedM = if (rawTotal > 960) 0 else m
                val needsTextClamp = rawH > 16 || rawM > 59 || rawTotal > 960
                if (needsTextClamp) {
                    updatingInputs = true
                    val hStr = clampedH.toString()
                    val mStr = clampedM.toString()
                    if (hrsIn.text.toString() != hStr) {
                        hrsIn.setText(hStr)
                        hrsIn.setSelection(hStr.length)
                    }
                    if (minsIn.text.toString() != mStr) {
                        minsIn.setText(mStr)
                        minsIn.setSelection(mStr.length)
                    }
                    updatingInputs = false
                }
                goalMinutes = rawTotal.coerceIn(5, 960)
                syncUi(skipInputs = true)
            }
            override fun afterTextChanged(s: Editable?) {}
        }
        hrsIn.addTextChangedListener(customWatcher)
        minsIn.addTextChangedListener(customWatcher)

        wrap.addView(customRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 14)
        })
        wrap.addView(customHintTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wrap.addView(previewTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 16)
        })

        syncUi()
        return wrap
    }

    fun showGoalEditorDialog(activity: Activity, onSaved: (Int) -> Unit): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val current = Prefs.dailyGoalMinutes(activity).let { if (it <= 0) 120 else it }
        var picked = current
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = cardBg(activity, BG, 24, LINE_STRONG)
            setPadding(dp(activity, 20), dp(activity, 20), dp(activity, 20), dp(activity, 18))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(singleLineEllipsize(TextView(activity).apply {
                    text = "Daily Focus Goal"
                    typeface = SERIF
                    textSize = 23f
                    setTextColor(TEXT)
                }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(circleIconButton(activity, IconKind.CLOSE, 34, 16) { dialog.dismiss() })
            })
            addView(makeCustomGoalEditor(activity, current, Prefs.focusMinutesToday(activity)) {
                picked = it
            })
            addView(
                creamButton(activity, "Save Goal") {
                    Prefs.setDailyGoalMinutes(activity, picked)
                    dialog.dismiss()
                    onSaved(picked)
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 52)).apply {
                    topMargin = dp(activity, 16)
                }
            )
        }

        val scroller = android.widget.ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val frame = FrameLayout(activity).apply {
            setPadding(dp(activity, 18), 0, dp(activity, 18), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.show()
        applyDialogSafeArea(activity, dialog, frame, scroller, 18, 12)
        animateDialogIn(card)
        return dialog
    }

    fun containsArabic(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF') {
                return true
            }
        }
        return false
    }

    fun applySmartDirection(tv: TextView, content: String) {
        if (containsArabic(content)) {
            tv.textDirection = View.TEXT_DIRECTION_RTL
            tv.gravity = Gravity.END
        } else {
            tv.textDirection = View.TEXT_DIRECTION_LTR
            tv.gravity = Gravity.START
        }
    }

    fun formatDuration(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatClock(ms: Long, countUp: Boolean = false): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSeconds = when {
            countUp -> clamped / 1000L
            clamped > 0L -> (clamped + 999L) / 1000L
            else -> 0L
        }
        val h = totalSeconds / 3600L
        val m = (totalSeconds % 3600L) / 60L
        val s = totalSeconds % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatClockShort(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSeconds = if (clamped > 0L) (clamped + 999L) / 1000L else 0L
        val m = totalSeconds / 60L
        val s = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatTimeOfDay(hour24: Int, minute: Int): String {
        val h24 = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        if (use24HourClock) {
            return String.format(Locale.US, "%02d:%02d", h24, m)
        }
        val suffix = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.US, "%d:%02d %s", h12, m, suffix)
    }

    fun formatEndTime(remainingMs: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = System.currentTimeMillis() + remainingMs.coerceAtLeast(0L)
        return formatTimeOfDay(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun formatEnglishDate(): String {
        val cal = Calendar.getInstance()
        val days = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        val months = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        return "${days[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]}, ${months[cal.get(Calendar.MONTH).coerceIn(0, 11)]} ${cal.get(Calendar.DAY_OF_MONTH)}"
    }

    fun dayShortLabel(dateStr: String): String {
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) ?: return ""
            SimpleDateFormat("E", Locale.US).format(d).take(1).uppercase(Locale.US)
        } catch (_: Exception) {
            ""
        }
    }

    fun dayNameLabel(dateStr: String): String {
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) ?: return dateStr
            SimpleDateFormat("EEE", Locale.US).format(d)
        } catch (_: Exception) {
            dateStr
        }
    }

    fun timeGreeting(name: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val prefix = when {
            hour < 12 -> "Good morning"
            hour < 18 -> "Good afternoon"
            else -> "Good evening"
        }
        return "$prefix, $name"
    }

    fun safeAppLabel(ctx: Context, pkg: String): String {
        return try {
            val info = ctx.packageManager.getApplicationInfo(pkg, 0)
            ctx.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg.ifBlank { "App" }
        }
    }

    fun safeAppIcon(ctx: Context, pkg: String): Drawable? {
        return try {
            ctx.packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        // بنطابق اسم الحزمة متبوعًا بشرطة مائلة، عشان تطبيق تاني اسمه بيبدأ بنفس الاسم ميتحسبش.
        return enabled.split(':').any { it.trim().startsWith(ctx.packageName + "/") }
    }

    fun canDrawOverlays(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun isBatteryUnrestricted(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun countPermissionsGranted(ctx: Context): Int {
        var count = 0
        if (isAccessibilityEnabled(ctx)) count++
        if (canDrawOverlays(ctx)) count++
        if (isBatteryUnrestricted(ctx)) count++
        return count
    }

    /**
     * لافتة قصيرة ثابتة: سطر واحد، وكسر بسيط من غير شرطة نهاية سطر، فمستحيل
     * الكلمة الواحدة تتقسم على سطرين (زي "Session" أو "Custom").
     */
    fun noBreak(tv: TextView): TextView {
        tv.maxLines = 1
        tv.breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        tv.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        return tv
    }

    fun singleLineEllipsize(tv: TextView): TextView {
        noBreak(tv)
        tv.ellipsize = TextUtils.TruncateAt.END
        return tv
    }
}

class AmbientBackgroundDrawable(
    private val topGlowColor: Int = Color.parseColor("#1B261A"),
    private val baseColor: Int = Ui.BG,
    private val centerYRatio: Float = 0.34f
) : Drawable() {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastW = 0
    private var lastH = 0

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return

        canvas.drawRect(b, basePaint)
        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            glowPaint.shader = RadialGradient(
                b.exactCenterX(),
                b.top + h * centerYRatio,
                w.coerceAtLeast(h) * 0.60f,
                intArrayOf(
                    topGlowColor,
                    Color.argb(46, Color.red(topGlowColor), Color.green(topGlowColor), Color.blue(topGlowColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(b, glowPaint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        glowPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        basePaint.colorFilter = colorFilter
        glowPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

class SessionBackdropDrawable : Drawable() {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ridge1 = Path()
    private val ridge2 = Path()
    private val ridgePaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A3A2E") }
    private val ridgePaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#18221B") }
    private val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38F3EFE2") }
    private var lastW = 0
    private var lastH = 0

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return

        if (b.width() != lastW || b.height() != lastH) {
            lastW = b.width()
            lastH = b.height()
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.parseColor("#0F1714"),
                    Color.parseColor("#1B2820"),
                    Color.parseColor("#243127"),
                    Color.parseColor("#131C16")
                ),
                floatArrayOf(0f, 0.42f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            mistPaint.shader = RadialGradient(
                w * 0.5f, h * 0.46f, w * 0.85f,
                intArrayOf(Color.parseColor("#33C6D5B0"), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )

            ridge1.reset()
            ridge1.moveTo(0f, h * 0.74f)
            ridge1.cubicTo(w * 0.25f, h * 0.65f, w * 0.46f, h * 0.77f, w * 0.68f, h * 0.68f)
            ridge1.cubicTo(w * 0.82f, h * 0.63f, w * 0.92f, h * 0.69f, w, h * 0.66f)
            ridge1.lineTo(w, h)
            ridge1.lineTo(0f, h)
            ridge1.close()

            ridge2.reset()
            ridge2.moveTo(0f, h * 0.81f)
            ridge2.cubicTo(w * 0.28f, h * 0.75f, w * 0.56f, h * 0.85f, w, h * 0.77f)
            ridge2.lineTo(w, h)
            ridge2.lineTo(0f, h)
            ridge2.close()
        }

        canvas.drawRect(b, bgPaint)
        canvas.drawRect(b, mistPaint)
        canvas.drawCircle(w * 0.24f, h * 0.56f, w * 0.14f, sunPaint)
        canvas.drawPath(ridge1, ridgePaint1)
        canvas.drawPath(ridge2, ridgePaint2)
    }

    override fun setAlpha(alpha: Int) {
        bgPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        bgPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

class TicketBackgroundDrawable(
    ctx: Context,
    private val fillColor: Int = Ui.CREAM,
    borderColor: Int = Ui.TICKET_DIV
) : Drawable() {

    private val radius = Ui.dpf(ctx, 20f)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(ctx, 0.85f)
        color = borderColor
    }
    private val path = Path()
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        path.reset()
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

class RingMeterView(context: Context) : View(context) {
    private var displayProgress = 0f
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#1C221A")
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#0DF2F1E8")
    }
    private val glowPaintOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaintInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val oval = RectF()
    private var lastShaderSize = 0f

    fun setProgress(progress: Float, animate: Boolean = true) {
        animator?.cancel()
        val clamped = progress.coerceIn(0f, 1f)
        if (!animate || abs(clamped - displayProgress) < 0.005f) {
            displayProgress = clamped
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(displayProgress, clamped).apply {
            duration = 680L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                displayProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = w.coerceAtMost(h)
        if (size <= 0f) return

        val arcWidth = Ui.dpf(context, 14f)
        val pad = arcWidth * 0.9f + Ui.dpf(context, 2f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = size * 0.5f - pad
        oval.set(cx - r, cy - r, cx + r, cy + r)

        if (size != lastShaderSize) {
            lastShaderSize = size
            val grad = LinearGradient(
                cx - r, cy + r, cx + r, cy - r,
                if (Ui.isLight) intArrayOf(Color.parseColor("#7EA85B"), Color.parseColor("#5C8A3C"), Ui.SAGE)
                else intArrayOf(Ui.CREAM, Ui.SAGE, Color.parseColor("#7EA85B")),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            arcPaint.shader = grad
            glowPaintOuter.shader = grad
            glowPaintInner.shader = grad
        }

        trackPaint.color = Ui.RING_TRACK
        rimPaint.color = if (Ui.isLight) Color.parseColor("#0D16180F") else Color.parseColor("#0DF2F1E8")
        trackPaint.strokeWidth = arcWidth
        canvas.drawOval(oval, trackPaint)

        rimPaint.strokeWidth = Ui.dpf(context, 1f)
        canvas.drawOval(oval, rimPaint)

        if (displayProgress > 0.002f) {
            val sweep = 360f * displayProgress

            glowPaintOuter.strokeWidth = arcWidth + Ui.dpf(context, 10f)
            glowPaintOuter.alpha = 24
            canvas.drawArc(oval, -90f, sweep, false, glowPaintOuter)

            glowPaintInner.strokeWidth = arcWidth + Ui.dpf(context, 5f)
            glowPaintInner.alpha = 42
            canvas.drawArc(oval, -90f, sweep, false, glowPaintInner)

            arcPaint.strokeWidth = arcWidth
            arcPaint.alpha = 255
            canvas.drawArc(oval, -90f, sweep, false, arcPaint)
        }
    }
}

class StepProgressView(context: Context, progress: Float, private val barHeightDp: Int = 3) : View(context) {
    private val clamped = progress.coerceIn(0f, 1f)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.RING_TRACK }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SAGE }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = Ui.dp(context, barHeightDp).coerceAtLeast(2)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.5f
        trackPaint.color = Ui.RING_TRACK
        fillPaint.color = Ui.SAGE
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (clamped > 0f) {
            rect.set(0f, 0f, w * clamped, h)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }
}

class PillToggleView(
    context: Context,
    initialChecked: Boolean,
    private var onToggle: (Boolean) -> Unit
) : View(context) {

    private var checked = initialChecked
    private var frac = if (initialChecked) 1f else 0f
    private var animator: ValueAnimator? = null

    fun bind(nextChecked: Boolean, callback: (Boolean) -> Unit) {
        onToggle = callback
        if (checked != nextChecked) {
            checked = nextChecked
            animator?.cancel()
            frac = if (nextChecked) 1f else 0f
            invalidate()
        }
    }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1f)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            checked = !checked
            IconAnim.tapBounce(this)
            animateTo(if (checked) 1f else 0f)
            onToggle(checked)
        }
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(frac, target).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                frac = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(Ui.dp(context, 48), Ui.dp(context, 28))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.5f
        val pad = Ui.dpf(context, 3f)
        val thumbR = r - pad

        val activeColor = if (Ui.isLight) Color.parseColor("#557444") else Ui.SAGE
        val thumbOn = if (Ui.isLight) Ui.CREAM else Ui.INK
        trackPaint.color = blendColor(Ui.SURFACE_2, activeColor, frac)
        borderPaint.color = blendColor(Ui.LINE_STRONG, activeColor, frac)
        thumbPaint.color = blendColor(Ui.MUTED, thumbOn, frac)

        rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        canvas.drawRoundRect(rect, r, r, borderPaint)

        val startX = pad + thumbR
        val endX = w - pad - thumbR
        val cx = startX + (endX - startX) * frac
        canvas.drawCircle(cx, h * 0.5f, thumbR, thumbPaint)
    }

    private fun blendColor(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(a) * inv + Color.alpha(b) * t).roundToInt(),
            (Color.red(a) * inv + Color.red(b) * t).roundToInt(),
            (Color.green(a) * inv + Color.green(b) * t).roundToInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).roundToInt()
        )
    }
}

class DayGridView(context: Context, private var litDays: Int = 76) : View(context) {
    private val cols = 28
    private val totalDays = 365
    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SAGE }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (Ui.isLight) Color.parseColor("#DDD7C7") else Color.parseColor("#2A3027")
    }
    private val rect = RectF()

    fun setLitDays(days: Int) {
        litDays = days.coerceIn(0, totalDays)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rows = (totalDays + cols - 1) / cols
        val gap = Ui.dpf(context, 2.5f)
        val cell = if (w > 0) ((w - gap * (cols - 1)) / cols).coerceAtLeast(3f) else Ui.dpf(context, 6f)
        val h = (rows * cell + (rows - 1) * gap).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f) return
        val gap = Ui.dpf(context, 2.5f)
        val cell = ((w - gap * (cols - 1)) / cols).coerceAtLeast(2f)
        val rad = cell * 0.24f

        for (i in 0 until totalDays) {
            val r = i / cols
            val c = i % cols
            val left = c * (cell + gap)
            val top = r * (cell + gap)
            rect.set(left, top, left + cell, top + cell)
            canvas.drawRoundRect(rect, rad, rad, if (i < litDays) litPaint else dimPaint)
        }
    }
}

class MiniWeekBarsView(
    context: Context,
    private val days: List<DayStats>,
    private val goalMinutes: Int,
    private val selectedIndex: Int,
    private val onSelect: (Int) -> Unit
) : LinearLayout(context) {

    init {
        orientation = HORIZONTAL
        gravity = Gravity.BOTTOM
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        val maxFocus = maxOf(days.maxOfOrNull { it.focusMinutes } ?: 0, goalMinutes, 1)
        val bestVal = days.maxOfOrNull { it.focusMinutes } ?: 0
        val hasAny = bestVal > 0
        val maxBarPx = Ui.dp(context, 56)

        days.forEachIndexed { idx, d ->
            val col = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    onSelect(idx)
                }
            }
            val barH = if (d.focusMinutes > 0) {
                ((d.focusMinutes.toFloat() / maxFocus.toFloat()) * maxBarPx).roundToInt().coerceAtLeast(Ui.dp(context, 8))
            } else {
                Ui.dp(context, 4)
            }
            val isBest = hasAny && d.focusMinutes == bestVal
            val isToday = idx == days.lastIndex

            val todayStrokeColor = if (Ui.isLight) Ui.SAGE else Ui.CREAM
            val bar = View(context).apply {
                background = when {
                    d.focusMinutes <= 0 -> Ui.roundRect(
                        if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#2C3329"),
                        Ui.dpf(context, 6f),
                        if (isToday) todayStrokeColor else null,
                        if (isToday) Ui.dp(context, 1).coerceAtLeast(1) else 0
                    )
                    isBest -> Ui.gradientRect(
                        if (Ui.isLight) intArrayOf(Color.parseColor("#9DC079"), Color.parseColor("#5C8A3C"))
                        else intArrayOf(Color.parseColor("#E7EED9"), Color.parseColor("#9DC079")),
                        Ui.dpf(context, 6f)
                    ).apply {
                        if (isToday) setStroke(Ui.dp(context, 1).coerceAtLeast(1), todayStrokeColor)
                    }
                    else -> Ui.roundRect(
                        if (Ui.isLight) Color.argb(122, 100, 135, 80) else Color.argb(122, 198, 213, 176),
                        Ui.dpf(context, 6f),
                        if (isToday) todayStrokeColor else null,
                        if (isToday) Ui.dp(context, 1).coerceAtLeast(1) else 0
                    )
                }
            }

            val barHolder = FrameLayout(context).apply {
                addView(bar, FrameLayout.LayoutParams(Ui.dp(context, 24), barH, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            }

            val lbl = TextView(context).apply {
                text = Ui.dayNameLabel(d.date).take(2)
                typeface = if (idx == selectedIndex) Ui.SANS_MEDIUM else Ui.SANS
                textSize = 11f
                setTextColor(if (idx == selectedIndex) Ui.TEXT else Ui.DIM)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(context, 7), 0, 0)
            }

            col.addView(barHolder, LayoutParams(LayoutParams.MATCH_PARENT, maxBarPx))
            col.addView(lbl)
            addView(col, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
    }
}

class GroupedWeekChartView(
    context: Context,
    private val days: List<DayStats>,
    private val goalMinutes: Int,
    private val selectedIndex: Int,
    private val highlightBestDayGold: Boolean = false,
    private val onSelect: (Int) -> Unit
) : FrameLayout(context) {

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        val bestFocusVal = days.maxOfOrNull { it.focusMinutes } ?: 0
        val bestDayIdx = if (highlightBestDayGold && bestFocusVal > 0) {
            days.indexOfFirst { it.focusMinutes == bestFocusVal }
        } else {
            -1
        }
        val avgMinutes = if (days.isNotEmpty()) {
            (days.sumOf { it.focusMinutes }.toFloat() / days.size.toFloat()).roundToInt()
        } else {
            0
        }
        val maxData = days.maxOfOrNull { maxOf(it.focusMinutes, it.passMinutes) } ?: 0
        val maxScale = maxOf((goalMinutes * 1.15f).roundToInt(), maxData, avgMinutes, 60)
        val maxBarPx = Ui.dp(context, 110)
        val labelZonePx = Ui.dp(context, 24)
        val goalPx = ((goalMinutes.toFloat() / maxScale.toFloat()) * maxBarPx).roundToInt().coerceIn(Ui.dp(context, 10), maxBarPx)
        val avgPx = if (avgMinutes > 0) {
            ((avgMinutes.toFloat() / maxScale.toFloat()) * maxBarPx).roundToInt().coerceIn(Ui.dp(context, 6), maxBarPx)
        } else {
            -1
        }
        val avgColor = Ui.MUTED

        val goalTag = TextView(context).apply {
            text = "Goal ${Ui.formatDuration(goalMinutes)}"
            typeface = Ui.SANS_MEDIUM
            textSize = 10.5f
            setTextColor(Ui.SAGE)
            setPadding(Ui.dp(context, 4), 0, 0, 0)
            Ui.noBreak(this)
        }
        goalTag.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val avgTag = if (avgMinutes > 0) {
            TextView(context).apply {
                text = "Avg ${Ui.formatDuration(avgMinutes)}"
                typeface = Ui.SANS_MEDIUM
                textSize = 10.5f
                setTextColor(avgColor)
                setPadding(Ui.dp(context, 4), 0, 0, 0)
                Ui.noBreak(this)
            }.also {
                it.measure(
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                )
            }
        } else {
            null
        }
        val tagReservePx = maxOf(goalTag.measuredWidth, avgTag?.measuredWidth ?: 0) + Ui.dp(context, 6)
        val tagHalfH = goalTag.measuredHeight / 2

        val dashLine = DashedGoalLineView(context)
        addView(dashLine, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 2), Gravity.BOTTOM).apply {
            bottomMargin = labelZonePx + goalPx
            marginEnd = tagReservePx
        })

        var goalLabelMargin = (labelZonePx + goalPx - tagHalfH).coerceAtLeast(labelZonePx)
        if (avgTag != null && avgPx >= 0) {
            val avgLine = DashedAvgLineView(context, avgColor)
            addView(avgLine, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 2), Gravity.BOTTOM).apply {
                bottomMargin = labelZonePx + avgPx
                marginEnd = tagReservePx
            })
            var avgLabelMargin = (labelZonePx + avgPx - tagHalfH).coerceAtLeast(labelZonePx)
            val minGap = avgTag.measuredHeight + Ui.dp(context, 2)
            if (abs(avgLabelMargin - goalLabelMargin) < minGap) {
                if (avgPx <= goalPx) {
                    avgLabelMargin = (goalLabelMargin - minGap).coerceAtLeast(labelZonePx)
                    if (goalLabelMargin - avgLabelMargin < minGap) {
                        goalLabelMargin = (avgLabelMargin + minGap).coerceAtMost(labelZonePx + maxBarPx - tagHalfH)
                    }
                } else {
                    avgLabelMargin = (goalLabelMargin + minGap).coerceAtMost(labelZonePx + maxBarPx - tagHalfH)
                }
            }
            addView(avgTag, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                bottomMargin = avgLabelMargin
            })
        }

        addView(goalTag, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            bottomMargin = goalLabelMargin
        })

        val colsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }

        days.forEachIndexed { idx, d ->
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    onSelect(idx)
                }
            }

            val fh = if (d.focusMinutes > 0) {
                ((d.focusMinutes.toFloat() / maxScale.toFloat()) * maxBarPx).roundToInt().coerceAtLeast(Ui.dp(context, 6))
            } else Ui.dp(context, 4)
            val ah = if (d.passMinutes > 0) {
                ((d.passMinutes.toFloat() / maxScale.toFloat()) * maxBarPx).roundToInt().coerceAtLeast(Ui.dp(context, 6))
            } else Ui.dp(context, 4)

            val isBestDay = idx == bestDayIdx
            val focusBar = View(context).apply {
                background = when {
                    isBestDay -> Ui.gradientRect(
                        if (Ui.isLight) intArrayOf(Color.parseColor("#E5BE66"), Color.parseColor("#A87A1D"))
                        else intArrayOf(Color.parseColor("#F4DC9A"), Color.parseColor("#C99D3E")),
                        Ui.dpf(context, 4f)
                    )
                    d.focusMinutes > 0 -> Ui.gradientRect(
                        if (Ui.isLight) intArrayOf(Color.parseColor("#8AB068"), Color.parseColor("#4C7534"))
                        else intArrayOf(Color.parseColor("#E2EBD4"), Ui.GREEN),
                        Ui.dpf(context, 4f)
                    )
                    else -> Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#2D332A"), Ui.dpf(context, 3f))
                }
            }
            val allowBar = View(context).apply {
                background = if (d.passMinutes > 0) {
                    Ui.gradientRect(intArrayOf(Color.parseColor("#ECC08F"), Color.parseColor("#C9824E")), Ui.dpf(context, 4f))
                } else {
                    Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#2D332A"), Ui.dpf(context, 3f))
                }
            }

            val pairRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                addView(focusBar, LinearLayout.LayoutParams(Ui.dp(context, 10), fh).apply { marginEnd = Ui.dp(context, 3) })
                addView(allowBar, LinearLayout.LayoutParams(Ui.dp(context, 10), ah))
            }

            val lbl = TextView(context).apply {
                text = Ui.dayShortLabel(d.date)
                typeface = if (idx == selectedIndex || isBestDay) Ui.SANS_MEDIUM else Ui.SANS
                textSize = 11f
                setTextColor(
                    when {
                        isBestDay -> Ui.GOLD
                        idx == selectedIndex -> Ui.TEXT
                        else -> Ui.DIM
                    }
                )
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(context, 7), 0, 0)
            }

            col.addView(pairRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxBarPx))
            col.addView(lbl, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, labelZonePx))
            colsRow.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        addView(colsRow, LayoutParams(LayoutParams.MATCH_PARENT, maxBarPx + labelZonePx, Gravity.BOTTOM).apply {
            marginEnd = tagReservePx
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = Ui.dp(context, 156)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }
}

class DashedGoalLineView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 198, 213, 176)
        strokeWidth = Ui.dpf(context, 1f)
        pathEffect = DashPathEffect(floatArrayOf(Ui.dpf(context, 4f), Ui.dpf(context, 4f)), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = if (Ui.isLight) Color.argb(128, 68, 100, 55) else Color.argb(120, 198, 213, 176)
        val y = height * 0.5f
        canvas.drawLine(0f, y, width.toFloat(), y, paint)
    }
}

class DashedAvgLineView(context: Context, private val lineColor: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor))
        strokeWidth = Ui.dpf(context, 1.15f)
        pathEffect = DashPathEffect(floatArrayOf(Ui.dpf(context, 2.5f), Ui.dpf(context, 4f)), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val y = height * 0.5f
        canvas.drawLine(0f, y, width.toFloat(), y, paint)
    }
}

class WrapLayout(
    context: Context,
    private val hGapPx: Int,
    private val vGapPx: Int
) : ViewGroup(context) {

    private val rowViews = mutableListOf<MutableList<View>>()
    private val rowWidths = mutableListOf<Int>()
    private val rowHeights = mutableListOf<Int>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var currentRowWidth = 0
        var currentRowHeight = 0
        var totalHeight = paddingTop + paddingBottom

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            measureChild(child, widthMeasureSpec, heightMeasureSpec)
            val cw = child.measuredWidth
            val ch = child.measuredHeight

            val needed = if (currentRowWidth == 0) cw else currentRowWidth + hGapPx + cw
            if (currentRowWidth > 0 && needed > maxWidth) {
                totalHeight += currentRowHeight + vGapPx
                currentRowWidth = cw
                currentRowHeight = ch
            } else {
                currentRowWidth = needed
                currentRowHeight = maxOf(currentRowHeight, ch)
            }
        }
        totalHeight += currentRowHeight
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), totalHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        rowViews.clear()
        rowWidths.clear()
        rowHeights.clear()

        val availWidth = (r - l) - paddingLeft - paddingRight
        var row = mutableListOf<View>()
        var rw = 0
        var rh = 0

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val cw = child.measuredWidth
            val ch = child.measuredHeight
            val needed = if (row.isEmpty()) cw else rw + hGapPx + cw
            if (row.isNotEmpty() && needed > availWidth) {
                rowViews.add(row)
                rowWidths.add(rw)
                rowHeights.add(rh)
                row = mutableListOf(child)
                rw = cw
                rh = ch
            } else {
                row.add(child)
                rw = needed
                rh = maxOf(rh, ch)
            }
        }
        if (row.isNotEmpty()) {
            rowViews.add(row)
            rowWidths.add(rw)
            rowHeights.add(rh)
        }

        var y = paddingTop
        for (ri in rowViews.indices) {
            val rv = rowViews[ri]
            var x = paddingLeft + ((availWidth - rowWidths[ri]) / 2).coerceAtLeast(0)
            for (child in rv) {
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                child.layout(x, y, x + cw, y + ch)
                x += cw + hGapPx
            }
            y += rowHeights[ri] + vGapPx
        }
    }
}

/**
 * صف هيدر بيدّي العنوان حقّه الأول: العنوان بياخد عرضه الطبيعي، والكنترولات (الشيبس
 * والأزرار) بتلزق على الطرف. لو مش كفاية مكان في سطر واحد، الكنترولات بتنزل سطر
 * لوحدها بدل ما تعصر العنوان وتكسّر كلمة منه.
 * المتوقع طفلين بالترتيب: العنوان، والكنترولات.
 */
class TitleHeaderRow(
    context: Context,
    private val hGapPx: Int,
    private val vGapPx: Int
) : ViewGroup(context) {

    private var stacked = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).coerceAtLeast(0)
        val childSpec = MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST)
        val heightUnspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val title = getChildAt(0)
        val controls = if (childCount > 1) getChildAt(1) else null
        title.measure(childSpec, heightUnspec)
        controls?.measure(childSpec, heightUnspec)
        val titleW = title.measuredWidth
        val controlsW = controls?.measuredWidth ?: 0
        // صف واحد لو العرض سامح، وصفين بس لما يكون ضيق (زي البورتريه مع أسماء طويلة).
        stacked = controls != null && titleW + hGapPx + controlsW > availW
        val height = if (stacked) {
            title.measuredHeight + vGapPx + (controls?.measuredHeight ?: 0)
        } else {
            maxOf(title.measuredHeight, controls?.measuredHeight ?: 0)
        }
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            height + paddingTop + paddingBottom
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val availW = (r - l) - paddingLeft - paddingRight
        val title = getChildAt(0)
        val controls = if (childCount > 1) getChildAt(1) else null
        if (stacked && controls != null) {
            val tw = title.measuredWidth.coerceAtMost(availW)
            title.layout(paddingLeft, paddingTop, paddingLeft + tw, paddingTop + title.measuredHeight)
            val cw = controls.measuredWidth.coerceAtMost(availW)
            val cy = paddingTop + title.measuredHeight + vGapPx
            val cx = paddingLeft + (availW - cw).coerceAtLeast(0)
            controls.layout(cx, cy, cx + cw, cy + controls.measuredHeight)
        } else {
            val rowH = b - t - paddingTop - paddingBottom
            val ty = paddingTop + ((rowH - title.measuredHeight) / 2).coerceAtLeast(0)
            title.layout(paddingLeft, ty, paddingLeft + title.measuredWidth, ty + title.measuredHeight)
            if (controls != null) {
                val cw = controls.measuredWidth
                val cx = paddingLeft + (availW - cw).coerceAtLeast(0)
                val cy = paddingTop + ((rowH - controls.measuredHeight) / 2).coerceAtLeast(0)
                controls.layout(cx, cy, cx + cw, cy + controls.measuredHeight)
            }
        }
    }
}
