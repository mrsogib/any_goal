package com.mrsogib.focus

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View

/**
 * "Slide to start" control: a round thumb that has to be dragged along the WHOLE width of the
 * track. A tap, or a drag that stops short of the end, does nothing and the thumb springs back.
 * When the thumb is taken to the end it stays there ("latched", the track turns green) and
 * [onLatched] is called. It stays latched until [reset] is called.
 *
 * Only a finger that lands on the thumb starts a drag, so touching the track elsewhere (or
 * scrolling the page across it) can never start anything by accident.
 */
class SlideToStart(
    context: Context,
    private val text: String,
    private val onLatched: () -> Unit
) : View(context) {

    companion object {
        private const val DONE_AT = 0.95f   // how far (0..1) the thumb must be taken to count
    }

    /** True once the thumb has been taken to the end. */
    var latched = false
        private set

    private var progress = 0f      // 0 = start of the track, 1 = end
    private var grab = 0f          // where on the thumb the finger took hold
    private var dragging = false
    private var anim: ValueAnimator? = null

    private val inset = dp(5f)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics)
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFFFFF.toInt()
    }
    private val track = RectF()
    private val arrow = Path()

    init {
        contentDescription = text
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun thumbSize() = height - 2 * inset
    private fun travel() = width - 2 * inset - thumbSize()
    private fun thumbLeft() = inset + progress * travel()

    private fun setProgress(v: Float) {
        progress = v.coerceIn(0f, 1f)
        invalidate()
    }

    /** Puts the thumb back at the start and un-latches. */
    fun reset() {
        anim?.cancel()
        dragging = false
        latched = false
        progress = 0f
        invalidate()
    }

    private fun springBack() {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(progress, 0f).apply {
            duration = 180
            addUpdateListener { setProgress(it.animatedValue as Float) }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        track.set(0f, 0f, w, h)
        trackPaint.color = if (latched) Ui.GREEN else Ui.BTN2
        canvas.drawRoundRect(track, h / 2, h / 2, trackPaint)

        // Label fades out as the thumb moves; once latched it says Ready.
        labelPaint.color = if (latched) 0xFFFFFFFF.toInt() else Ui.MUTED
        labelPaint.alpha = if (latched) 255 else ((1f - progress) * 255).toInt()
        val base = h / 2 - (labelPaint.ascent() + labelPaint.descent()) / 2
        canvas.drawText(if (latched) "Ready" else text, w / 2, base, labelPaint)

        val d = thumbSize()
        val left = thumbLeft()
        val cx = left + d / 2
        val cy = h / 2
        thumbPaint.color = if (latched) Ui.TEXT else Ui.ACCENT
        canvas.drawCircle(cx, cy, d / 2, thumbPaint)

        // Arrow (>) in the thumb, or a tick once latched.
        arrow.reset()
        val a = d * 0.14f
        if (latched) {
            arrowPaint.color = Ui.BG
            arrow.moveTo(cx - a * 1.4f, cy)
            arrow.lineTo(cx - a * 0.3f, cy + a * 1.1f)
            arrow.lineTo(cx + a * 1.5f, cy - a * 1.1f)
        } else {
            arrowPaint.color = 0xFFFFFFFF.toInt()
            arrow.moveTo(cx - a * 0.7f, cy - a * 1.3f)
            arrow.lineTo(cx + a * 0.8f, cy)
            arrow.lineTo(cx - a * 0.7f, cy + a * 1.3f)
        }
        canvas.drawPath(arrow, arrowPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (latched) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val left = thumbLeft()
                val slop = dp(6f)
                // Only a finger on the thumb starts a drag.
                if (e.x < left - slop || e.x > left + thumbSize() + slop) return false
                anim?.cancel()
                dragging = true
                grab = e.x - left
                parent?.requestDisallowInterceptTouchEvent(true)   // do not let the page scroll
                return true
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                val t = travel()
                if (t > 0) setProgress((e.x - grab - inset) / t)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                if (e.actionMasked == MotionEvent.ACTION_UP && progress >= DONE_AT) {
                    progress = 1f
                    latched = true
                    invalidate()
                    onLatched()
                } else {
                    springBack()
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
