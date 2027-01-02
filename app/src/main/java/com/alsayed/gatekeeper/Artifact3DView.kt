package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.content.Context
import android.view.Choreographer
import android.view.SurfaceView
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Artifact3DView(context: Context) : SurfaceView(context) {

    private var modelViewer: ModelViewer? = null
    private var choreographer: Choreographer? = null
    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null
    private var keyLightEntity = 0
    private var rimLightEntity = 0
    private var running = false
    private var released = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running || released) return
            val mv = modelViewer ?: return
            choreographer?.postFrameCallback(this)
            try {
                mv.render(frameTimeNanos)
            } catch (_: Throwable) {
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun loadGlbAsset(assetPath: String, darkBg: Boolean): Boolean {
        return try {
            Utils.init()
            val bytes = context.applicationContext.assets.open(assetPath).use { it.readBytes() }
            if (bytes.size < 12 ||
                bytes[0] != 'g'.code.toByte() ||
                bytes[1] != 'l'.code.toByte() ||
                bytes[2] != 'T'.code.toByte() ||
                bytes[3] != 'F'.code.toByte()
            ) return false
            val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
                order(ByteOrder.nativeOrder())
                put(bytes)
                flip()
            }
            val mv = ModelViewer(this)
            val engine = mv.engine
            val scene = mv.scene

            val bgR = if (darkBg) 0.043f else 0.937f
            val bgG = if (darkBg) 0.051f else 0.922f
            val bgB = if (darkBg) 0.039f else 0.878f
            val sky = Skybox.Builder().color(bgR, bgG, bgB, 1.0f).build(engine)
            scene.skybox = sky
            skybox = sky

            val sh = FloatArray(27).apply {
                this[0] = 0.58f; this[1] = 0.54f; this[2] = 0.44f
                this[3] = 0.42f; this[4] = 0.36f; this[5] = 0.25f
                this[6] = 0.08f; this[7] = 0.10f; this[8] = 0.08f
                this[9] = 0.14f; this[10] = 0.12f; this[11] = 0.08f
            }
            val ibl = IndirectLight.Builder()
                .irradiance(3, sh)
                .intensity(36_000f)
                .build(engine)
            scene.indirectLight = ibl
            indirectLight = ibl

            val key = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.92f, 0.78f)
                .intensity(95_000f)
                .direction(-0.45f, -0.75f, -0.85f)
                .castShadows(false)
                .build(engine, key)
            scene.addEntity(key)
            keyLightEntity = key

            val rim = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.82f, 0.90f, 0.78f)
                .intensity(42_000f)
                .direction(0.65f, 0.35f, 0.75f)
                .castShadows(false)
                .build(engine, rim)
            scene.addEntity(rim)
            rimLightEntity = rim

            mv.loadModelGlb(buffer)
            if (mv.asset == null) {
                release()
                return false
            }
            mv.transformToUnitCube()
            setOnTouchListener { _, event ->
                mv.onTouchEvent(event)
                true
            }
            modelViewer = mv
            choreographer = Choreographer.getInstance()
            true
        } catch (_: Throwable) {
            release()
            false
        }
    }

    fun startRendering() {
        if (released || modelViewer == null || running) return
        running = true
        choreographer?.postFrameCallback(frameCallback)
    }

    fun pauseRendering() {
        running = false
        choreographer?.removeFrameCallback(frameCallback)
    }

    fun release() {
        if (released) return
        released = true
        running = false
        choreographer?.removeFrameCallback(frameCallback)
        choreographer = null
        val mv = modelViewer
        modelViewer = null
        if (mv != null) {
            try {
                val engine = mv.engine
                val scene = mv.scene
                if (keyLightEntity != 0) {
                    scene.removeEntity(keyLightEntity)
                    engine.destroyEntity(keyLightEntity)
                    EntityManager.get().destroy(keyLightEntity)
                    keyLightEntity = 0
                }
                if (rimLightEntity != 0) {
                    scene.removeEntity(rimLightEntity)
                    engine.destroyEntity(rimLightEntity)
                    EntityManager.get().destroy(rimLightEntity)
                    rimLightEntity = 0
                }
                indirectLight?.let {
                    scene.indirectLight = null
                    engine.destroyIndirectLight(it)
                    indirectLight = null
                }
                skybox?.let {
                    scene.skybox = null
                    engine.destroySkybox(it)
                    skybox = null
                }
            } catch (_: Throwable) {
            }
        }
    }
}
