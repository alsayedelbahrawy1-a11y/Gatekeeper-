package com.alsayed.gatekeeper

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import kotlin.math.abs

/**
 * Gapless dual-MediaPlayer ping-pong ambient audio engine.
 * Prepares the idle player at (duration - 1800ms) and performs a linear 1600ms
 * crossfade starting at (duration - 1600ms) with AudioFocus ducking (35%).
 */
object SessionSound {

    const val OFF = "off"
    const val RAIN = "rain"
    const val MORNING = "morning"
    const val CUSTOM = "custom"

    private const val FADE_DURATION_MS = 1500L
    private const val FADE_STEPS = 20
    private const val CROSSFADE_PREPARE_LEAD_MS = 1800
    private const val CROSSFADE_START_LEAD_MS = 1600
    private const val CROSSFADE_DURATION_MS = 1600L
    private const val CROSSFADE_STEPS = 20
    private const val MIN_CROSSFADE_CLIP_MS = 4000
    private const val MONITOR_INTERVAL_MS = 100L
    private const val DUCK_FACTOR = 0.35f

    private val handler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var playerA: MediaPlayer? = null
    private var playerB: MediaPlayer? = null
    private var activeSlot: Int = 0
    private var preparedSlot: Int = -1
    private var preparingSlot: Int = -1
    private var activeDurationMs: Int = 0

    private var engineToken = 0
    private var fadeToken = 0
    private var crossfadeToken = 0
    private var fadeRunnable: Runnable? = null
    private var crossfadeRunnable: Runnable? = null
    private var monitorRunnable: Runnable? = null
    private var isCrossfading = false
    private var isPausedByUser = false
    private var pausedByFocusLoss = false
    private var isDucked = false
    private var isStopping = false

    fun isActiveFor(key: String, customUri: String): Boolean =
        activePlayer() != null && currentKey == key && currentCustomUri == customUri && !isStopping
    /** إحنا في نص الإيقاف التدريجي: ممنوع نرفع الصوت تاني أو نلغي الإيقاف. */
    private var isStopping = false

    private var currentKey: String = OFF
    private var currentCustomUri: String = ""
    private var targetVolume: Float = 0.6f
    private var appliedVolume: Float = 0f

    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private fun slotPlayer(slot: Int): MediaPlayer? = if (slot == 0) playerA else playerB

    private fun setSlotPlayer(slot: Int, mp: MediaPlayer?) {
        if (slot == 0) playerA = mp else playerB = mp
    }

    private fun activePlayer(): MediaPlayer? = slotPlayer(activeSlot)

    private fun idleSlot(): Int = 1 - activeSlot

