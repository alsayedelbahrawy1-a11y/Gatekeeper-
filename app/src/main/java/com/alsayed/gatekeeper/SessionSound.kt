package com.alsayed.gatekeeper

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * صوت خلفية وقت الجلسة: MediaPlayer بيلف على الملف المختار على ستريم الموسيقى
 * بصوت هادي (0.6) عشان يفضل تحت كل حاجة.
 *
 * مفيش تسريب: كل مسار بيقفل الـplayer الأول، وأي فشل في فتح الملف بيتساب من غير كراش.
 */
object SessionSound {

    const val OFF = "off"
    const val RAIN = "rain"
    const val MORNING = "morning"

    private const val VOLUME = 0.6f

    private var player: MediaPlayer? = null
    private var currentKey: String = OFF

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

    /** بتشغّل الصوت المختار، أو بتقفل لو الاختيار off. آمنة لو اتندهت أكتر من مرة. */
    fun start(context: Context, key: String) {
        val app = context.applicationContext
        val raw = rawId(key)
        if (raw == null) {
            stop()
            return
        }
        if (player != null && currentKey == key) {
            resume()
            return
        }
        stop()
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val descriptor = app.resources.openRawResourceFd(raw)
            if (descriptor == null) {
                mp.release()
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
        } catch (_: Throwable) {
            try {
                mp?.release()
            } catch (_: Throwable) {
            }
            player = null
            currentKey = OFF
        }
    }

    fun pause() {
        val mp = player ?: return
        try {
            if (mp.isPlaying) mp.pause()
        } catch (_: Throwable) {
        }
    }

    fun resume() {
        val mp = player ?: return
        try {
            if (!mp.isPlaying) mp.start()
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        val mp = player
        player = null
        currentKey = OFF
        if (mp == null) return
        try {
            if (mp.isPlaying) mp.stop()
        } catch (_: Throwable) {
        }
        try {
            mp.release()
        } catch (_: Throwable) {
        }
    }
}
