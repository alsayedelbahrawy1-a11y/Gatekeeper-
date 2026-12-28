package com.alsayed.gatekeeper

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer

/**
 * صوت خلفية وقت الجلسة: MediaPlayer بيلف على الملف المختار على ستريم الموسيقى
 * بصوت هادي (0.6) مع احترام AudioFocus عشان ميشتغلش فوق مكالمة أو صوت تاني.
 *
 * مفيش تسريب: كل مسار بيقفل الـplayer الأول، وأي فشل في فتح الملف بيتساب من غير كراش.
 */
object SessionSound {

    const val OFF = "off"
    const val RAIN = "rain"
    const val MORNING = "morning"

    private const val VOLUME = 0.6f
    private const val DUCK_VOLUME = 0.2f

    private var player: MediaPlayer? = null
    private var currentKey: String = OFF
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
                    pausedByFocusLoss = false
                    if (mp.isPlaying) mp.pause()
                    abandonFocus()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (mp.isPlaying) {
                        pausedByFocusLoss = true
                        mp.pause()
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    mp.setVolume(DUCK_VOLUME, DUCK_VOLUME)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    mp.setVolume(VOLUME, VOLUME)
                    if (pausedByFocusLoss) {
                        pausedByFocusLoss = false
                        if (!mp.isPlaying) mp.start()
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun next(key: String): String = when (key) {
        OFF -> RAIN
        RAIN -> MORNING
        else -> OFF
    }

    fun label(key: String): String = when (key) {
        RAIN -> "Rain"
        MORNING -> "Morning"
        else -> "Off"
    }

    private fun rawId(key: String): Int? = when (key) {
        RAIN -> R.raw.rain_loop
        MORNING -> R.raw.morning_loop
        else -> null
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

    /** بتشغّل الصوت المختار، أو بتقفل لو الاختيار off. آمنة لو اتندهت أكتر من مرة. */
    fun start(context: Context, key: String) {
        val app = context.applicationContext
        val raw = rawId(key)
        if (raw == null) {
            stop()
            return
        }
        if (player != null && currentKey == key) {
            if (requestFocus(app)) {
                pausedByFocusLoss = false
                try {
                    player?.setVolume(VOLUME, VOLUME)
                } catch (_: Throwable) {
                }
                resumeInternal()
            }
            return
        }
        stop()
        if (!requestFocus(app)) return
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            mp.setAudioAttributes(audioAttributes)
            val descriptor = app.resources.openRawResourceFd(raw)
            if (descriptor == null) {
                mp.release()
                abandonFocus()
                return
            }
            descriptor.use { fd ->
                mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            mp.isLooping = true
            mp.setVolume(VOLUME, VOLUME)
            mp.prepare()
            mp.start()
            player = mp
            currentKey = key
            pausedByFocusLoss = false
        } catch (_: Throwable) {
            try {
                mp?.release()
            } catch (_: Throwable) {
            }
            player = null
            currentKey = OFF
            pausedByFocusLoss = false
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
            if (mp.isPlaying) mp.pause()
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
        resumeInternal()
    }

    private fun resumeInternal() {
        val mp = player ?: return
        try {
            mp.setVolume(VOLUME, VOLUME)
            if (!mp.isPlaying) mp.start()
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        val mp = player
        player = null
        currentKey = OFF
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
