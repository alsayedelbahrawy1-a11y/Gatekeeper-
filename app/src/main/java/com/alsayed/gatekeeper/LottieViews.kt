package com.alsayed.gatekeeper

import android.content.Context
import android.widget.ImageView
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable

/**
 * تحميل ملفات dotLottie من res/raw في ImageView عادي.
 * بنستخدم LottieDrawable مباشرة بدل LottieAnimationView عشان التطبيق مش معتمد على AppCompat،
 * و LottieAnimationView بيمتد AppCompatImageView.
 */
object LottieViews {

    fun view(context: Context, rawId: Int, loop: Boolean, alphaValue: Float = 1f): ImageView {
        val imageView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = alphaValue
        }
        val drawable = LottieDrawable().apply {
            repeatCount = if (loop) LottieDrawable.INFINITE else 0
        }
        imageView.setImageDrawable(drawable)
        LottieCompositionFactory.fromRawRes(context, rawId).addListener { composition ->
            drawable.composition = composition
            drawable.playAnimation()
            imageView.invalidate()
        }
        return imageView
    }
}
