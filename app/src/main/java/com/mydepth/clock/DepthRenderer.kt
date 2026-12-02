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
    private val src = Rect()
    private val dst = RectF()
    private val bounds = Rect()
    private val dateFmt = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())

    private var autoSource: Bitmap? = null
    private var autoColor: Int = Color.WHITE

    fun draw(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?,
        cfg: ClockConfig, now: Calendar, is24: Boolean,
        clockAlpha: Float = 1f
    ) = drawLayered(c, w, h, bg, fg, cfg, now, is24, 1f, 1f, 0f, clockAlpha)

    /**
     * Background, clock and subject with their own zoom (for the depth-motion wake effect).
     * fgShift moves the subject up/down as a fraction of height.
     */
    fun drawLayered(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?,
        cfg: ClockConfig, now: Calendar, is24: Boolean,
        bgScale: Float, fgScale: Float, fgShift: Float, clockAlpha: Float
    ) {
        if (w <= 0 || h <= 0) return
        bitmapPaint.colorFilter = Filters.filter(cfg.filterIndex)

        if (bg == null) {
            c.drawColor(Color.BLACK)
        } else {
            c.save()
            c.scale(bgScale, bgScale, w / 2f, h / 2f)
            centerCrop(bg.width, bg.height, w, h)
            c.drawBitmap(bg, src, dst, bitmapPaint)
            c.restore()
        }

        val color = Palette.color(cfg.colorIndex, autoColorFor(bg))
        val depth = cfg.depthOn && fg != null
        if (depth) clockWithAlpha(c, w, h, cfg, now, is24, color, clockAlpha)
        if (fg != null) {
            c.save()
            c.translate(0f, fgShift * h)
            c.scale(fgScale, fgScale, w / 2f, h / 2f)
            drawForeground(c, w, h, fg)
            c.restore()
        }
        if (!depth) clockWithAlpha(c, w, h, cfg, now, is24, color, clockAlpha)
    }

    fun autoTint(bg: Bitmap?): Int = autoColorFor(bg)

    /** Living lock screen: own zoom + offset per layer, particles behind and/or in front of the subject. */
    fun drawLiving(
        c: Canvas, w: Int, h: Int,
        bg: Bitmap?, fg: Bitmap?,
        cfg: ClockConfig, now: Calendar, is24: Boolean,
        bgScale: Float, fgScale: Float, fgShift: Float,
        bgDx: Float, bgDy: Float, fgDx: Float, fgDy: Float,
        clockAlpha: Float,
        fxBack: ((Canvas) -> Unit)?, fxFront: ((Canvas) -> Unit)?
    ) {
        if (w <= 0 || h <= 0) return
        bitmapPaint.colorFilter = Filters.filter(cfg.filterIndex)
        c.drawColor(Color.BLACK)
        if (bg != null) {
            c.save()
            c.translate(bgDx, bgDy)
            c.scale(bgScale, bgScale, w / 2f, h / 2f)
            centerCrop(bg.width, bg.height, w, h)
            c.drawBitmap(bg, src, dst, bitmapPaint)
            c.restore()
        }
        fxBack?.invoke(c)
        val color = Palette.color(cfg.colorIndex, autoColorFor(bg))
        val depth = cfg.depthOn && fg != null
        if (depth) clockWithAlpha(c, w, h, cfg, now, is24, color, clockAlpha)
        if (fg != null) {
            c.save()
            c.translate(fgDx, fgDy + fgShift * h)
            c.scale(fgScale, fgScale, w / 2f, h / 2f)
            drawForeground(c, w, h, fg)
            c.restore()
        }
        if (!depth) clockWithAlpha(c, w, h, cfg, now, is24, color, clockAlpha)
        fxFront?.invoke(c)
    }

    private fun clockWithAlpha(c: Canvas, w: Int, h: Int, cfg: ClockConfig, now: Calendar, is24: Boolean, color: Int, a: Float) {
        if (a <= 0.003f) { clockRect.setEmpty(); return }
        if (a >= 0.997f) { drawClock(c, w, h, cfg, now, is24, color); return }
        val l = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (a * 255).toInt())
        drawClock(c, w, h, cfg, now, is24, color)
        c.restoreToCount(l)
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

    /** Where the clock was last drawn (for touch dragging in the editor). */
    val clockRect = RectF()

    private val dayFmt = SimpleDateFormat("EEEE", Locale.getDefault())

    private fun styleTime(p: Paint, cfg: ClockConfig, color: Int, size: Float, top: Float, bottom: Float) {
        p.shader = null
        p.clearShadowLayer()
        p.style = Paint.Style.FILL
        p.color = color
        when (cfg.styleIndex) {
            1 -> { p.style = Paint.Style.STROKE; p.strokeWidth = max(2f, size * 0.022f) }
            2 -> p.setShadowLayer(size * 0.12f, 0f, 0f, color)
            3 -> p.shader = LinearGradient(0f, top, 0f, bottom, blend(color, Color.WHITE, 0.55f), darken(color, 0.6f), Shader.TileMode.CLAMP)
            4 -> {
                p.color = Color.argb(150, Color.red(color), Color.green(color), Color.blue(color))
                p.setShadowLayer(size * 0.02f, 0f, 0f, Color.argb(90, 255, 255, 255))
            }
            else -> p.setShadowLayer(size * 0.03f, 0f, size * 0.01f, Color.argb(64, 0, 0, 0))
        }
    }

    private fun drawClock(
        c: Canvas, w: Int, h: Int, cfg: ClockConfig,
        now: Calendar, is24: Boolean, color: Int
    ) {
        val size = cfg.sizeFrac * w
        val minute = String.format(Locale.US, "%02d", now.get(Calendar.MINUTE))
        val hour = if (is24) String.format(Locale.US, "%02d", now.get(Calendar.HOUR_OF_DAY))
        else now.get(Calendar.HOUR).let { if (it == 0) 12 else it }.let {
            if (cfg.layout == ClockLayouts.STACKED) String.format(Locale.US, "%02d", it) else it.toString()
        }
        val color2 = if (cfg.color2Index >= 0) Palette.color(cfg.color2Index, color) else color

        val p = timePaint
        p.typeface = Fonts.typeface(cfg.fontIndex)
        p.textSize = size
        p.getTextBounds("0", 0, 1, bounds)
        val capH = bounds.height().toFloat()
        val cx = cfg.xFrac * w
        val cy = cfg.yFrac * h

        if (cfg.layout == ClockLayouts.STACKED) {
            val gap = capH * 0.12f
            val total = capH * 2 + gap
            val top = cy - total / 2f
            val base1 = top + capH
            val base2 = base1 + gap + capH
            val width = max(p.measureText(hour), p.measureText(minute))
            styleTime(p, cfg, color, size, top, base1)
            c.drawText(hour, cx, base1, p)
            styleTime(p, cfg, color2, size, base1 + gap, base2)
            c.drawText(minute, cx, base2, p)
            var rectTop = top
            if (cfg.showDate) {
                datePaint.typeface = p.typeface
                datePaint.textSize = size * 0.24f
                datePaint.color = color
                datePaint.setShadowLayer(size * 0.02f, 0f, size * 0.008f, Color.argb(70, 0, 0, 0))
                val day = dayFmt.format(now.time).uppercase(Locale.getDefault())
                val dy = top - capH * 0.12f
                c.drawText(day, cx, dy, datePaint)
                rectTop = dy - size * 0.2f
                datePaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            clockRect.set(cx - width / 2f, rectTop, cx + width / 2f, base2)
        } else {
            val text = "$hour:$minute"
            val baseline = cy + capH / 2f
            val tw = p.measureText(text)
            if (color2 == color) {
                styleTime(p, cfg, color, size, baseline - capH, baseline)
                c.drawText(text, cx, baseline, p)
            } else {
                val left = cx - tw / 2f
                p.textAlign = Paint.Align.LEFT
                val head = "$hour:"
                styleTime(p, cfg, color, size, baseline - capH, baseline)
                c.drawText(head, left, baseline, p)
                styleTime(p, cfg, color2, size, baseline - capH, baseline)
                c.drawText(minute, left + p.measureText(head), baseline, p)
                p.textAlign = Paint.Align.CENTER
            }
            var rectTop = baseline - capH
            if (cfg.showDate) {
                val ds = max(size * 0.15f, w * 0.035f)
                datePaint.textSize = ds
                datePaint.color = color
                datePaint.setShadowLayer(ds * 0.15f, 0f, ds * 0.05f, Color.argb(70, 0, 0, 0))
                val dy = cy - capH / 2f - size * 0.14f
                c.drawText(dateFmt.format(now.time), cx, dy, datePaint)
                rectTop = dy - ds
            }
            clockRect.set(cx - tw / 2f, rectTop, cx + tw / 2f, baseline)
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
