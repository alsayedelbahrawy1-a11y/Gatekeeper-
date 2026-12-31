package com.alsayed.gatekeeper

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

object ArchiveAudio {
    private var pool: SoundPool? = null
    private var stampId = 0
    private var waxId = 0
    private var chimeId = 0
    private var loaded = false

    fun warmUp(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val sp = SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(attrs)
                .build()
            val cat = ArchiveCatalog.loadCatalog(app)
            val res = app.resources
            val pkg = app.packageName
            val stampRes = res.getIdentifier(cat.sfxStampThud, "raw", pkg)
            val waxRes = res.getIdentifier(cat.sfxWaxCrack, "raw", pkg)
            val chimeRes = res.getIdentifier(cat.sfxBrassChime, "raw", pkg)
            if (stampRes != 0) stampId = sp.load(app, stampRes, 1)
            if (waxRes != 0) waxId = sp.load(app, waxRes, 1)
            if (chimeRes != 0) chimeId = sp.load(app, chimeRes, 1)
            pool = sp
        } catch (_: Throwable) {
            pool = null
        }
    }

    private fun play(context: Context, soundId: Int, volume: Float) {
        if (!loaded) warmUp(context)
        val sp = pool ?: return
        if (soundId <= 0) return
        try {
            sp.play(soundId, volume, volume, 1, 0, 1f)
        } catch (_: Throwable) {
        }
    }

    fun playStampThud(context: Context) = play(context, stampId, 0.85f)

    fun playWaxCrack(context: Context) = play(context, waxId, 0.78f)

    fun playBrassChime(context: Context) = play(context, chimeId, 0.72f)
}
