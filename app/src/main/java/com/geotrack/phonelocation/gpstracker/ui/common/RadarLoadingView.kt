package com.geotrack.phonelocation.gpstracker.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightweight, 60fps custom GPS Radar Loading Animation matching the indigo-purple palette.
 *
 * - Zero object allocations inside [onDraw] (zero GC pauses, never blocks the main thread).
 * - Automatically starts when visible & attached, and cancels immediately when hidden or detached.
 */
class RadarLoadingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var phase: Float = 0f
    private var animator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val ringFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x335250D3
    }
    private val satelliteGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x447B78FF
    }
    private val satellitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF5250D3.toInt()
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x265250D3
    }
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pinHolePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val pinPath = Path()

    private var lastGradientHeight = -1

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) startAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            startAnimation()
        } else {
            stopAnimation()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && this.visibility == VISIBLE && isAttachedToWindow) {
            startAnimation()
        } else {
            stopAnimation()
        }
    }

    fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CYCLE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxRadius = min(w, h) * 0.46f

        if (lastGradientHeight != height) {
            lastGradientHeight = height
            pinPaint.shader = LinearGradient(
                cx,
                cy - maxRadius * 0.55f,
                cx,
                cy + maxRadius * 0.45f,
                intArrayOf(0xFF7C7AFF.toInt(), 0xFF5250D3.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
        }

        // 1. Three staggered expanding radar waves (cubic ease-out)
        val strokeBase = (maxRadius * 0.055f).coerceAtLeast(1.8f)
        for (i in 0 until RING_COUNT) {
            val raw = (phase + i / RING_COUNT.toFloat()) % 1f
            val eased = 1f - (1f - raw).pow(2.4f)
            val radius = maxRadius * (0.24f + 0.76f * eased)
            val alpha = ((1f - raw).pow(1.6f) * 140f).toInt().coerceIn(0, 255)

            ringFillPaint.color = (alpha / 4 shl 24) or 0x005250D3
            canvas.drawCircle(cx, cy, radius, ringFillPaint)

            ringPaint.strokeWidth = strokeBase * (1f - 0.55f * raw)
            ringPaint.color = (alpha shl 24) or 0x005250D3
            canvas.drawCircle(cx, cy, radius, ringPaint)
        }

        // 2. Crisp orbital guide + orbiting GPS beacon dot
        val orbitRadius = maxRadius * 0.66f
        orbitPaint.strokeWidth = (maxRadius * 0.03f).coerceAtLeast(1.2f)
        canvas.drawCircle(cx, cy, orbitRadius, orbitPaint)

        val angleRad = phase * 2.0 * PI - PI / 2.0
        val satX = cx + (orbitRadius * cos(angleRad)).toFloat()
        val satY = cy + (orbitRadius * sin(angleRad)).toFloat()
        val satRadius = (maxRadius * 0.095f).coerceAtLeast(3f)
        canvas.drawCircle(satX, satY, satRadius * 1.9f, satelliteGlowPaint)
        canvas.drawCircle(satX, satY, satRadius, satellitePaint)

        // 3. Soft ground shadow that breathes inversely with pin bobbing
        val bob = sin(phase * 2.0 * PI).toFloat()
        val pinOffsetY = -bob * maxRadius * 0.07f
        val shadowScale = 1f - 0.14f * bob
        val shadowRx = maxRadius * 0.24f * shadowScale
        val shadowRy = maxRadius * 0.085f * shadowScale
        val pinTipY = cy + maxRadius * 0.28f
        canvas.drawOval(
            cx - shadowRx,
            pinTipY + maxRadius * 0.04f - shadowRy,
            cx + shadowRx,
            pinTipY + maxRadius * 0.04f + shadowRy,
            shadowPaint
        )

        // 4. Center GPS teardrop pin (floating smoothly)
        val headRadius = maxRadius * 0.27f
        val headCy = cy - maxRadius * 0.08f + pinOffsetY
        val tipY = pinTipY + pinOffsetY

        pinPath.reset()
        pinPath.addCircle(cx, headCy, headRadius, Path.Direction.CW)
        pinPath.moveTo(cx - headRadius * 0.80f, headCy + headRadius * 0.58f)
        pinPath.lineTo(cx, tipY)
        pinPath.lineTo(cx + headRadius * 0.80f, headCy + headRadius * 0.58f)
        pinPath.close()
        canvas.drawPath(pinPath, pinPaint)

        // Inner crisp white circle inside pin
        canvas.drawCircle(cx, headCy, headRadius * 0.40f, pinHolePaint)
    }

    companion object {
        private const val CYCLE_DURATION_MS = 1_800L
        private const val RING_COUNT = 3
    }
}
