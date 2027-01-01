package com.alsayed.gatekeeper

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.lang.ref.WeakReference
import java.security.SecureRandom

/**
 * الحارس اللي واقف بين المستخدم وبين إنه يشيل تطبيق من القايمة المقيدة.
 *
 * إضافة تطبيق للقايمة بتفضل فورية. الشيل بقى محتاج كود طويل عشوائي بيتعرض على الشاشة،
 * مش بيتحدد ومش بيتنسخ، وخانة الكتابة بترفض اللصق — لازم يتكتب بالإيد.
 * الكود بيتولّد من SecureRandom في كل محاولة، وعايش في الذاكرة بس (مش بيتحفظ في أي مكان)،
 * ومطابقة بالحرف هي وحدها اللي بتشيل الحجب؛ أي حاجة تانية التطبيق بيفضل مقيد.
 */
object UnblockChallenge {

    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%^&*-_=+?"

    private val random = SecureRandom()

    /** dialog واحد بس في نفس الوقت، من غير تسريب مرجع للـActivity. */
    private var activeDialog: WeakReference<Dialog>? = null
    private var activeOwner: WeakReference<Activity>? = null

    fun dismissIfFor(activity: Activity) {
        if (activeOwner?.get() !== activity) return
        val dialog = activeDialog?.get()
        activeDialog = null
        activeOwner = null
        if (dialog != null) {
            try {
                dialog.setOnDismissListener(null)
            } catch (_: Throwable) {
            }
            if (dialog.isShowing) {
                try {
                    dialog.dismiss()
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * نقطة الدخول الوحيدة: بيفتح التحدي لـ [appLabel].
     * [onPassed] بيتنفذ لو الكود اتكتب بالحرف، و[onClosed] بيتنفذ أول ما الديالوج يقفل
     * (نجح أو اتلغى) عشان اللي نادى يقدر يعيد رسم السطر.
     */
    fun request(
        activity: Activity,
        appLabel: String,
        onPassed: () -> Unit,
        onClosed: () -> Unit = {},
        eyebrow: String = "Unblock challenge",
        title: String = "Type the code to unblock $appLabel",
        description: String = "Removing a block is the one move that makes the guard weaker, so it has to be typed by hand. Adding an app stays instant.",
        confirmLabel: String = "Unblock"
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onClosed()
            return
        }
        val existing = activeDialog?.get()
        if (existing != null && existing.isShowing) {
            onClosed()
            return
        }

        val ctx: Context = activity
        var code = newCode()
        var passed = false
        var allowProgrammaticEdit = false

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(
                Ui.dp(ctx, 20), Ui.dp(ctx, 20), Ui.dp(ctx, 20), Ui.dp(ctx, 18)
            )
        }

        root.addView(Ui.capsLabel(ctx, eyebrow, Ui.SAGE))

        root.addView(TextView(ctx).apply {
            text = title
            typeface = Ui.SERIF
            textSize = 21f
            setTextColor(Ui.TEXT)
            setPadding(0, Ui.dp(ctx, 8), 0, 0)
        })

        root.addView(TextView(ctx).apply {
            text = description
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(ctx, 6), 0, 0)
        })

        // الكود نفسه: مش قابل للتحديد ولا للنسخ ولا للضغط الطويل.
        val codeView = TextView(ctx).apply {
            typeface = Typeface.MONOSPACE
            textSize = 17f
            setTextColor(Ui.TEXT)
            letterSpacing = 0.06f
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            setTextIsSelectable(false)
            isLongClickable = false
            setPadding(
                Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14)
            )
            background = Ui.cardBg(ctx, Ui.SURFACE_2, 14)
            text = format(code)
        }
        root.addView(codeView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(ctx, 14) })

        val errorView = TextView(ctx).apply {
            text = "That was not it. A new code is above."
            typeface = Ui.SANS
            textSize = 12.5f
            setTextColor(Ui.RED)
            visibility = View.GONE
            setPadding(0, Ui.dp(ctx, 10), 0, 0)
        }
        root.addView(errorView)

