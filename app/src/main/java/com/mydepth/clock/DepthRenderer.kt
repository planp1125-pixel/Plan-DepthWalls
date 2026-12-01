package com.mydepth.clock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Draws one frame: photo background -> clock -> cut-out subject on top (the depth effect).
 * Used by both the in-app preview and the live wallpaper so they always match.
 */
class DepthRenderer {
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()
    private val bounds = Rect()
    private val dateFmt = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())

    private var autoSource: Bitmap? = null
    private var autoColor: Int = Color.WHITE

    fun draw(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?,
        cfg: ClockConfig, now: Calendar, is24: Boolean
    ) {
        if (w <= 0 || h <= 0) return
        val filter = Filters.filter(cfg.filterIndex)
        bitmapPaint.colorFilter = filter

        if (bg == null) {
            emptyPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                Color.parseColor("#2B1055"), Color.parseColor("#F0626B"), Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), emptyPaint)
        } else {
            centerCrop(bg.width, bg.height, w, h)
            c.drawBitmap(bg, src, dst, bitmapPaint)
        }

        val color = Palette.color(cfg.colorIndex, autoColorFor(bg))

        if (cfg.depthOn && fg != null) {
            drawClock(c, w, h, cfg, now, is24, color)
            drawForeground(c, w, h, fg)
        } else {
            if (fg != null) drawForeground(c, w, h, fg)
            drawClock(c, w, h, cfg, now, is24, color)
        }
    }

    private val tintPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint().apply { color = Color.argb(110, 0, 0, 0) }

    /**
     * Always-On look: black screen, faint scene lines, the clock, then the subject
     * silhouette (black, so it still hides part of the clock) with a glowing outline.
     */
    fun drawAod(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?, outline: OutlineSet?,
        cfg: ClockConfig, now: Calendar, is24: Boolean
    ) {
        c.drawColor(Color.BLACK)
        val color = Palette.color(cfg.colorIndex, autoColorFor(bg))
        val lineColor = blend(color, Color.WHITE, 0.5f)

        outline?.sceneEdge?.let { e ->
            tintPaint.colorFilter = PorterDuffColorFilter(lineColor, PorterDuff.Mode.SRC_IN)
            tintPaint.alpha = 85
            centerCrop(e.width, e.height, w, h)
            c.drawBitmap(e, src, dst, tintPaint)
        }

        val depth = cfg.depthOn && fg != null
        if (depth) drawClock(c, w, h, cfg, now, is24, color)
        if (fg != null) {
            tintPaint.colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
            tintPaint.alpha = 255
            centerCrop(fg.width, fg.height, w, h)
            c.drawBitmap(fg, src, dst, tintPaint)
        }
        if (!depth) drawClock(c, w, h, cfg, now, is24, color)

        outline?.subjectGlow?.let { g ->
            tintPaint.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            tintPaint.alpha = 150
            centerCrop(g.width, g.height, w, h)
            c.drawBitmap(g, src, dst, tintPaint)
        }
        outline?.subjectEdge?.let { e ->
            tintPaint.colorFilter = PorterDuffColorFilter(lineColor, PorterDuff.Mode.SRC_IN)
            tintPaint.alpha = 240
            centerCrop(e.width, e.height, w, h)
            c.drawBitmap(e, src, dst, tintPaint)
        }
        tintPaint.alpha = 255
    }

    /**
     * Cross-fade between the Always-On look and the full photo wallpaper, with a slight zoom.
     * aodStyle 0 = outline, 1 = dimmed photo.
     */
    fun drawTransition(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?, outline: OutlineSet?,
        cfg: ClockConfig, now: Calendar, is24: Boolean,
        aodStyle: Int, aodAlpha: Float, photoAlpha: Float,
        zoom: Float, dx: Float, dy: Float
    ) {
        c.drawColor(Color.BLACK)
        c.save()
        c.scale(zoom, zoom, w / 2f, h / 2f)
        c.translate(dx, dy)
        if (aodAlpha > 0.003f) {
            val l = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (aodAlpha * 255).toInt().coerceIn(0, 255))
            if (aodStyle == 0) {
                drawAod(c, w, h, bg, fg, outline, cfg, now, is24)
            } else {
                draw(c, w, h, bg, fg, cfg, now, is24)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dimPaint)
            }
            c.restoreToCount(l)
        }
        if (photoAlpha > 0.003f) {
            val l = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (photoAlpha * 255).toInt().coerceIn(0, 255))
            draw(c, w, h, bg, fg, cfg, now, is24)
            c.restoreToCount(l)
        }
        c.restore()
    }

    private fun drawForeground(c: Canvas, w: Int, h: Int, fg: Bitmap) {
        centerCrop(fg.width, fg.height, w, h)
        c.drawBitmap(fg, src, dst, bitmapPaint)
    }

    private fun drawClock(
        c: Canvas, w: Int, h: Int, cfg: ClockConfig,
        now: Calendar, is24: Boolean, color: Int
    ) {
        val size = cfg.sizeFrac * w
        val minute = now.get(Calendar.MINUTE)
        val text = if (is24) {
            String.format(Locale.US, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY), minute)
        } else {
            val hr = now.get(Calendar.HOUR).let { if (it == 0) 12 else it }
            String.format(Locale.US, "%d:%02d", hr, minute)
        }

        val p = timePaint
        p.typeface = Fonts.typeface(cfg.fontIndex)
        p.textSize = size
        p.shader = null
        p.clearShadowLayer()
        p.style = Paint.Style.FILL
        p.color = color
        p.getTextBounds("0", 0, 1, bounds)
        val capH = bounds.height().toFloat()
        val cx = w / 2f
        val cy = cfg.yFrac * h
        val baseline = cy + capH / 2f

        when (cfg.styleIndex) {
            1 -> { // Outline
                p.style = Paint.Style.STROKE
                p.strokeWidth = max(2f, size * 0.025f)
            }
            2 -> { // Glow
                p.setShadowLayer(size * 0.12f, 0f, 0f, color)
            }
            3 -> { // Gradient
                p.shader = LinearGradient(
                    0f, baseline - capH, 0f, baseline,
                    blend(color, Color.WHITE, 0.55f), darken(color, 0.6f), Shader.TileMode.CLAMP
                )
            }
            4 -> { // Glass
                p.color = Color.argb(150, Color.red(color), Color.green(color), Color.blue(color))
                p.setShadowLayer(size * 0.02f, 0f, 0f, Color.argb(90, 255, 255, 255))
            }
            else -> { // Solid
                p.setShadowLayer(size * 0.03f, 0f, size * 0.01f, Color.argb(64, 0, 0, 0))
            }
        }
        c.drawText(text, cx, baseline, p)

        if (cfg.showDate) {
            val ds = max(size * 0.15f, w * 0.035f)
            datePaint.textSize = ds
            datePaint.color = if (cfg.styleIndex == 4) p.color else color
            datePaint.setShadowLayer(ds * 0.15f, 0f, ds * 0.05f, Color.argb(70, 0, 0, 0))
            c.drawText(dateFmt.format(now.time), cx, cy - capH / 2f - size * 0.14f, datePaint)
        }
    }

    /** Like iOS: pick a soft tint from the photo for the "Auto" colour. */
    private fun autoColorFor(bg: Bitmap?): Int {
        if (bg == null) return Color.WHITE
        if (bg !== autoSource) {
            autoSource = bg
            autoColor = try {
                val s = Bitmap.createScaledBitmap(bg, 8, 8, true)
                var r = 0L; var g = 0L; var b = 0L
                for (y in 0 until 8) for (x in 0 until 8) {
                    val px = s.getPixel(x, y)
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px)
                }
                val hsv = FloatArray(3)
                Color.RGBToHSV((r / 64).toInt(), (g / 64).toInt(), (b / 64).toInt(), hsv)
                hsv[1] = min(hsv[1], 0.35f)
                hsv[2] = 1f
                Color.HSVToColor(hsv)
            } catch (e: Exception) {
                Color.WHITE
            }
        }
        return autoColor
    }

    private fun centerCrop(bw: Int, bh: Int, w: Int, h: Int) {
        val scale = max(w.toFloat() / bw, h.toFloat() / bh)
        val vw = (w / scale).toInt().coerceAtMost(bw)
        val vh = (h / scale).toInt().coerceAtMost(bh)
        val left = (bw - vw) / 2
        val top = (bh - vh) / 2
        src.set(left, top, left + vw, top + vh)
        dst.set(0f, 0f, w.toFloat(), h.toFloat())
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )

    private fun darken(a: Int, f: Float): Int =
        Color.rgb((Color.red(a) * f).toInt(), (Color.green(a) * f).toInt(), (Color.blue(a) * f).toInt())
}
