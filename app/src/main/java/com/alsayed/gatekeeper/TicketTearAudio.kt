package com.alsayed.gatekeeper

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.Random
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

object TicketTearAudio {

    private const val SAMPLE_RATE = 44100
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile
    private var tickBusy = false

    private val attributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    @Volatile
    private var tickPcm: ShortArray? = null

    @Volatile
    private var ripPcm: ShortArray? = null

    fun warmUp() {
        if (tickPcm != null && ripPcm != null) return
        executor.execute {
            ensureBuffers()
        }
    }

    private fun ensureBuffers() {
        if (tickPcm == null) tickPcm = synthFiberTick()
        if (ripPcm == null) ripPcm = synthPaperRip()
    }

    private fun synthFiberTick(): ShortArray {
        val durSec = 0.036
        val count = (SAMPLE_RATE * durSec).toInt()
        val raw = DoubleArray(count)
        val rng = Random(4211L)

        val fc = 2150.0
        val q = 1.5
        val omega = 2.0 * PI * fc / SAMPLE_RATE
        val alpha = sin(omega) / (2.0 * q)
        val a0 = 1.0 + alpha
        val b0 = alpha / a0
        val b2 = -alpha / a0
        val a1 = (-2.0 * cos(omega)) / a0
        val a2 = (1.0 - alpha) / a0

        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        var maxAbs = 0.0001

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val x0 = rng.nextDouble() * 2.0 - 1.0
            val y0 = b0 * x0 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0

            val attack = (t / 0.0025).coerceIn(0.0, 1.0)
            val env = attack * exp(-115.0 * t)
            val s = y0 * env
            raw[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }

        val gain = 0.72 / maxAbs
        return ShortArray(count) { i ->
            val clamped = (raw[i] * gain).coerceIn(-0.96, 0.96)
            (clamped * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun synthPaperRip(): ShortArray {
        val durSec = 0.30
        val count = (SAMPLE_RATE * durSec).toInt()
        val raw = DoubleArray(count)
        val rng = Random(9137L)

        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        var maxAbs = 0.0001

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val prog = (t / durSec).coerceIn(0.0, 1.0)

            val fc = 980.0 + prog * 1970.0
            val q = 1.05
            val omega = 2.0 * PI * fc / SAMPLE_RATE
            val alpha = sin(omega) / (2.0 * q)
            val a0 = 1.0 + alpha
            val b0 = alpha / a0
            val b2 = -alpha / a0
            val a1 = (-2.0 * cos(omega)) / a0
            val a2 = (1.0 - alpha) / a0

            val x0 = rng.nextDouble() * 2.0 - 1.0
            val y0 = b0 * x0 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0

            val fiberFlutter = 0.48 + 0.52 * abs(sin(2.0 * PI * 36.0 * t))
            val microBurst = if (rng.nextDouble() < 0.015) 1.45 else 1.0
            val macroEnv = sin(prog * PI).coerceIn(0.0, 1.0) * (0.65 + 0.35 * prog)
            val s = y0 * macroEnv * fiberFlutter * microBurst
            raw[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }

        val gain = 0.88 / maxAbs
        return ShortArray(count) { i ->
            val clamped = (raw[i] * gain).coerceIn(-0.96, 0.96)
            (clamped * Short.MAX_VALUE).toInt().toShort()
        }
    }

    fun playFiberTick() {
        // السحب السريع بيدخل ١٢ تكة ورا بعض؛ لو التكة اللي قبلها لسه شغّالة بنتخطاها
        // عشان صوت التمزّق النهائي ميتأخرش.
        if (tickBusy) return
        tickBusy = true
        executor.execute {
            try {
                ensureBuffers()
                val pcm = tickPcm ?: return@execute
                playStaticBuffer(pcm, 0.65f, 60L)
            } finally {
                tickBusy = false
            }
        }
    }

    fun playPaperRip() {
        executor.execute {
            ensureBuffers()
            val pcm = ripPcm ?: return@execute
            playStaticBuffer(pcm, 0.95f, 340L)
        }
    }

    private fun playStaticBuffer(pcm: ShortArray, volume: Float, waitMs: Long) {
        var track: AudioTrack? = null
        try {
            val byteLen = pcm.size * 2
            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteLen)
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) return
            track.write(pcm, 0, pcm.size)
            track.setVolume(volume.coerceIn(0f, 1f))
            track.play()
            Thread.sleep(waitMs)
        } catch (_: Throwable) {
        } finally {
            try {
                track?.stop()
            } catch (_: Throwable) {
            }
            try {
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }
}
