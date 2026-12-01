package com.mydepth.clock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewOutlineProvider
import java.util.Calendar
import kotlin.math.abs

/**
 * Live preview of the lock screen.
 * - Swipe left / right: change colour effect (like iOS)
 * - Drag up / down: move the clock
 * - Pinch: resize the clock
 */
class DepthPreviewView(ctx: Context) : View(ctx) {
    var cfg = ClockConfig()
    var bg: Bitmap? = null
        private set
    var fg: Bitmap? = null
        private set

    /** Called whenever the user changes something by gesture. */
    var onChange: (() -> Unit)? = null

    private val renderer = DepthRenderer()
    private var label: String? = null
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 0, 0, 0) }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = RectF()

    private val ticker = object : Runnable {
        override fun run() { invalidate(); postDelayed(this, 10_000) }
    }
    private val clearLabel = Runnable { label = null; invalidate() }

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 36f)
            }
        }
        clipToOutline = true
    }

    fun setImages(background: Bitmap?, foreground: Bitmap?) {
        bg = background; fg = foreground; invalidate()
    }

    fun showLabel(text: String) {
        label = text
        removeCallbacks(clearLabel)
        postDelayed(clearLabel, 1200)
        invalidate()
    }

    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            cfg.sizeFrac = (cfg.sizeFrac * detector.scaleFactor).coerceIn(0.10f, 0.60f)
            invalidate(); onChange?.invoke()
            return true
        }
    })

    private val gestureDetector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scaleDetector.isInProgress || e2.pointerCount > 1) return false
            if (abs(distanceY) > abs(distanceX) && height > 0) {
                cfg.yFrac = (cfg.yFrac - distanceY / height).coerceIn(0.06f, 0.92f)
                invalidate(); onChange?.invoke()
            }
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (abs(velocityX) > abs(velocityY) * 1.3f && abs(velocityX) > 500f) {
                val n = Filters.names.size
                cfg.filterIndex = (cfg.filterIndex + (if (velocityX < 0) 1 else -1) + n) % n
                showLabel(Filters.names[cfg.filterIndex])
                onChange?.invoke()
                return true
            }
            return false
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(canvas, width, height, bg, fg, cfg, Calendar.getInstance(), DateFormat.is24HourFormat(context))

        // filter dots, like iOS
        val n = Filters.names.size
        val r = width * 0.008f + 1f
        val gap = r * 3.2f
        val startX = width / 2f - gap * (n - 1) / 2f
        val y = height - r * 6f
        for (i in 0 until n) {
            dotPaint.color = if (i == cfg.filterIndex) Color.WHITE else Color.argb(110, 255, 255, 255)
            canvas.drawCircle(startX + i * gap, y, r, dotPaint)
        }

        label?.let {
            labelPaint.textSize = width * 0.05f
            val tw = labelPaint.measureText(it)
            val cy = height * 0.88f
            pill.set(width / 2f - tw / 2f - 30f, cy - labelPaint.textSize * 1.1f, width / 2f + tw / 2f + 30f, cy + labelPaint.textSize * 0.5f)
            canvas.drawRoundRect(pill, 40f, 40f, pillPaint)
            canvas.drawText(it, width / 2f, cy, labelPaint)
        }
    }
}
