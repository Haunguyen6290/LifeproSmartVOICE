package com.lifepro.smartvoice.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.core.content.ContextCompat
import com.lifepro.smartvoice.R
import kotlin.math.roundToInt

class WaveformView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.lifepro_green_dark)
        style = Paint.Style.FILL
    }
    private val animators = mutableListOf<ValueAnimator>()
    private val scales = floatArrayOf(0.35f, 0.35f, 0.35f)
    private var running = false
    private var phaseOffsetMs: Long = 0

    fun setPhaseOffset(offsetMs: Long) { phaseOffsetMs = offsetMs }

    fun start() {
        if (running) return
        running = true
        repeat(3) { i ->
            val anim = ValueAnimator.ofFloat(0.3f, 1f, 0.3f).apply {
                duration = 600
                startDelay = phaseOffsetMs + i * 140L
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { scales[i] = it.animatedValue as Float; invalidate() }
            }
            animators += anim
            anim.start()
        }
    }

    fun stop() {
        running = false
        animators.forEach { it.cancel() }
        animators.clear()
        scales.fill(0.35f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val barW = (width / 7f)
        val gap = barW * 0.5f
        val centerY = height / 2f
        val maxH = height * 0.85f
        repeat(3) { i ->
            val h = maxH * scales[i]
            val left = gap + i * (barW + gap)
            val top = centerY - h / 2
            val radius = barW / 2
            canvas.drawRoundRect(left, top, left + barW, top + h, radius, radius, paint)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (72 * resources.displayMetrics.density).roundToInt()
        val h = (36 * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(
            resolveSize(w, widthMeasureSpec),
            resolveSize(h, heightMeasureSpec)
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stop()
    }
}
