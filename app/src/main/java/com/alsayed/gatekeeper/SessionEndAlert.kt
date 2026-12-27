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
 * مفيش إذن ولا مكتبة زيادة: لو الرجّة مش متاحة على الجهاز (أو مرفوضة) بنرجع للـhaptic
 * العادي، ولو مفيش صوت بنعمل نغمة من الـToneGenerator. التطبيق مش بيقع في أي حالة.
 */
object SessionEndAlert {

    private val handler = Handler(Looper.getMainLooper())

    fun fire(activity: Activity) {
        vibrate(activity)
        sound(activity)
    }

    private fun vibrate(activity: Activity) {
        val pattern = longArrayOf(0L, 220L, 140L, 220L, 140L, 420L)
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (activity.getSystemService(Context.VIBRATOR_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                legacyVibrator(activity)
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                return
            }
        } catch (_: Throwable) {
            // مفيش إذن أو الجهاز مش بيدعم الرجّة — بنكمل للـhaptic.
        }
        try {
            activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyVibrator(activity: Activity): Vibrator? =
        activity.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private fun sound(activity: Activity) {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(activity.applicationContext, uri) else null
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
