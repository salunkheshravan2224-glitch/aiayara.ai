package com.example.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Full-screen iridescent glowing border inspired by modern Siri / Apple Intelligence.
 * Pure visual overlay (non-touchable) that smoothly shifts hue and intensity across
 * listening, thinking, speaking, and idle assistant states.
 */
class SiriEdgeGlowView(context: Context) : View(context) {

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val softHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val bottomFadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private var sweepShader: SweepGradient? = null

    private var rotationDeg = 0f
    private var pulseFactor = 1f
    private var currentState: String = FloatingAssistantService.STATE_IDLE
    private var animator: ValueAnimator? = null
    private var isStarted = false

    private val strokePx = dp(6f)
    private val haloPx = dp(26f)
    private val cornerPx = dp(30f)

    init {
        setWillNotDraw(false)
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private fun dp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics
    )

    fun setAssistantState(state: String) {
        if (currentState == state && isStarted) return
        currentState = state
        rebuildShader()
        restartAnimator()
    }

    fun startGlow() {
        isStarted = true
        rebuildShader()
        restartAnimator()
    }

    fun stopGlow() {
        isStarted = false
        animator?.cancel()
        animator = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader()
    }

    private fun rebuildShader() {
        if (width <= 0 || height <= 0) return
        val colors = when (currentState) {
            FloatingAssistantService.STATE_LISTENING -> intArrayOf(
                Color.parseColor("#FF00D4FF"),
                Color.parseColor("#FF3B82F6"),
                Color.parseColor("#FFA855F7"),
                Color.parseColor("#FFEC4899"),
                Color.parseColor("#FF00D4FF")
            )
            FloatingAssistantService.STATE_PROCESSING -> intArrayOf(
                Color.parseColor("#FF8B5CF6"),
                Color.parseColor("#FF6366F1"),
                Color.parseColor("#FF22D3EE"),
                Color.parseColor("#FFC084FC"),
                Color.parseColor("#FF8B5CF6")
            )
            FloatingAssistantService.STATE_SPEAKING -> intArrayOf(
                Color.parseColor("#FF10B981"),
                Color.parseColor("#FF00D4FF"),
                Color.parseColor("#FF6366F1"),
                Color.parseColor("#FFEC4899"),
                Color.parseColor("#FF10B981")
            )
            else -> intArrayOf(
                Color.parseColor("#AA00D4FF"),
                Color.parseColor("#AA3B82F6"),
                Color.parseColor("#AA9333EA"),
                Color.parseColor("#AA00D4FF")
            )
        }
        sweepShader = SweepGradient(width / 2f, height / 2f, colors, null)
        borderPaint.shader = sweepShader
        softHaloPaint.shader = sweepShader

        val scrimColor = when (currentState) {
            FloatingAssistantService.STATE_LISTENING -> Color.parseColor("#55061430")
            FloatingAssistantService.STATE_PROCESSING -> Color.parseColor("#55120A2E")
            FloatingAssistantService.STATE_SPEAKING -> Color.parseColor("#55041E2B")
            else -> Color.parseColor("#33060E20")
        }
        bottomFadePaint.shader = LinearGradient(
            0f,
            height.toFloat(),
            0f,
            height * 0.58f,
            scrimColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    private fun restartAnimator() {
        animator?.cancel()
        if (!isStarted) return
        val durationMs = when (currentState) {
            FloatingAssistantService.STATE_LISTENING -> 2600L
            FloatingAssistantService.STATE_PROCESSING -> 1700L
            FloatingAssistantService.STATE_SPEAKING -> 2200L
            else -> 5200L
        }
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = durationMs
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                rotationDeg = anim.animatedValue as Float
                val rad = Math.toRadians((rotationDeg * 2f).toDouble())
                pulseFactor = 0.85f + 0.15f * kotlin.math.sin(rad).toFloat()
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

        // Subtle atmospheric gradient rising from the bottom edge
        canvas.drawRect(0f, h * 0.58f, w, h, bottomFadePaint)

        val shader = sweepShader ?: return
        shaderMatrix.setRotate(rotationDeg, w / 2f, h / 2f)
        shader.setLocalMatrix(shaderMatrix)

        val activeBoost = when (currentState) {
            FloatingAssistantService.STATE_LISTENING -> 1.0f
            FloatingAssistantService.STATE_SPEAKING -> 0.96f
            FloatingAssistantService.STATE_PROCESSING -> 0.92f
            else -> 0.55f
        }

        // Outer soft bloom edge glow
        val haloInset = haloPx * 0.35f
        rect.set(haloInset, haloInset, w - haloInset, h - haloInset)
        softHaloPaint.strokeWidth = haloPx * pulseFactor
        softHaloPaint.alpha = (115f * activeBoost * pulseFactor).toInt().coerceIn(40, 150)
        canvas.drawRoundRect(rect, cornerPx, cornerPx, softHaloPaint)

        // Crisp glowing inner rim
        val edgeInset = strokePx * 0.5f
        rect.set(edgeInset, edgeInset, w - edgeInset, h - edgeInset)
        borderPaint.strokeWidth = strokePx * (0.9f + 0.15f * pulseFactor)
        borderPaint.alpha = (235f * activeBoost).toInt().coerceIn(110, 255)
        canvas.drawRoundRect(rect, cornerPx, cornerPx, borderPaint)
    }

    override fun onDetachedFromWindow() {
        stopGlow()
        super.onDetachedFromWindow()
    }
}
