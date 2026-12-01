package com.mydepth.clock

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.min

/** Line-art version of the wallpaper used by the Always-On screen. */
class OutlineSet(
    val subjectEdge: Bitmap?,   // crisp outline of the cut-out subject
    val subjectGlow: Bitmap?,   // soft glow around that outline
    val sceneEdge: Bitmap?,     // faint lines of the background scene
)

object OutlineMaker {

    /** Heavy work, call off the main thread. */
    fun make(bg: Bitmap?, fg: Bitmap?, workW: Int = 540): OutlineSet? {
        val src = bg ?: fg ?: return null
        val w = min(workW, src.width)
        val h = (src.height.toLong() * w / src.width).toInt().coerceAtLeast(1)

        var subjectEdge: Bitmap? = null
        var glow: Bitmap? = null
        var inside: BooleanArray? = null

        if (fg != null) {
            val s = Bitmap.createScaledBitmap(fg, w, h, true)
            val px = IntArray(w * h)
            s.getPixels(px, 0, w, 0, 0, w, h)
            val a = BooleanArray(w * h) { (px[it] ushr 24) > 128 }
            inside = a
            val out = IntArray(w * h)
            val r = 2
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val i = y * w + x
                    if (!a[i]) continue
                    var edge = false
                    var dy = -r
                    while (dy <= r && !edge) {
                        val ny = y + dy
                        if (ny in 0 until h) {
                            var dx = -r
                            while (dx <= r) {
                                val nx = x + dx
                                if (nx in 0 until w && !a[ny * w + nx]) { edge = true; break }
                                dx++
                            }
                        }
                        dy++
                    }
                    if (edge) out[i] = Color.WHITE
                }
            }
            subjectEdge = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)

            // soft glow
            val blur = Paint().apply { maskFilter = BlurMaskFilter(w * 0.014f, BlurMaskFilter.Blur.NORMAL) }
            val off = IntArray(2)
            val alpha = subjectEdge.extractAlpha(blur, off)
            val g = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(g).drawBitmap(alpha, off[0].toFloat(), off[1].toFloat(), Paint().apply { color = Color.WHITE })
            glow = g
        }

        // Faint scene lines from the background (Sobel edges on a smoothed, half-size copy).
        var sceneEdge: Bitmap? = null
        if (bg != null) {
            val sw = (w / 2).coerceAtLeast(1)
            val sh = (h / 2).coerceAtLeast(1)
            val s = Bitmap.createScaledBitmap(bg, sw, sh, true)
            val px = IntArray(sw * sh)
            s.getPixels(px, 0, sw, 0, 0, sw, sh)
            val lum = IntArray(sw * sh) {
                val p = px[it]
                (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
            }
            val out = IntArray(sw * sh)
            for (y in 1 until sh - 1) {
                for (x in 1 until sw - 1) {
                    val i = y * sw + x
                    if (inside != null) {
                        val fi = (y * 2).coerceAtMost(h - 1) * w + (x * 2).coerceAtMost(w - 1)
                        if (inside[fi]) continue
                    }
                    val gx = -lum[i - sw - 1] - 2 * lum[i - 1] - lum[i + sw - 1] +
                            lum[i - sw + 1] + 2 * lum[i + 1] + lum[i + sw + 1]
                    val gy = -lum[i - sw - 1] - 2 * lum[i - sw] - lum[i - sw + 1] +
                            lum[i + sw - 1] + 2 * lum[i + sw] + lum[i + sw + 1]
                    val mag = abs(gx) + abs(gy)
                    val v = ((mag - 90) / 160f).coerceIn(0f, 1f)
                    if (v > 0f) out[i] = Color.argb((v * 255).toInt(), 255, 255, 255)
                }
            }
            sceneEdge = Bitmap.createBitmap(out, sw, sh, Bitmap.Config.ARGB_8888)
        }

        return OutlineSet(subjectEdge, glow, sceneEdge)
    }
}
