package com.alsayed.gatekeeper

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper

/**
 * صوت خلفية وقت الجلسة: MediaPlayer بيلف على الملف المختار (أو ملف محلي مخصص)
 * مع تلاشي ناعم 1.5 ثانية، مستوى صوت محفوظ، واحترام كامل لـ AudioFocus.
 */
object SessionSound {

    const val OFF = "off"
    const val RAIN = "rain"
    const val MORNING = "morning"
    const val CUSTOM = "custom"

    private const val FADE_DURATION_MS = 1500L
    private const val FADE_STEPS = 15
    private const val FADE_STEP_MS = FADE_DURATION_MS / FADE_STEPS
    private const val DUCK_VOLUME_FLOOR = 0.16f

    private val handler = Handler(Looper.getMainLooper())
    private var fadeRunnable: Runnable? = null
    private var fadeToken = 0

    private var player: MediaPlayer? = null
    private var currentKey: String = OFF
    private var currentCustomUri: String = ""
    private var targetVolume: Float = 0.6f
    private var appliedVolume: Float = 0f
    private var isDucked = false
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var pausedByFocusLoss = false

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val mp = player ?: return@OnAudioFocusChangeListener
        try {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    cancelFade()
                    pausedByFocusLoss = false
                    isDucked = false
                    if (mp.isPlaying) mp.pause()
                    abandonFocus()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    cancelFade()
                    if (mp.isPlaying) {
                        pausedByFocusLoss = true
                        mp.pause()
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    isDucked = true
                    val duckVol = minOf(DUCK_VOLUME_FLOOR, targetVolume * 0.35f)
                    fadeTo(duckVol, durationMs = 350L)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    isDucked = false
                    if (pausedByFocusLoss) {
                        pausedByFocusLoss = false
                        if (!mp.isPlaying) {
                            appliedVolume = 0f
                            mp.setVolume(0f, 0f)
                            mp.start()
                        }
                    }
                    fadeTo(targetVolume, durationMs = 700L)
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun next(key: String): String = next(key, hasCustom = false)

    fun next(key: String, hasCustom: Boolean): String = when (key) {
        OFF -> RAIN
        RAIN -> MORNING
        MORNING -> if (hasCustom) CUSTOM else OFF
        else -> OFF
    }

    fun label(key: String): String = when (key) {
        RAIN -> "Rain"
        MORNING -> "Morning"
        CUSTOM -> "Custom"
        else -> "Off"
    }

    fun label(context: Context, key: String): String = when (key) {
        CUSTOM -> Prefs.soundCustomName(context).takeIf { it.isNotBlank() }?.let {
            if (it.length > 14) it.take(12) + "\u2026" else it
        } ?: "Custom"
        else -> label(key)
    }

    private fun rawId(key: String): Int? = when (key) {
        RAIN -> R.raw.rain_loop
        MORNING -> R.raw.morning_loop
        else -> null
    }

    private fun cancelFade() {
        fadeToken++
        fadeRunnable?.let { handler.removeCallbacks(it) }
        fadeRunnable = null
    }

    private fun fadeTo(target: Float, durationMs: Long = FADE_DURATION_MS, onDone: (() -> Unit)? = null) {
        cancelFade()
        val mp = player ?: run {
            onDone?.invoke()
            return
        }
        val safeTarget = target.coerceIn(0f, 1f)
        val start = appliedVolume
        if (durationMs <= 0L || kotlin.math.abs(safeTarget - start) < 0.005f) {
            appliedVolume = safeTarget
            try {
                mp.setVolume(safeTarget, safeTarget)
            } catch (_: Throwable) {
            }
            onDone?.invoke()
            return
        }
        val token = ++fadeToken
        val steps = FADE_STEPS
        val stepDelay = (durationMs / steps).coerceAtLeast(16L)
        var step = 0
        val task = object : Runnable {
            override fun run() {
                if (token != fadeToken) return
                val cur = player
                if (cur == null) {
                    onDone?.invoke()
                    return
                }
                step++
                val frac = (step.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                val v = start + (safeTarget - start) * frac
                appliedVolume = v
                try {
                    cur.setVolume(v, v)
                } catch (_: Throwable) {
                    onDone?.invoke()
                    return
                }
                if (step >= steps) {
                    fadeRunnable = null
                    onDone?.invoke()
                } else {
                    handler.postDelayed(this, stepDelay)
                }
            }
        }
        fadeRunnable = task
        handler.post(task)
    }

    fun setTargetVolume(volume: Float) {
        targetVolume = volume.coerceIn(0.05f, 1.0f)
        val mp = player ?: return
        if (isDucked) return
        try {
            if (mp.isPlaying) {
                cancelFade()
                appliedVolume = targetVolume
                mp.setVolume(targetVolume, targetVolume)
            }
        } catch (_: Throwable) {
        }
    }

    private fun requestFocus(context: Context): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        audioManager = manager
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener(focusListener)
            .setWillPauseWhenDucked(false)
            .build()
            .also { focusRequest = it }
        return try {
            manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Throwable) {
            true
        }
    }

    private fun abandonFocus() {
        val req = focusRequest ?: return
        try {
            audioManager?.abandonAudioFocusRequest(req)
        } catch (_: Throwable) {
        }
    }

    /** بتشغّل الصوت المختار بتلاشي دخول 1.5 ثانية. آمنة لو اتندهت أكتر من مرة. */
    fun start(context: Context, key: String) {
        val app = context.applicationContext
        targetVolume = Prefs.soundVolume(app)
        val customUriStr = if (key == CUSTOM) Prefs.soundCustomUri(app) else ""
        val raw = rawId(key)

        if (key == OFF || (raw == null && (key != CUSTOM || customUriStr.isBlank()))) {
            stop(immediate = false)
            return
        }

        if (player != null && currentKey == key && currentCustomUri == customUriStr) {
            if (requestFocus(app)) {
                pausedByFocusLoss = false
                isDucked = false
                try {
                    if (player?.isPlaying != true) {
                        appliedVolume = 0f
                        player?.setVolume(0f, 0f)
                        player?.start()
                    }
                    fadeTo(targetVolume, FADE_DURATION_MS)
                } catch (_: Throwable) {
                }
            }
            return
        }

        releasePlayerNow()
        if (!requestFocus(app)) return

        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            mp.setAudioAttributes(audioAttributes)
            if (key == CUSTOM) {
                val uri = Uri.parse(customUriStr)
                mp.setDataSource(app, uri)
            } else {
                val descriptor = app.resources.openRawResourceFd(raw!!)
                if (descriptor == null) {
                    mp.release()
                    abandonFocus()
                    return
                }
                descriptor.use { fd ->
                    mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                }
            }
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.prepare()
            mp.start()
            player = mp
            currentKey = key
            currentCustomUri = customUriStr
            appliedVolume = 0f
            isDucked = false
            pausedByFocusLoss = false
            fadeTo(targetVolume, FADE_DURATION_MS)
        } catch (_: Throwable) {
            try {
                mp?.release()
            } catch (_: Throwable) {
            }
            player = null
            currentKey = OFF
            currentCustomUri = ""
            appliedVolume = 0f
            pausedByFocusLoss = false
            isDucked = false
            abandonFocus()
        }
    }

    fun pause() {
        pausedByFocusLoss = false
        val mp = player ?: run {
            abandonFocus()
            return
        }
        try {
            if (mp.isPlaying) {
                fadeTo(0f, FADE_DURATION_MS) {
                    try {
                        if (player === mp && mp.isPlaying) mp.pause()
                    } catch (_: Throwable) {
                    }
                    abandonFocus()
                }
                return
            }
        } catch (_: Throwable) {
        }
        abandonFocus()
    }

    fun resume() {
        val manager = audioManager
        val req = focusRequest
        if (manager != null && req != null) {
            val granted = try {
                manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } catch (_: Throwable) {
                true
            }
            if (!granted) return
        }
        pausedByFocusLoss = false
        isDucked = false
        val mp = player ?: return
        try {
            if (!mp.isPlaying) {
                appliedVolume = 0f
                mp.setVolume(0f, 0f)
                mp.start()
            }
            fadeTo(targetVolume, FADE_DURATION_MS)
        } catch (_: Throwable) {
        }
    }

    fun stop() = stop(immediate = false)

    fun stop(immediate: Boolean) {
        if (immediate || player == null) {
            releasePlayerNow()
            return
        }
        val mp = player ?: return
        fadeTo(0f, FADE_DURATION_MS) {
            if (player === mp) {
                releasePlayerNow()
            }
        }
    }

    private fun releasePlayerNow() {
        cancelFade()
        val mp = player
        player = null
        currentKey = OFF
        currentCustomUri = ""
        appliedVolume = 0f
        isDucked = false
        pausedByFocusLoss = false
        if (mp != null) {
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Throwable) {
            }
            try {
                mp.release()
            } catch (_: Throwable) {
            }
        }
        abandonFocus()
    }
}