        val pasteFilter = InputFilter { source, start, end, dest, dstart, dend ->
            if (allowProgrammaticEdit || source == null) return@InputFilter null
            val added = end - start
            val replaced = dend - dstart
            if (added > 1 && added - replaced > 1) {
                dest.subSequence(dstart, dend)
            } else {
                null
            }
        }

        // خانة الكتابة: لصق ممنوع، واقتراحات الحافظة الجماعية مرفوضة، وضغط طويل ممنوع.
        val input = object : EditText(ctx) {
            override fun onTextContextMenuItem(id: Int): Boolean = true
        }.apply {
            hint = "Type the code here"
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Typeface.MONOSPACE
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            textSize = 16f
            letterSpacing = 0.04f
            isSingleLine = false
            minLines = 2
            maxLines = 3
            filters = arrayOf(pasteFilter)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setLongClickable(false)
            setBackground(Ui.cardBg(ctx, Ui.SURFACE_2, 14))
            setPadding(
                Ui.dp(ctx, 14), Ui.dp(ctx, 12), Ui.dp(ctx, 14), Ui.dp(ctx, 12)
            )
        }
        root.addView(input, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(ctx, 12) })

        lateinit var dialog: Dialog

        val submit = Ui.creamButton(ctx, confirmLabel) {
            val typed = input.text.toString().filterNot { it.isWhitespace() }
            if (typed == code) {
                passed = true
                dialog.dismiss()
            } else {
                // كل محاولة فاشلة = كود جديد، والقديم مبقاش صالح.
                code = newCode()
                codeView.text = format(code)
                allowProgrammaticEdit = true
                try {
                    input.setText("")
                } finally {
                    allowProgrammaticEdit = false
                }
                errorView.visibility = View.VISIBLE
            }
        }
        root.addView(submit, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            Ui.dp(ctx, 54)
        ).apply { topMargin = Ui.dp(ctx, 16) })

        val cancel = Ui.ghostButton(ctx, "Keep it blocked", Ui.MUTED) { dialog.dismiss() }
        root.addView(cancel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val scroller = ScrollView(ctx).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            clipToPadding = false
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 18), Ui.dp(ctx, 18), Ui.dp(ctx, 18))
            addView(root)
        }

        dialog = Dialog(activity)
        dialog.setContentView(scroller)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener {
            if (activeDialog?.get() === dialog) {
                activeDialog = null
                activeOwner = null
            }
            code = ""
            if (passed) onPassed()
            onClosed()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.6f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        try {
            activeDialog = WeakReference(dialog)
            activeOwner = WeakReference(activity)
            dialog.show()
            dialog.window?.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
        } catch (_: Throwable) {
            if (activeDialog?.get() === dialog) {
                activeDialog = null
                activeOwner = null
            }
            onClosed()
        }
    }

    /** كود من 45 لـ 60 حرف: كابيتال وسمول وأرقام ورموز، ومضمون إن كل نوع فيهم موجود. */
    private fun newCode(): String {
        val length = 45 + random.nextInt(16)
        val all = UPPER + LOWER + DIGITS + SYMBOLS
        val chars = CharArray(length) { all[random.nextInt(all.length)] }
        listOf(UPPER, LOWER, DIGITS, SYMBOLS).forEach { set ->
            var slot = random.nextInt(length)
            var guard = 0
            while (guard < 64 && chars[slot] in set) {
                slot = random.nextInt(length)
                guard++
            }
            chars[slot] = set[random.nextInt(set.length)]
        }
        return String(chars)
    }

    /** تقسيم الكود لمجموعات صغيرة في سطرين، عشان يتقرا من على الشاشة. */
    private fun format(code: String): String =
        code.chunked(8).chunked(4).joinToString("\n") { groups -> groups.joinToString(" ") }
}