    private fun desiredVolume(): Float =
        (if (isDucked) targetVolume * DUCK_FACTOR else targetVolume).coerceIn(0f, 1f)

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val mp = activePlayer() ?: return@OnAudioFocusChangeListener
        try {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    // تطبيق تاني خد الصوت نهائي: بنصفّر المحرك كله، فالخدمة تقدر تبدأ الصوت من جديد
                    // بدل ما يفضل ميت لآخر الجلسة.
                    releaseAllPlayers()
                    abandonFocus()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (isStopping) return@OnAudioFocusChangeListener
                    cancelFade()
                    stopMonitor()
                    if (mp.isPlaying) {
                        pausedByFocusLoss = true
                        mp.pause()
                    }
                    if (isCrossfading) {
                        slotPlayer(idleSlot())?.let { inc ->
                            if (inc.isPlaying) inc.pause()
                        }
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (isStopping) return@OnAudioFocusChangeListener
                    isDucked = true
                    if (!isCrossfading) {
                        fadeTo(desiredVolume(), durationMs = 350L)
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    // لو الجلسة خلصت والصوت بيقفل، رجوع التركيز الصوتي ميرجّعش الصوت يشتغل تاني.
                    if (isStopping) return@OnAudioFocusChangeListener
                    isDucked = false
                    if (pausedByFocusLoss && !isPausedByUser) {
                        pausedByFocusLoss = false
                        if (!mp.isPlaying) {
                            appliedVolume = 0f
                            mp.setVolume(0f, 0f)
                            mp.start()
                        }
                        if (isCrossfading) {
                            slotPlayer(idleSlot())?.let { inc ->
                                if (!inc.isPlaying) inc.start()
                            }
                        } else {
                            startMonitor()
                        }
                    }
                    if (!isCrossfading) {
                        fadeTo(desiredVolume(), durationMs = 700L)
                    }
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

    private fun configureDataSource(ctx: Context, mp: MediaPlayer, key: String, customUriStr: String): Boolean {
        mp.setAudioAttributes(audioAttributes)
        if (key == CUSTOM) {
            if (customUriStr.isBlank()) return false
            mp.setDataSource(ctx, Uri.parse(customUriStr))
            return true
        }
        val raw = rawId(key) ?: return false
        val descriptor = ctx.resources.openRawResourceFd(raw) ?: return false
        descriptor.use { fd ->
            mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
        }
        return true
    }

    private fun cancelFade() {
        fadeToken++
        fadeRunnable?.let { handler.removeCallbacks(it) }
        fadeRunnable = null
    }

    private fun cancelCrossfade(keepActiveOnly: Boolean) {
        crossfadeToken++
        crossfadeRunnable?.let { handler.removeCallbacks(it) }
        crossfadeRunnable = null
        isCrossfading = false
        if (keepActiveOnly) {
            val idle = idleSlot()
            releaseSlot(idle)
        }
    }

    private fun stopMonitor() {
        monitorRunnable?.let { handler.removeCallbacks(it) }
        monitorRunnable = null
    }

    private fun startMonitor() {
        stopMonitor()
        if (activeDurationMs < MIN_CROSSFADE_CLIP_MS || isPausedByUser || pausedByFocusLoss) return
        val token = engineToken
        val task = object : Runnable {
            override fun run() {
                if (token != engineToken || isPausedByUser || pausedByFocusLoss || isCrossfading) {
                    monitorRunnable = null
                    return
                }
                val active = activePlayer()
                val ctx = appContext
                if (active == null || ctx == null) {
                    monitorRunnable = null
                    return
                }
                try {
                    if (!active.isPlaying) {
                        monitorRunnable = null
                        return
                    }
                    val dur = active.duration
                    if (dur > 0) activeDurationMs = dur
                    if (activeDurationMs < MIN_CROSSFADE_CLIP_MS) {
                        active.isLooping = true
                        monitorRunnable = null
                        return
                    }
                    val pos = active.currentPosition
                    val remaining = activeDurationMs - pos
                    val idle = idleSlot()

                    if (remaining <= CROSSFADE_PREPARE_LEAD_MS && preparedSlot != idle && preparingSlot != idle) {
                        prepareIdlePlayerAsync(ctx, currentKey, currentCustomUri, idle, token)
                    }
                    if (remaining <= CROSSFADE_START_LEAD_MS && preparedSlot == idle) {
                        monitorRunnable = null
                        beginCrossfade(idle, token)
                        return
                    }
                } catch (_: Throwable) {
                }
                handler.postDelayed(this, MONITOR_INTERVAL_MS)
            }
        }
        monitorRunnable = task
        handler.postDelayed(task, MONITOR_INTERVAL_MS)
    }

    private fun prepareIdlePlayerAsync(
        ctx: Context,
        key: String,
        customUriStr: String,
        slot: Int,
        expectedEngineToken: Int
    ) {
        releaseSlot(slot)
        preparingSlot = slot
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            if (!configureDataSource(ctx, mp, key, customUriStr)) {
                mp.release()
                preparingSlot = -1
                return
            }
            mp.isLooping = false
            mp.setVolume(0f, 0f)
            setSlotPlayer(slot, mp)
            mp.setOnPreparedListener { readyMp ->
                if (expectedEngineToken != engineToken || slotPlayer(slot) !== readyMp || isPausedByUser) {
                    if (slotPlayer(slot) === readyMp) {
                        releaseSlot(slot)
                    } else {
                        try {
                            readyMp.release()
                        } catch (_: Throwable) {
                        }
                    }
                    return@setOnPreparedListener
                }
                preparingSlot = -1
                preparedSlot = slot
                try {
                    val active = activePlayer()
                    if (active != null && active.isPlaying && !isCrossfading) {
                        val remaining = activeDurationMs - active.currentPosition
                        if (remaining <= CROSSFADE_START_LEAD_MS) {
                            stopMonitor()
                            beginCrossfade(slot, expectedEngineToken)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            mp.setOnErrorListener { errMp, _, _ ->
                if (slotPlayer(slot) === errMp) {
                    releaseSlot(slot)
                } else {
                    try {
                        errMp.release()
                    } catch (_: Throwable) {
                    }
                }
                true
            }
            mp.prepareAsync()
        } catch (_: Throwable) {
            try {
                mp?.release()
            } catch (_: Throwable) {
            }
            setSlotPlayer(slot, null)
            if (preparingSlot == slot) preparingSlot = -1
        }
    }

    private fun beginCrossfade(incomingSlot: Int, expectedEngineToken: Int) {
        if (isCrossfading || expectedEngineToken != engineToken) return
        val outgoingSlot = activeSlot
        val outgoing = slotPlayer(outgoingSlot)
        val incoming = slotPlayer(incomingSlot) ?: return

        isCrossfading = true
        val cfToken = ++crossfadeToken
        val outgoingStartVol = appliedVolume.coerceIn(0f, 1f)

        try {
            incoming.setVolume(0f, 0f)
            incoming.start()
        } catch (_: Throwable) {
            isCrossfading = false
            releaseSlot(incomingSlot)
            startMonitor()
            return
        }

        var step = 0
        val stepDelay = (CROSSFADE_DURATION_MS / CROSSFADE_STEPS).coerceAtLeast(16L)
        val task = object : Runnable {
            override fun run() {
                if (cfToken != crossfadeToken || expectedEngineToken != engineToken) {
                    return
                }
                if (isPausedByUser || pausedByFocusLoss) {
                    handler.postDelayed(this, stepDelay)
                    return
                }
                step++
                val frac = (step.toFloat() / CROSSFADE_STEPS.toFloat()).coerceIn(0f, 1f)
                val dest = desiredVolume()
                val inVol = (dest * frac).coerceIn(0f, 1f)
                val outVol = (outgoingStartVol * (1f - frac)).coerceIn(0f, 1f)
                appliedVolume = inVol
                try {
                    incoming.setVolume(inVol, inVol)
                } catch (_: Throwable) {
                }
                if (outgoing != null) {
                    try {
                        outgoing.setVolume(outVol, outVol)
                    } catch (_: Throwable) {
                    }
                }
                if (step >= CROSSFADE_STEPS) {
                    crossfadeRunnable = null
                    isCrossfading = false
                    appliedVolume = dest
                    try {
                        incoming.setVolume(dest, dest)
                        val dur = incoming.duration
                        if (dur > 0) activeDurationMs = dur
                    } catch (_: Throwable) {
                    }
                    releaseSlot(outgoingSlot)
                    activeSlot = incomingSlot
                    preparedSlot = -1
                    preparingSlot = -1
                    attachCompletionListener(incoming, incomingSlot, expectedEngineToken)
                    startMonitor()
                } else {
                    handler.postDelayed(this, stepDelay)
                }
            }
        }
        crossfadeRunnable = task
        handler.postDelayed(task, stepDelay)
    }

    private fun attachCompletionListener(mp: MediaPlayer, slot: Int, expectedEngineToken: Int) {
        mp.setOnCompletionListener { finishedMp ->
            if (expectedEngineToken != engineToken ||
                slotPlayer(slot) !== finishedMp ||
                isCrossfading ||
                isPausedByUser ||
                pausedByFocusLoss ||
                isStopping
            ) {
                return@setOnCompletionListener
            }
            try {
                finishedMp.seekTo(0)
                val vol = desiredVolume()
                finishedMp.setVolume(vol, vol)
                finishedMp.start()
                appliedVolume = vol
                startMonitor()
            } catch (_: Throwable) {
                releaseAllPlayers()
            }
        }
    }

    private fun fadeTo(target: Float, durationMs: Long = FADE_DURATION_MS, onDone: (() -> Unit)? = null) {
        if (isStopping && target > 0f) return
        cancelFade()
        val mp = activePlayer() ?: run {
            onDone?.invoke()
            return
        }
        val safeTarget = target.coerceIn(0f, 1f)
        val start = appliedVolume
        if (durationMs <= 0L || abs(safeTarget - start) < 0.005f) {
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
                val cur = activePlayer()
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
        val mp = activePlayer() ?: return
        if (isDucked || isCrossfading) return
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

    fun start(context: Context, key: String) {
        val app = context.applicationContext
        appContext = app
        targetVolume = Prefs.soundVolume(app)
        val customUriStr = if (key == CUSTOM) Prefs.soundCustomUri(app) else ""
        val raw = rawId(key)

        if (key == OFF || (raw == null && (key != CUSTOM || customUriStr.isBlank()))) {
            stop(immediate = false)
            return
        }

        val curActive = activePlayer()
        if (curActive != null && currentKey == key && currentCustomUri == customUriStr) {
            if (requestFocus(app)) {
                isStopping = false
                isPausedByUser = false
                pausedByFocusLoss = false
                isDucked = false
                try {
                    if (!curActive.isPlaying) {
                        appliedVolume = 0f
                        curActive.setVolume(0f, 0f)
                        curActive.start()
                    }
                    fadeTo(desiredVolume(), FADE_DURATION_MS)
                    startMonitor()
                } catch (_: Throwable) {
                }
            }
            return
        }

        releaseAllPlayers()
        if (!requestFocus(app)) return

        val myToken = ++engineToken
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer()
            if (!configureDataSource(app, mp, key, customUriStr)) {
                mp.release()
                abandonFocus()
                return
            }
            mp.setVolume(0f, 0f)
            // التجهيز في الخلفية: ملف مخصص كبير على مساحة بطيئة كان بيجمّد الواجهة (ANR).
            val player = mp ?: return
            activeSlot = 0
            setSlotPlayer(0, player)
            setSlotPlayer(1, null)
            preparedSlot = -1
            preparingSlot = 0
            player.setOnErrorListener { errMp, _, _ ->
                if (activePlayer() === errMp && myToken == engineToken) {
                    releaseAllPlayers()
                }
                true
            }
            player.setOnPreparedListener { ready ->
                if (myToken != engineToken) return@setOnPreparedListener
                try {
                    preparingSlot = -1
                    preparedSlot = 0
                    val dur = ready.duration
                    ready.isLooping = dur in 1 until MIN_CROSSFADE_CLIP_MS
                    // لو المشغّل الاحتياطي اتأخر عن نهاية المقطع، ده بيعيد التشغيل بدل ما يسكت.
                    attachCompletionListener(ready, 0, myToken)
                    ready.start()
                    activeDurationMs = dur.coerceAtLeast(0)
                    currentKey = key
                    currentCustomUri = customUriStr
                    appliedVolume = 0f
                    isDucked = false
                    isPausedByUser = false
                    pausedByFocusLoss = false
                    fadeTo(desiredVolume(), FADE_DURATION_MS)
                    startMonitor()
                } catch (_: Throwable) {
                    releaseAllPlayers()
                }
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            try {
                mp?.release()
            } catch (_: Throwable) {
            }
            releaseAllPlayers()
        }
    }

    fun pause() {
        isPausedByUser = true
        pausedByFocusLoss = false
        stopMonitor()
        cancelCrossfade(keepActiveOnly = true)
        val mp = activePlayer() ?: run {
            abandonFocus()
            return
        }
        try {
            if (mp.isPlaying) {
                fadeTo(0f, FADE_DURATION_MS) {
                    try {
                        if (activePlayer() === mp && isPausedByUser && mp.isPlaying) {
                            mp.pause()
                        }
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
        isStopping = false
        isPausedByUser = false
        pausedByFocusLoss = false
        isDucked = false
        val mp = activePlayer() ?: return
        try {
            if (!mp.isPlaying) {
                appliedVolume = 0f
                mp.setVolume(0f, 0f)
                mp.start()
            }
            fadeTo(desiredVolume(), FADE_DURATION_MS)
            startMonitor()
        } catch (_: Throwable) {
        }
    }

    fun stop() = stop(immediate = false)

    fun stop(immediate: Boolean) {
        stopMonitor()
        cancelCrossfade(keepActiveOnly = true)
        isStopping = true
        val mp = activePlayer()
        if (immediate || mp == null) {
            releaseAllPlayers()
            return
        }
        isStopping = true
        val stoppingToken = engineToken
        fadeTo(0f, FADE_DURATION_MS) {
            if (engineToken == stoppingToken) {
                releaseAllPlayers()
            }
        }
    }

    private fun releaseSlot(slot: Int) {
        val mp = slotPlayer(slot)
        setSlotPlayer(slot, null)
        if (preparedSlot == slot) preparedSlot = -1
        if (preparingSlot == slot) preparingSlot = -1
        if (mp != null) {
            try {
                mp.setOnPreparedListener(null)
                mp.setOnErrorListener(null)
                mp.setOnCompletionListener(null)
            } catch (_: Throwable) {
            }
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

    private fun releaseAllPlayers() {
        isStopping = false
        engineToken++
        cancelFade()
        cancelCrossfade(keepActiveOnly = false)
        stopMonitor()
        releaseSlot(0)
        releaseSlot(1)
        activeSlot = 0
        preparedSlot = -1
        preparingSlot = -1
        activeDurationMs = 0
        currentKey = OFF
        currentCustomUri = ""
        appliedVolume = 0f
        isDucked = false
        isStopping = false
        isPausedByUser = false
        pausedByFocusLoss = false
        abandonFocus()
    }
}
