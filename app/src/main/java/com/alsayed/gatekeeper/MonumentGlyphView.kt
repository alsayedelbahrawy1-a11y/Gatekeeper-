package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Shaded procedural previews matching the three .glb monuments in assets/archive/catalog.json
 * (replaces flat diamond text glyphs in the Ledger tab).
 */
@SuppressLint("ViewConstructor")
class MonumentGlyphView(
    context: Context,
    private val milestone: String,
    private val earned: Boolean
) : View(context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = Ui.dp(context, 54)
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.save()
        canvas.scale(w / 80f, h / 80f)

        val c1 = if (earned) 0xFFF4DE9A.toInt() else 0xFF4E5349.toInt()
        val c2 = if (earned) 0xFFC9A048.toInt() else 0xFF2C3029.toInt()
        val c3 = if (earned) 0xFF735721.toInt() else 0xFF191C17.toInt()
        val metal = LinearGradient(
            18f, 12f, 62f, 64f,
            intArrayOf(c1, c2, c3),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        when (milestone) {
            "100h" -> {
                fill.shader = null
                fill.color = Color.argb(115, 0, 0, 0)
                canvas.drawOval(RectF(22f, 60f, 58f, 68f), fill)

                val plinth = Path().apply {
                    moveTo(26f, 60f)
                    lineTo(54f, 60f)
                    lineTo(50f, 65f)
                    lineTo(30f, 65f)
                    close()
                }
                fill.color = c3
                canvas.drawPath(plinth, fill)

                stroke.shader = metal
                stroke.strokeWidth = 3.2f
                canvas.drawOval(RectF(18f, 14f, 62f, 58f), stroke)

                canvas.save()
                canvas.rotate(-24f, 40f, 36f)
                stroke.strokeWidth = 2.4f
                canvas.drawOval(RectF(18f, 28f, 62f, 44f), stroke)
                canvas.restore()

                canvas.save()
                canvas.rotate(18f, 40f, 36f)
                stroke.strokeWidth = 2.1f
                canvas.drawOval(RectF(31f, 15f, 49f, 57f), stroke)
                canvas.restore()

                stroke.shader = null
                stroke.color = c1
                stroke.alpha = 204
                stroke.strokeWidth = 1.2f
                canvas.drawLine(40f, 12f, 40f, 60f, stroke)
                stroke.alpha = 255

                fill.shader = RadialGradient(38f, 34f, 6f, intArrayOf(c1, c3), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(40f, 36f, 5f, fill)
                fill.shader = null
            }
            "30d", "90d" -> {
                fill.shader = null
                fill.color = Color.argb(115, 0, 0, 0)
                canvas.drawOval(RectF(18f, 58.5f, 62f, 67.5f), fill)

                fill.color = c3
                canvas.drawCircle(40f, 39f, 24f, fill)

                fill.shader = RadialGradient(32f, 28f, 32f, intArrayOf(c1, c2, c3), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawCircle(40f, 36f, 23f, fill)
                fill.shader = null

                stroke.shader = null
                stroke.color = c3
                stroke.strokeWidth = 1.6f
                canvas.drawCircle(40f, 36f, 17f, stroke)

                fill.color = c2
                fill.alpha = 152
                canvas.drawCircle(40f, 36f, 15.5f, fill)
                fill.alpha = 255

                drawCrest(canvas, 40f, 36f, 0.34f, c3)
                drawCrest(canvas, 39.3f, 35.3f, 0.34f, c1)
            }
            else -> {
                fill.shader = null
                fill.color = Color.argb(115, 0, 0, 0)
                canvas.drawOval(RectF(22f, 61.2f, 58f, 68.8f), fill)

                val outer = shieldPath(0f)
                fill.color = c3
                canvas.drawPath(outer, fill)

                val body = Path().apply {
                    moveTo(40f, 12f)
                    lineTo(60f, 20f)
                    lineTo(57f, 43f)
                    quadTo(53f, 56f, 40f, 61f)
                    quadTo(27f, 56f, 23f, 43f)
                    lineTo(20f, 20f)
                    close()
                }
                fill.shader = metal
                canvas.drawPath(body, fill)
                fill.shader = null

                val inner = Path().apply {
                    moveTo(40f, 16f)
                    lineTo(55f, 22.5f)
                    lineTo(52.5f, 42f)
                    quadTo(49f, 52.5f, 40f, 57f)
                    quadTo(31f, 52.5f, 27.5f, 42f)
                    lineTo(25f, 22.5f)
                    close()
                }
                fill.color = Color.argb(184, 20, 21, 17)
                canvas.drawPath(inner, fill)

                fill.shader = metal
                drawCrestShader(canvas, 40f, 36f, 0.42f, fill)
                fill.shader = null
            }
        }
        canvas.restore()
    }

    private fun shieldPath(pad: Float): Path = Path().apply {
        moveTo(40f, 10f + pad)
        lineTo(62f - pad, 19f + pad)
        lineTo(59f - pad, 44f)
        quadTo(55f - pad, 58f - pad, 40f, 64f - pad)
        quadTo(25f + pad, 58f - pad, 21f + pad, 44f)
        lineTo(18f + pad, 19f + pad)
        close()
    }

    private fun drawCrest(canvas: Canvas, cx: Float, cy: Float, scale: Float, color: Int) {
        fill.shader = null
        fill.color = color
        drawCrestShader(canvas, cx, cy, scale, fill)
    }

    private fun drawCrestShader(canvas: Canvas, cx: Float, cy: Float, scale: Float, paint: Paint) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        canvas.translate(-54f, -54.2f)
        canvas.drawPath(CrestPaths.LEFT, paint)
        canvas.drawPath(CrestPaths.RIGHT, paint)
        canvas.drawPath(CrestPaths.TORSO, paint)
        canvas.drawCircle(54f, 42.8f, 5.6f, paint)
        canvas.restore()
    }
}
