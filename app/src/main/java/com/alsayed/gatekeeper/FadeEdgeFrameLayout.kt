package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.widget.FrameLayout

/**
 * Real PorterDuff.DST_IN alpha-mask fading edges — NEVER paints Ui.BG over
 * radial AmbientBackgroundDrawable, so zero color-mismatch seam ever appears.
 * Skips saveLayer entirely when both fades are 0px (zero GPU cost at rest).
 */
class FadeEdgeFrameLayout(context: Context) : FrameLayout(context) {

    var topFadePx: Float = 0f
        set(value) {
            val v = value.coerceAtLeast(0f)
            if (v != field) {
                field = v
                invalidate()
            }
        }

    var bottomFadePx: Float = 0f
        set(value) {
            val v = value.coerceAtLeast(0f)
            if (v != field) {
                field = v
                invalidate()
            }
        }

    /** Optional solid-transparent cutout height at the very bottom (e.g. under a floating tab bar). */
    var bottomClearPx: Float = 0f
        set(value) {
            val v = value.coerceAtLeast(0f)
            if (v != field) {
                field = v
                invalidate()
            }
        }

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private var cachedH = -1
    private var cachedTop = -1f
    private var cachedBot = -1f
    private var cachedClear = -1f
    private var topShader: LinearGradient? = null
    private var botShader: LinearGradient? = null

    private fun ensureShaders(h: Int) {
        if (h == cachedH && topFadePx == cachedTop && bottomFadePx == cachedBot && bottomClearPx == cachedClear) {
            return
        }
        cachedH = h
        cachedTop = topFadePx
        cachedBot = bottomFadePx
        cachedClear = bottomClearPx

        topShader = if (topFadePx > 0.5f) {
            LinearGradient(
                0f, 0f, 0f, topFadePx,
                intArrayOf(Color.TRANSPARENT, Color.BLACK),
                null,
                Shader.TileMode.CLAMP
            )
        } else null

        botShader = if (bottomFadePx > 0.5f) {
            val fadeEnd = (h.toFloat() - bottomClearPx).coerceAtLeast(1f)
            val fadeStart = (fadeEnd - bottomFadePx).coerceAtLeast(0f)
            LinearGradient(
                0f, fadeStart, 0f, fadeEnd,
                intArrayOf(Color.BLACK, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        } else null
    }

    override fun dispatchDraw(canvas: Canvas) {
        val h = height
        val w = width
        if (h <= 0 || w <= 0 || (topFadePx <= 0.5f && bottomFadePx <= 0.5f && bottomClearPx <= 0.5f)) {
            super.dispatchDraw(canvas)
            return
        }
        ensureShaders(h)
        val save = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        super.dispatchDraw(canvas)
        topShader?.let { sh ->
            maskPaint.shader = sh
            canvas.drawRect(0f, 0f, w.toFloat(), topFadePx.coerceAtMost(h.toFloat()), maskPaint)
        }
        botShader?.let { sh ->
            val fadeEnd = (h.toFloat() - bottomClearPx).coerceAtLeast(0f)
            val fadeStart = (fadeEnd - bottomFadePx).coerceAtLeast(0f)
            maskPaint.shader = sh
            canvas.drawRect(0f, fadeStart, w.toFloat(), h.toFloat(), maskPaint)
        }
        maskPaint.shader = null
        canvas.restoreToCount(save)
    }
}
