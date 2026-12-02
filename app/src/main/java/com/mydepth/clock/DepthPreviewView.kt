package com.mydepth.clock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.util.Calendar
import kotlin.math.abs

/**
 * Full-screen live preview used by the editor.
 * - Drag the clock anywhere
 * - Pinch to resize the clock
 * - Swipe left / right on the picture for colour effects (like iOS)
 */
class DepthPreviewView(ctx: Context) : View(ctx) {
    var cfg = ClockConfig()
    var bg: Bitmap? = null
        private set
    var fg: Bitmap? = null
        private set

    var onChange: (() -> Unit)? = null

    val renderer = DepthRenderer()
    private val scene = LivingScene()
    /** Wallpaper category (for the Auto motion effect). */
    var fxCategory: String? = null
    private var label: String? = null
    private var showBox = false
    private var dragging = false
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Ui.medium
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 255, 255)
        style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = RectF()
    private val box = RectF()

    private val ticker = object : Runnable {
        override fun run() { invalidate(); postDelayed(this, 10_000) }
    }
    private val clearLabel = Runnable { label = null; invalidate() }
    private val hideBox = Runnable { showBox = false; invalidate() }

    fun setImages(background: Bitmap?, foreground: Bitmap?) {
        bg = background; fg = foreground; invalidate()
    }

    fun showLabel(text: String) {
        label = text
        removeCallbacks(clearLabel)
        postDelayed(clearLabel, 1100)
        invalidate()
    }

    fun flashBox() {
        showBox = true
        removeCallbacks(hideBox)
        postDelayed(hideBox, 1500)
        invalidate()
    }

    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            cfg.sizeFrac = (cfg.sizeFrac * detector.scaleFactor).coerceIn(0.10f, 0.70f)
            showBox = true
            invalidate(); onChange?.invoke()
            return true
        }
        override fun onScaleEnd(detector: ScaleGestureDetector) { flashBox() }
    })

    private val gestureDetector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            val r = RectF(renderer.clockRect)
            val pad = width * 0.06f
            r.inset(-pad, -pad)
            dragging = r.contains(e.x, e.y)
            if (dragging) { showBox = true; removeCallbacks(hideBox); invalidate() }
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scaleDetector.isInProgress || e2.pointerCount > 1 || !dragging || width == 0) return false
            cfg.xFrac = (cfg.xFrac - distanceX / width).coerceIn(0.12f, 0.88f)
            cfg.yFrac = (cfg.yFrac - distanceY / height).coerceIn(0.1f, 0.9f)
            // gentle snap to centre line
            if (abs(cfg.xFrac - 0.5f) < 0.015f) cfg.xFrac = 0.5f
            invalidate(); onChange?.invoke()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (dragging) return false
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
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (dragging) flashBox()
            dragging = false
        }
        return true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val fx = if (cfg.fxType == Fx.AUTO) Fx.forCategory(fxCategory) else cfg.fxType
        scene.setType(fx)
        if (fx != Fx.OFF && bg != null) {
            scene.draw(canvas, width, height, renderer, bg, fg, cfg, Calendar.getInstance(),
                DateFormat.is24HourFormat(context), android.os.SystemClock.uptimeMillis(), 1f, 1f, false)
            postInvalidateDelayed(33)
        } else {
            renderer.draw(canvas, width, height, bg, fg, cfg, Calendar.getInstance(), DateFormat.is24HourFormat(context))
        }

        if (showBox) {
            box.set(renderer.clockRect)
            val pad = width * 0.03f
            box.inset(-pad, -pad)
            boxPaint.strokeWidth = width * 0.005f
            boxPaint.pathEffect = DashPathEffect(floatArrayOf(width * 0.02f, width * 0.012f), 0f)
            canvas.drawRoundRect(box, width * 0.04f, width * 0.04f, boxPaint)
        }

        // filter dots, like iOS
        val n = Filters.names.size
        val r = width * 0.007f + 1f
        val gap = r * 3.4f
        val startX = width / 2f - gap * (n - 1) / 2f
        val y = height * 0.70f
        if (label != null) {
            for (i in 0 until n) {
                dotPaint.color = if (i == cfg.filterIndex) Color.WHITE else Color.argb(110, 255, 255, 255)
                canvas.drawCircle(startX + i * gap, y, r, dotPaint)
            }
        }

        label?.let {
            labelPaint.textSize = width * 0.045f
            val tw = labelPaint.measureText(it)
            val cy = height * 0.66f
            pill.set(width / 2f - tw / 2f - 36f, cy - labelPaint.textSize * 1.2f, width / 2f + tw / 2f + 36f, cy + labelPaint.textSize * 0.55f)
            canvas.drawRoundRect(pill, 60f, 60f, pillPaint)
            canvas.drawText(it, width / 2f, cy, labelPaint)
        }
    }
}
