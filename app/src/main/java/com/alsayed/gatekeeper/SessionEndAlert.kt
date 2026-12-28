package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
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
 *
 * الصوت بيتشغّل على ستريم المنبّه (alarm) مش على ستريم الإشعارات، عشان يسمع
 * والموبايل على صامت أو فايبريت. لو الجهاز في صامت تام أو المنبهات متقفلة من
 * Do Not Disturb، مفيش حاجة تقدر تتخطى ده من غير إذن DND، ومش بنطلبه.
 * مفيش مكتبة زيادة، والتطبيق مش بيقع في أي حالة.
 */
object SessionEndAlert {

    private val handler = Handler(Looper.getMainLooper())

    private val alarmAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    /** التنبيه من أي حتة في التطبيق، حتى لو مفيش شاشة قدام المستخدم. */
    fun fire(context: Context) {
        fire(context, null)
    }

    /** نفس [fire] مع callback يتنادى بعد ما صوت التنبيه يقف/يتحرّر (مفيد لـgoAsync). */
    fun fire(context: Context, onComplete: (() -> Unit)?) {
        vibrate(context)
        sound(context, onComplete)
    }

    /** نفس التنبيه من شاشة موجودة: لو مفيش رجّة، بنعمل haptic بدلها. */
    fun fire(activity: Activity) {
        val vibrated = vibrate(activity)
        sound(activity, null)
        if (!vibrated) haptic(activity)
    }

    /**
     * على أندرويد ١٢ وطالع الخدمة بترجّع VibratorManager، مش Vibrator،
     * فبناخده بالكلاس بتاعه. أقل من ١٢ بيفضل زي ما هو.
     */
    private fun vibratorFor(context: Context): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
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
        val vibrator = vibratorFor(context) ?: return false
        return try {
            if (!vibrator.hasVibrator()) {
                false
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // نفس ستريم المنبّه، عشان الرجّة متتقفلش وهي على صامت.
                    try {
                        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1), alarmAttributes)
                    } catch (_: Throwable) {
                        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                    }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, -1)
                }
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

    private fun sound(context: Context, onComplete: (() -> Unit)?) {
        val app = context.applicationContext
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(app, uri) else null
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = false
                ringtone.audioAttributes = alarmAttributes
                ringtone.play()
                handler.postDelayed({
                    try {
                        ringtone.stop()
                    } catch (_: Throwable) {
                    } finally {
                        onComplete?.invoke()
                    }
                }, 2500L)
                return
            }
        } catch (_: Throwable) {
        }
        try {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 85)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 700)
            handler.postDelayed({
                try {
                    tone.release()
                } catch (_: Throwable) {
                } finally {
                    onComplete?.invoke()
                }
            }, 1500L)
            return
        } catch (_: Throwable) {
        }
        onComplete?.invoke()
    }
}
