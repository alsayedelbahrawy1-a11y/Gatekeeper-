package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Distinct completion alerts:
 * - Focus session end: firm vibration pattern + system alarm/notification sound.
 * - Break end: gentler, uplifting synthesized harmonic bell chime + soft double-pulse vibration.
 */
object SessionEndAlert {

    private val handler = Handler(Looper.getMainLooper())
    /** آخر رنّة اتشغّلت، عشان تتوقف قبل تشغيل اللي بعدها. */
    private var lastRingtone: android.media.Ringtone? = null

    private val alarmAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    fun fire(context: Context) {
        fire(context, null)
    }

    fun fire(context: Context, onComplete: (() -> Unit)?) {
        vibrateFocusEnd(context)
        soundFocusEnd(context, onComplete)
    }

    fun fire(activity: Activity) {
        val vibrated = vibrateFocusEnd(activity)
        soundFocusEnd(activity, null)
        if (!vibrated) haptic(activity)
    }

    fun fireBreakEnd(context: Context) {
        fireBreakEnd(context, null)
    }

    fun fireBreakEnd(context: Context, onComplete: (() -> Unit)?) {
        vibrateBreakEnd(context)
        soundBreakChime(onComplete)
    }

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

    private fun vibrateFocusEnd(context: Context): Boolean {
        val pattern = longArrayOf(0L, 220L, 140L, 220L, 140L, 420L)
        val vibrator = vibratorFor(context) ?: return false
        return try {
            if (!vibrator.hasVibrator()) {
                false
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
            false
        }
    }

    private fun vibrateBreakEnd(context: Context): Boolean {
        val timings = longArrayOf(0L, 110L, 170L, 145L)
        val amplitudes = intArrayOf(0, 92, 0, 128)
        val vibrator = vibratorFor(context) ?: return false
        return try {
            if (!vibrator.hasVibrator()) {
                false
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = if (vibrator.hasAmplitudeControl()) {
                        VibrationEffect.createWaveform(timings, amplitudes, -1)
                    } else {
                        VibrationEffect.createWaveform(timings, -1)
                    }
                    try {
                        vibrator.vibrate(effect, alarmAttributes)
                    } catch (_: Throwable) {
                        vibrator.vibrate(effect)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun haptic(activity: Activity) {
        try {
            activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        } catch (_: Throwable) {
        }
    }

    private fun soundFocusEnd(context: Context, onComplete: (() -> Unit)?) {
        val app = context.applicationContext
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(app, uri) else null
            if (ringtone != null) {
                // رنّة سابقة ممكن تكون لسه شغّالة لو اتطلبت مرتين ورا بعض: بنوقفها الأول.
                try {
                    lastRingtone?.stop()
                } catch (_: Throwable) {
                }
                lastRingtone = ringtone
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = false
                ringtone.audioAttributes = alarmAttributes
                ringtone.play()
                handler.postDelayed({
                    try {
                        ringtone.stop()
                    } catch (_: Throwable) {
                    } finally {
                        if (lastRingtone === ringtone) lastRingtone = null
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

    /** Synthesizes a warm ascending major triad chime (C5 -> E5 -> G5) with soft exponential decay. */
    private fun soundBreakChime(onComplete: (() -> Unit)?) {
        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 22050
                val totalSec = 1.45
                val numSamples = (sampleRate * totalSec).toInt()
                val pcm = ShortArray(numSamples)

                data class Note(val freqHz: Double, val startSec: Double, val decay: Double, val gain: Double)
                val notes = arrayOf(
                    Note(523.25, 0.00, 4.2, 0.34), // C5
                    Note(659.25, 0.16, 3.8, 0.32), // E5
                    Note(783.99, 0.32, 3.0, 0.36)  // G5
                )

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    var sample = 0.0
                    for (n in notes) {
                        val dt = t - n.startSec
                        if (dt < 0.0) continue
                        val attack = (dt / 0.022).coerceIn(0.0, 1.0)
                        val env = attack * exp(-n.decay * dt)
                        val fundamental = sin(2.0 * PI * n.freqHz * dt)
                        val harmonic = 0.22 * sin(2.0 * PI * (n.freqHz * 2.0) * dt) * exp(-2.0 * dt)
                        sample += (fundamental + harmonic) * env * n.gain
                    }
                    val fadeOut = ((totalSec - t) / 0.08).coerceIn(0.0, 1.0)
                    val clamped = (sample * fadeOut).coerceIn(-0.92, 0.92)
                    pcm[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
                }

                val byteCount = pcm.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(alarmAttributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioTrack not initialized")
                }
                track.write(pcm, 0, pcm.size)
                track.setVolume(0.65f)
                track.play()
                Thread.sleep(1600L)
            } catch (_: Throwable) {
                try {
                    val tone = ToneGenerator(AudioManager.STREAM_ALARM, 45)
                    tone.startTone(ToneGenerator.TONE_PROP_ACK, 260)
                    Thread.sleep(500L)
                    tone.release()
                } catch (_: Throwable) {
                }
            } finally {
                try {
                    track?.stop()
                } catch (_: Throwable) {
                }
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
                if (onComplete != null) {
                    handler.post { onComplete() }
                }
            }
        }.start()
    }
}
