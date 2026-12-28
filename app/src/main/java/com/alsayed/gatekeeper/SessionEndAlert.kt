package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants

/**
 * تنبيه آخر جلسة التركيز: رجّة قصيرة + صوت، عشان يبان حتى لو مش باصص على الموبايل.
 *
 * [fire] بالـContext بيتنادى من أي حتة (زي خدمة إمكانية الوصول) ومحتاجش شاشة،
 * و[fire] بالـActivity بيستخدم نفس الحاجة ويزوّد الـhaptic لما الجهاز ميلقاش رجّة.
 * مفيش إذن ولا مكتبة زيادة، والتطبيق مش بيقع في أي حالة.
 */
object SessionEndAlert {

    private val handler = Handler(Looper.getMainLooper())

    /** التنبيه من أي حتة في التطبيق، حتى لو مفيش شاشة قدام المستخدم. */
    fun fire(context: Context) {
        vibrate(context)
        sound(context)
    }

    /** نفس التنبيه من شاشة موجودة: لو مفيش رجّة، بنعمل haptic بدلها. */
    fun fire(activity: Activity) {
        val vibrated = vibrate(activity)
        sound(activity)
        if (!vibrated) haptic(activity)
    }

    private fun vibratorFor(context: Context): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            legacyVibrator(context)
        }
    } catch (_: Throwable) {
        null
    }

    @Suppress("DEPRECATION")
    private fun legacyVibrator(context: Context): Vibrator? =
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    /** بترجّع true لو الرجّة اشتغلت فعلًا. */
    private fun vibrate(context: Context): Boolean {
        val pattern = longArrayOf(0L, 220L, 140L, 220L, 140L, 420L)
        return try {
            val vibrator = vibratorFor(context)
            if (vibrator == null || !vibrator.hasVibrator()) {
                false
            } else {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                true
            }
        } catch (_: Throwable) {
            // مفيش إذن أو الجهاز مش بيدعم الرجّة — بنكمّل عادي.
            false
        }
    }

    private fun haptic(activity: Activity) {
        try {
            activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        } catch (_: Throwable) {
        }
    }

    private fun sound(context: Context) {
        val app = context.applicationContext
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(app, uri) else null
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = false
                ringtone.play()
                handler.postDelayed({
                    try {
                        ringtone.stop()
                    } catch (_: Throwable) {
                    }
                }, 2500L)
                return
            }
        } catch (_: Throwable) {
        }
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 700)
            handler.postDelayed({
                try {
                    tone.release()
                } catch (_: Throwable) {
                }
            }, 1500L)
        } catch (_: Throwable) {
        }
    }
}
