package ru.asosh2.ar2.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

class LiquidBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null
    private var isDark = false

    init {
        val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        isDark = mask == Configuration.UI_MODE_NIGHT_YES

        // на Android 12+ даем настоящий GPU blur чтобы стекло выглядело мягким
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(42f, 42f, Shader.TileMode.CLAMP))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startDrift()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
    }

    private fun startDrift() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 26000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // базовый фон как в iOS
        canvas.drawColor(if (isDark) Color.parseColor("#070911") else Color.parseColor("#EDF2FA"))

        val maxSide = maxOf(w, h)

        val orb1x = w * (0.20f + 0.08f * sin(phase))
        val orb1y = h * (0.14f + 0.06f * cos(phase * 0.9f))
        val orb1r = maxSide * 0.56f
        val orb1Color = if (isDark) Color.argb(120, 42, 98, 255) else Color.argb(135, 118, 178, 255)

        val orb2x = w * (0.86f + 0.07f * cos(phase * 1.1f))
        val orb2y = h * (0.30f + 0.08f * sin(phase * 0.8f))
        val orb2r = maxSide * 0.52f
        val orb2Color = if (isDark) Color.argb(105, 116, 72, 232) else Color.argb(120, 178, 150, 255)

        val orb3x = w * (0.32f + 0.09f * cos(phase * 0.7f))
        val orb3y = h * (0.78f + 0.07f * sin(phase * 1.2f))
        val orb3r = maxSide * 0.58f
        val orb3Color = if (isDark) Color.argb(95, 22, 168, 198) else Color.argb(120, 112, 218, 238)

        drawOrb(canvas, orb1x, orb1y, orb1r, orb1Color)
        drawOrb(canvas, orb2x, orb2y, orb2r, orb2Color)
        drawOrb(canvas, orb3x, orb3y, orb3r, orb3Color)
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(color, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.shader = shader
        canvas.drawCircle(cx, cy, radius, paint)
    }
}
