package app.voiceagent.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** A glowing, breathing orb with ripples, drawn while she works over other apps. */
class OrbView(context: Context) : View(context) {
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var phase = 0f

    var animating: Boolean = true
        set(value) {
            field = value
            if (value) animator.start() else animator.cancel()
            invalidate()
        }

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1800
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animating) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f
        val breathe = if (animating) (sin(phase * 2 * PI).toFloat() + 1f) / 2f else 0.5f

        // Expanding ripples
        for (i in 0 until 3) {
            val p = ((phase + i / 3f) % 1f)
            ring.strokeWidth = maxR * 0.05f
            ring.color = Color.argb(((1f - p) * 140).toInt(), 140, 120, 255)
            canvas.drawCircle(cx, cy, maxR * (0.45f + 0.55f * p), ring)
        }

        // Soft glow
        val glowR = maxR * (0.55f + 0.08f * breathe)
        glow.shader = RadialGradient(
            cx, cy, glowR,
            intArrayOf(Color.argb(200, 120, 200, 255), Color.argb(0, 120, 90, 255)),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowR, glow)

        // Bright core
        val coreR = maxR * (0.3f + 0.05f * breathe)
        core.shader = RadialGradient(
            cx - coreR * 0.3f, cy - coreR * 0.3f, coreR * 1.4f,
            intArrayOf(Color.rgb(230, 245, 255), Color.rgb(110, 140, 255), Color.rgb(170, 80, 240)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, coreR, core)
    }
}
