package com.mydepth.clock

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Built-in depth wallpapers, drawn in code (no downloads, no copyright issues).
 * Each returns (background, foreground). The foreground layer covers part of the clock
 * which sits at ~22% from the top, so the depth effect is visible straight away.
 */
object Presets {
    val names = listOf(
        "Alpine Sunset", "Night City", "Palm Beach", "Pine Forest",
        "Blue Planet", "Desert Cactus", "Hot Air Balloon", "Aurora"
    )

    fun generate(i: Int, w: Int, h: Int): Pair<Bitmap, Bitmap> {
        val bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val s = Scene(Canvas(bg), Canvas(fg), w.toFloat(), h.toFloat())
        when (i) {
            0 -> s.alpine()
            1 -> s.city()
            2 -> s.palm()
            3 -> s.forest()
            4 -> s.planet()
            5 -> s.desert()
            6 -> s.balloon()
            else -> s.aurora()
        }
        return Pair(bg, fg)
    }

    private class Scene(val b: Canvas, val f: Canvas, val w: Float, val h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun c(hex: String) = Color.parseColor(hex)
        fun X(v: Float) = v * w
        fun Y(v: Float) = v * h

        fun reset(): Paint {
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            return p
        }

        fun sky(cv: Canvas, colors: IntArray, pos: FloatArray?) {
            reset().shader = LinearGradient(0f, 0f, 0f, h, colors, pos, Shader.TileMode.CLAMP)
            cv.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }

        fun glowCircle(cv: Canvas, cx: Float, cy: Float, r: Float, color: Int, glow: Float) {
            reset().shader = RadialGradient(
                cx, cy, r * glow,
                intArrayOf(Color.argb(110, Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
            cv.drawCircle(cx, cy, r * glow, p)
            reset().color = color
            cv.drawCircle(cx, cy, r, p)
        }

        /** pts = x,y pairs as fractions, from left (x=0) to right (x=1); closes along the bottom. */
        fun ridge(pts: FloatArray, bottom: Float = h): Path {
            val path = Path()
            path.moveTo(0f, bottom)
            var k = 0
            while (k < pts.size) { path.lineTo(X(pts[k]), Y(pts[k + 1])); k += 2 }
            path.lineTo(w, bottom)
            path.close()
            return path
        }

        fun poly(vararg pts: Float): Path {
            val path = Path()
            path.moveTo(X(pts[0]), Y(pts[1]))
            var k = 2
            while (k < pts.size) { path.lineTo(X(pts[k]), Y(pts[k + 1])); k += 2 }
            path.close()
            return path
        }

        fun fillPath(cv: Canvas, path: Path, color: Int) { reset().color = color; cv.drawPath(path, p) }

        fun fillPathGrad(cv: Canvas, path: Path, top: Int, bottom: Int, y0: Float, y1: Float) {
            reset().shader = LinearGradient(0f, y0, 0f, y1, top, bottom, Shader.TileMode.CLAMP)
            cv.drawPath(path, p)
            p.shader = null
        }

        fun stars(cv: Canvas, n: Int, maxY: Float, seed: Int) {
            val r = Random(seed)
            reset()
            repeat(n) {
                p.color = Color.argb(80 + r.nextInt(175), 255, 255, 255)
                cv.drawCircle(r.nextFloat() * w, r.nextFloat() * maxY * h, w * (0.0015f + r.nextFloat() * 0.0035f), p)
            }
        }

        // ---------------------------------------------------------------- scenes

        fun alpine() {
            sky(b, intArrayOf(c("#2B1055"), c("#7B2F7A"), c("#F0626B"), c("#FDB36B")), floatArrayOf(0f, 0.35f, 0.6f, 0.8f))
            glowCircle(b, X(0.5f), Y(0.5f), X(0.12f), c("#FFE3A3"), 3f)
            fillPath(b, ridge(floatArrayOf(0f, 0.52f, 0.15f, 0.47f, 0.3f, 0.53f, 0.45f, 0.46f, 0.6f, 0.5f, 0.8f, 0.44f, 1f, 0.5f)), c("#8E3F7E"))
            fillPath(b, ridge(floatArrayOf(0f, 0.6f, 0.2f, 0.55f, 0.4f, 0.62f, 0.7f, 0.54f, 1f, 0.6f)), c("#5B2A6E"))
            val main = ridge(floatArrayOf(0f, 0.55f, 0.2f, 0.42f, 0.38f, 0.30f, 0.5f, 0.27f, 0.62f, 0.19f, 0.75f, 0.33f, 0.9f, 0.38f, 1f, 0.46f))
            fillPathGrad(f, main, c("#2A1745"), c("#0A0614"), Y(0.19f), Y(0.8f))
            fillPath(f, poly(0.62f, 0.19f, 0.555f, 0.255f, 0.59f, 0.245f, 0.61f, 0.27f, 0.64f, 0.25f, 0.685f, 0.258f), Color.argb(235, 243, 230, 245))
            fillPath(f, ridge(floatArrayOf(0f, 0.78f, 0.3f, 0.72f, 0.6f, 0.8f, 1f, 0.74f)), c("#06030C"))
        }

        fun city() {
            sky(b, intArrayOf(c("#050A1F"), c("#1B2A5A"), c("#4A3B7E")), floatArrayOf(0f, 0.5f, 1f))
            stars(b, 160, 0.6f, 7)
            glowCircle(b, X(0.8f), Y(0.1f), X(0.06f), c("#F5F1D8"), 3.5f)
            val r = Random(3)
            // back buildings (behind clock)
            var x = 0f
            while (x < w) {
                val bw = X(0.06f + r.nextFloat() * 0.08f)
                val top = Y(0.5f + r.nextFloat() * 0.12f)
                reset().color = c("#1C2350"); b.drawRect(x, top, x + bw, h, p)
                x += bw
            }
            // front buildings
            x = -X(0.02f)
            val tops = mutableListOf<FloatArray>()
            while (x < w) {
                val bw = X(0.09f + r.nextFloat() * 0.09f)
                val top = Y(0.55f + r.nextFloat() * 0.18f)
                tops.add(floatArrayOf(x, top, bw))
                x += bw + X(0.005f)
            }
            // landmark towers that rise into the clock
            tops.add(floatArrayOf(X(0.25f), Y(0.36f), X(0.1f)))
            tops.add(floatArrayOf(X(0.55f), Y(0.31f), X(0.11f)))
            val dark = c("#0B0F22")
            for (t in tops) { reset().color = dark; f.drawRect(t[0], t[1], t[0] + t[2], h, p) }
            // tapered crown + spire on the big tower
            fillPath(f, poly(0.55f, 0.31f, 0.66f, 0.31f, 0.635f, 0.25f, 0.575f, 0.25f), dark)
            fillPath(f, poly(0.575f, 0.25f, 0.635f, 0.25f, 0.61f, 0.215f, 0.6f, 0.215f), dark)
            reset().color = dark; p.strokeWidth = max(2f, X(0.008f)); p.style = Paint.Style.STROKE
            f.drawLine(X(0.605f), Y(0.215f), X(0.605f), Y(0.15f), p)
            reset().color = c("#FF4D5E"); f.drawCircle(X(0.605f), Y(0.15f), X(0.007f), p)
            // windows
            val win = X(0.012f)
            for (t in tops) {
                var wy = t[1] + win * 2
                while (wy < h - win) {
                    var wx = t[0] + win
                    while (wx < t[0] + t[2] - win * 1.5f) {
                        if (r.nextFloat() < 0.35f) {
                            reset().color = Color.argb(150 + r.nextInt(100), 255, 214, 130)
                            f.drawRect(wx, wy, wx + win, wy + win * 1.3f, p)
                        }
                        wx += win * 2.2f
                    }
                    wy += win * 2.6f
                }
            }
        }

        fun palm() {
            sky(b, intArrayOf(c("#1FA2C9"), c("#7FD8E8"), c("#FFD9A0")), floatArrayOf(0f, 0.42f, 0.6f))
            glowCircle(b, X(0.25f), Y(0.53f), X(0.07f), c("#FFF4C9"), 3f)
            reset().shader = LinearGradient(0f, Y(0.6f), 0f, Y(0.78f), c("#1677A8"), c("#3FB0C9"), Shader.TileMode.CLAMP)
            b.drawRect(0f, Y(0.6f), w, Y(0.78f), p)
            reset().shader = LinearGradient(0f, Y(0.78f), 0f, h, c("#F2D3A0"), c("#E2B475"), Shader.TileMode.CLAMP)
            b.drawRect(0f, Y(0.78f), w, h, p)
            reset().color = Color.argb(200, 255, 255, 255); p.style = Paint.Style.STROKE; p.strokeWidth = X(0.008f)
            val wave = Path(); wave.moveTo(0f, Y(0.78f))
            var k = 0
            while (k < 8) { wave.quadTo(X(k * 0.125f + 0.0625f), Y(0.77f), X((k + 1) * 0.125f), Y(0.78f)); k++ }
            b.drawPath(wave, p)

            // trunk
            val crownX = X(0.62f); val crownY = Y(0.24f)
            val trunk = Path(); trunk.moveTo(X(0.12f), h); trunk.quadTo(X(0.3f), Y(0.55f), crownX, crownY)
            reset().color = c("#5A3A22"); p.style = Paint.Style.STROKE; p.strokeWidth = X(0.04f); p.strokeCap = Paint.Cap.ROUND
            f.drawPath(trunk, p)
            // fronds
            val angles = floatArrayOf(-175f, -145f, -112f, -80f, -48f, -15f, 15f, 45f, 150f, 175f)
            for ((n, a) in angles.withIndex()) {
                val rad = Math.toRadians(a.toDouble())
                val len = X(if (a > -120f && a < -60f) 0.24f else 0.3f)
                val droop = if (a > -120f && a < -60f) 0f else X(0.1f)
                val tx = crownX + (cos(rad) * len).toFloat()
                val ty = crownY + (sin(rad) * len).toFloat() + droop
                val mx = (crownX + tx) / 2f; val my = (crownY + ty) / 2f - X(0.04f)
                val dx = tx - crownX; val dy = ty - crownY
                val l = kotlin.math.sqrt(dx * dx + dy * dy)
                val nx = -dy / l * X(0.045f); val ny = dx / l * X(0.045f)
                val leaf = Path()
                leaf.moveTo(crownX, crownY)
                leaf.quadTo(mx + nx, my + ny, tx, ty)
                leaf.quadTo(mx - nx, my - ny, crownX, crownY)
                leaf.close()
                fillPath(f, leaf, if (n % 2 == 0) c("#1E5B2E") else c("#154224"))
            }
            reset().color = c("#4A3016")
            f.drawCircle(crownX - X(0.02f), crownY + X(0.03f), X(0.022f), p)
            f.drawCircle(crownX + X(0.02f), crownY + X(0.035f), X(0.022f), p)
            f.drawCircle(crownX, crownY + X(0.055f), X(0.022f), p)
        }

        private fun pine(cv: Canvas, cx: Float, baseY: Float, topY: Float, halfW: Float, color: Int) {
            val trunkH = (baseY - topY) * 0.1f
            reset().color = c("#2B1D14")
            cv.drawRect(cx - halfW * 0.08f, baseY - trunkH * 1.5f, cx + halfW * 0.08f, baseY, p)
            val total = baseY - trunkH - topY
            val n = 6
            for (k in 0 until n) {
                val top = topY + total * k / n * 0.85f
                val bottom = topY + total * (k + 1.4f) / n
                val hw = halfW * (0.35f + 0.65f * (k + 1) / n)
                val tri = Path()
                tri.moveTo(cx, top); tri.lineTo(cx - hw, bottom); tri.lineTo(cx + hw, bottom); tri.close()
                reset().color = color
                cv.drawPath(tri, p)
            }
        }

        fun forest() {
            sky(b, intArrayOf(c("#DCE8E3"), c("#A9C1B7"), c("#6E8C82")), floatArrayOf(0f, 0.55f, 1f))
            glowCircle(b, X(0.3f), Y(0.4f), X(0.08f), c("#FFF8E7"), 2.5f)
            val r = Random(11)
            var x = -X(0.05f)
            while (x < w) { pine(b, x, Y(0.68f), Y(0.5f + r.nextFloat() * 0.06f), X(0.06f), c("#93AEA4")); x += X(0.07f) }
            x = -X(0.03f)
            while (x < w) { pine(b, x, Y(0.8f), Y(0.56f + r.nextFloat() * 0.08f), X(0.08f), c("#6F8A80")); x += X(0.1f) }
            reset().shader = LinearGradient(0f, Y(0.55f), 0f, Y(0.85f), Color.argb(0, 255, 255, 255), Color.argb(120, 240, 245, 242), Shader.TileMode.CLAMP)
            b.drawRect(0f, Y(0.55f), w, Y(0.85f), p)
            pine(f, X(0.16f), h, Y(0.30f), X(0.2f), c("#22352E"))
            pine(f, X(0.92f), h, Y(0.36f), X(0.18f), c("#22352E"))
            pine(f, X(0.62f), h * 1.02f, Y(0.17f), X(0.24f), c("#1A2B25"))
            reset().color = c("#1A2B25"); f.drawRect(0f, Y(0.93f), w, h, p)
        }

        fun planet() {
            sky(b, intArrayOf(c("#000000"), c("#0B0B2B")), null)
            reset().shader = RadialGradient(X(0.2f), Y(0.3f), X(0.6f), Color.argb(120, 106, 44, 145), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            b.drawRect(0f, 0f, w, h, p)
            reset().shader = RadialGradient(X(0.85f), Y(0.12f), X(0.5f), Color.argb(100, 31, 91, 168), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            b.drawRect(0f, 0f, w, h, p)
            stars(b, 260, 1f, 21)
            glowCircle(b, X(0.82f), Y(0.08f), X(0.035f), c("#D9D4CC"), 2f)

            val r = X(1.0f)
            val cx = X(0.5f); val cy = Y(0.215f) + r
            reset().shader = RadialGradient(
                cx, cy, r * 1.09f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(140, 80, 200, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.9f, 0.925f, 1f), Shader.TileMode.CLAMP
            )
            b.drawCircle(cx, cy, r * 1.09f, p)

            reset().shader = RadialGradient(
                X(0.35f), Y(0.215f) + X(0.25f), r * 1.4f,
                intArrayOf(c("#6FD3FF"), c("#1E3A8A"), c("#070A1E")), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            f.drawCircle(cx, cy, r, p)
            f.save()
            val clip = Path(); clip.addCircle(cx, cy, r, Path.Direction.CW)
            f.clipPath(clip)
            reset().color = Color.argb(28, 255, 255, 255)
            for (k in 0 until 5) {
                val y = Y(0.215f) + X(0.06f + k * 0.11f)
                f.drawOval(cx - r * 1.2f, y, cx + r * 1.2f, y + X(0.035f), p)
            }
            f.restore()
        }

        fun desert() {
            sky(b, intArrayOf(c("#FF7E5F"), c("#FEB47B"), c("#FFD6A5")), floatArrayOf(0f, 0.5f, 0.65f))
            glowCircle(b, X(0.32f), Y(0.5f), X(0.15f), c("#FFF1C1"), 2f)
            val dune1 = Path(); dune1.moveTo(0f, h); dune1.lineTo(0f, Y(0.64f))
            dune1.quadTo(X(0.3f), Y(0.58f), X(0.6f), Y(0.64f)); dune1.quadTo(X(0.85f), Y(0.69f), w, Y(0.62f)); dune1.lineTo(w, h); dune1.close()
            fillPath(b, dune1, c("#E08A4F"))
            val dune2 = Path(); dune2.moveTo(0f, h); dune2.lineTo(0f, Y(0.74f))
            dune2.quadTo(X(0.4f), Y(0.68f), X(0.7f), Y(0.75f)); dune2.quadTo(X(0.9f), Y(0.79f), w, Y(0.73f)); dune2.lineTo(w, h); dune2.close()
            fillPath(b, dune2, c("#C96F3B"))

            val green = c("#2F6B3A")
            // trunk
            reset().color = green
            val tw = X(0.11f)
            f.drawRoundRect(X(0.62f) - tw / 2, Y(0.19f), X(0.62f) + tw / 2, Y(0.9f), tw / 2, tw / 2, p)
            // arms
            reset().color = green; p.style = Paint.Style.STROKE; p.strokeWidth = X(0.08f)
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val armL = Path(); armL.moveTo(X(0.62f), Y(0.52f)); armL.lineTo(X(0.46f), Y(0.52f)); armL.lineTo(X(0.46f), Y(0.37f))
            f.drawPath(armL, p)
            val armR = Path(); armR.moveTo(X(0.62f), Y(0.6f)); armR.lineTo(X(0.78f), Y(0.6f)); armR.lineTo(X(0.78f), Y(0.45f))
            f.drawPath(armR, p)
            // ribs
            reset().color = c("#3E8A4C"); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, X(0.006f))
            f.drawLine(X(0.62f), Y(0.2f), X(0.62f), Y(0.88f), p)
            f.drawLine(X(0.595f), Y(0.21f), X(0.595f), Y(0.88f), p)
            f.drawLine(X(0.645f), Y(0.21f), X(0.645f), Y(0.88f), p)
            // small cactus
            reset().color = c("#285C32")
            f.drawRoundRect(X(0.13f), Y(0.7f), X(0.18f), Y(0.9f), X(0.025f), X(0.025f), p)
            // ground
            val ground = Path(); ground.moveTo(0f, h); ground.lineTo(0f, Y(0.87f))
            ground.quadTo(X(0.5f), Y(0.84f), w, Y(0.88f)); ground.lineTo(w, h); ground.close()
            fillPath(f, ground, c("#8C4A2B"))
        }

        private fun cloud(cv: Canvas, cx: Float, cy: Float, s: Float, alpha: Int) {
            reset().color = Color.argb(alpha, 255, 255, 255)
            cv.drawCircle(cx, cy, s, p)
            cv.drawCircle(cx - s * 1.1f, cy + s * 0.3f, s * 0.75f, p)
            cv.drawCircle(cx + s * 1.1f, cy + s * 0.25f, s * 0.8f, p)
            cv.drawRoundRect(cx - s * 1.8f, cy + s * 0.2f, cx + s * 1.9f, cy + s * 0.95f, s * 0.4f, s * 0.4f, p)
        }

        fun balloon() {
            sky(b, intArrayOf(c("#5FB3F0"), c("#DFF3FF")), null)
            cloud(b, X(0.2f), Y(0.12f), X(0.07f), 220)
            cloud(b, X(0.85f), Y(0.4f), X(0.06f), 200)
            cloud(b, X(0.35f), Y(0.55f), X(0.09f), 230)
            // tiny far balloon
            reset().color = c("#F4A261"); b.drawCircle(X(0.18f), Y(0.42f), X(0.035f), p)
            fillPath(b, ridge(floatArrayOf(0f, 0.8f, 0.3f, 0.75f, 0.6f, 0.8f, 1f, 0.74f)), c("#7CC47F"))
            fillPath(b, ridge(floatArrayOf(0f, 0.88f, 0.4f, 0.84f, 0.8f, 0.9f, 1f, 0.87f)), c("#5BAA63"))

            val r = X(0.14f); val cx = X(0.66f); val cy = Y(0.172f) + r
            val env = Path()
            env.addCircle(cx, cy, r, Path.Direction.CW)
            val skirt = Path()
            skirt.moveTo(cx - r * 0.9f, cy + r * 0.4f); skirt.lineTo(cx + r * 0.9f, cy + r * 0.4f)
            skirt.lineTo(cx + r * 0.3f, cy + r * 1.3f); skirt.lineTo(cx - r * 0.3f, cy + r * 1.3f); skirt.close()
            env.op(skirt, Path.Op.UNION)
            f.save()
            f.clipPath(env)
            val stripes = intArrayOf(c("#E63946"), c("#F1FAEE"), c("#F4A261"), c("#2A9D8F"))
            var sx = cx - r; var k = 0
            while (sx < cx + r) {
                reset().color = stripes[k % stripes.size]
                f.drawRect(sx, cy - r, sx + r * 0.25f, cy + r * 1.4f, p)
                sx += r * 0.25f; k++
            }
            reset().shader = RadialGradient(cx - r * 0.4f, cy - r * 0.4f, r * 1.6f, Color.argb(60, 255, 255, 255), Color.argb(90, 0, 0, 0), Shader.TileMode.CLAMP)
            f.drawPath(env, p)
            f.restore()
            reset().color = c("#6B4423"); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, X(0.004f))
            f.drawLine(cx - r * 0.3f, cy + r * 1.3f, cx - r * 0.17f, cy + r * 1.55f, p)
            f.drawLine(cx + r * 0.3f, cy + r * 1.3f, cx + r * 0.17f, cy + r * 1.55f, p)
            reset().color = c("#8B5A2B")
            f.drawRect(cx - r * 0.18f, cy + r * 1.55f, cx + r * 0.18f, cy + r * 1.8f, p)
        }

        fun aurora() {
            sky(b, intArrayOf(c("#020617"), c("#0B1B3A"), c("#12324A")), floatArrayOf(0f, 0.6f, 1f))
            stars(b, 200, 0.8f, 33)
            val bands = arrayOf(
                Triple(c("#39FF88"), 0.16f, 120),
                Triple(c("#00E5FF"), 0.24f, 90),
                Triple(c("#B266FF"), 0.32f, 70),
            )
            for ((i, band) in bands.withIndex()) {
                val path = Path()
                path.moveTo(-X(0.1f), Y(band.second))
                var x = -0.1f
                while (x <= 1.1f) {
                    val y = band.second + 0.04f * sin((x * 6f + i * 1.7f).toDouble()).toFloat()
                    path.lineTo(X(x), Y(y)); x += 0.05f
                }
                reset().style = Paint.Style.STROKE
                p.strokeWidth = X(0.12f)
                p.color = Color.argb(band.third, Color.red(band.first), Color.green(band.first), Color.blue(band.first))
                p.maskFilter = BlurMaskFilter(X(0.05f), BlurMaskFilter.Blur.NORMAL)
                b.drawPath(path, p)
            }
            p.maskFilter = null

            val mtn = ridge(floatArrayOf(0f, 0.42f, 0.2f, 0.3f, 0.38f, 0.2f, 0.55f, 0.34f, 0.68f, 0.38f, 0.8f, 0.3f, 1f, 0.44f))
            fillPathGrad(f, mtn, c("#1B2B44"), c("#0A1220"), Y(0.2f), Y(0.9f))
            val snow = Color.argb(240, 221, 232, 245)
            fillPath(f, poly(0.38f, 0.2f, 0.31f, 0.25f, 0.35f, 0.245f, 0.37f, 0.27f, 0.4f, 0.25f, 0.45f, 0.26f), snow)
            fillPath(f, poly(0.8f, 0.3f, 0.75f, 0.335f, 0.78f, 0.33f, 0.8f, 0.35f, 0.83f, 0.33f, 0.86f, 0.34f), snow)
            fillPath(f, ridge(floatArrayOf(0f, 0.88f, 0.5f, 0.86f, 1f, 0.89f)), c("#CFDCEB"))
            // cabin
            reset().color = c("#3B2A20"); f.drawRect(X(0.6f), Y(0.82f), X(0.72f), Y(0.875f), p)
            fillPath(f, poly(0.585f, 0.825f, 0.66f, 0.79f, 0.735f, 0.825f), c("#E8EEF6"))
            glowCircle(f, X(0.645f), Y(0.845f), X(0.012f), c("#FFC857"), 3f)
        }
    }
}
