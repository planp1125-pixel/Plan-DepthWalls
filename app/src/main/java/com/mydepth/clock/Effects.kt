package com.mydepth.clock

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lock-screen motion effects drawn in code (no video needed).
 * They run only while the lock screen is showing, and stop when you unlock.
 */
object Fx {
    const val AUTO = -1
    const val OFF = 0
    const val RAIN = 1
    const val SNOW = 2
    const val STARS = 3
    const val FIREFLIES = 4
    const val EMBERS = 5
    const val BOKEH = 6
    const val DUST = 7

    val names = listOf("Auto", "Off", "Rain", "Snow", "Stars", "Fireflies", "Embers", "Light", "Dust")
    val ids = intArrayOf(AUTO, OFF, RAIN, SNOW, STARS, FIREFLIES, EMBERS, BOKEH, DUST)

    fun forCategory(cat: String?): Int = when (cat) {
        "anime", "cars", "neon" -> RAIN
        "space", "minimal" -> STARS
        "nature" -> FIREFLIES
        "heroes" -> EMBERS
        "aesthetic" -> BOKEH
        else -> DUST
    }

    fun categoryFromUrl(url: String?): String? =
        url?.substringAfter("/wallpapers/", "")?.substringBefore("/")?.takeIf { it.isNotEmpty() }

    fun setCategory(c: Context, cat: String?) = Store.prefs(c).edit().putString("wall_cat", cat ?: "").apply()
    fun category(c: Context): String? = Store.prefs(c).getString("wall_cat", "")?.takeIf { it.isNotEmpty() }

    /** Effect to use for [cfg], resolving Auto from the wallpaper's category. */
    fun resolve(c: Context, cfg: ClockConfig, catOverride: String? = null): Int =
        if (cfg.fxType == AUTO) forCategory(catOverride ?: category(c)) else cfg.fxType

    /** Front effects fall in front of the subject; the rest sit behind it. */
    fun inFront(type: Int) = type == RAIN || type == SNOW || type == EMBERS
}

/** A field of particles for one effect. Call [step] then [draw] every frame. */
class ParticleField(val type: Int, seed: Int = 7) {
    private val rnd = Random(seed)
    private val n = when (type) {
        Fx.RAIN -> 140; Fx.SNOW -> 90; Fx.STARS -> 110; Fx.FIREFLIES -> 26
        Fx.EMBERS -> 45; Fx.BOKEH -> 16; Fx.DUST -> 60; else -> 0
    }
    private val x = FloatArray(n) { rnd.nextFloat() }
    private val y = FloatArray(n) { rnd.nextFloat() }
    private val sz = FloatArray(n) { rnd.nextFloat() }
    private val sp = FloatArray(n) { 0.5f + rnd.nextFloat() }
    private val ph = FloatArray(n) { rnd.nextFloat() * 6.283f }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f

    /** Advance by [dtMs] milliseconds. Positions are fractions of the screen. */
    fun step(dtMs: Long) {
        val dt = (dtMs.coerceIn(0, 100)) / 1000f
        t += dt
        for (i in 0 until n) {
            when (type) {
                Fx.RAIN -> { y[i] += dt * 1.6f * sp[i]; x[i] += dt * 0.18f * sp[i] }
                Fx.SNOW -> { y[i] += dt * 0.07f * sp[i]; x[i] += dt * 0.03f * sin(t * 0.8f + ph[i]) }
                Fx.FIREFLIES -> { x[i] += dt * 0.025f * sin(t * 0.5f + ph[i]); y[i] -= dt * 0.012f * sp[i] }
                Fx.EMBERS -> { y[i] -= dt * 0.08f * sp[i]; x[i] += dt * 0.03f * sin(t * 1.3f + ph[i]) }
                Fx.BOKEH -> { y[i] -= dt * 0.012f * sp[i]; x[i] += dt * 0.008f * sin(t * 0.3f + ph[i]) }
                Fx.DUST -> { y[i] -= dt * 0.015f * sp[i]; x[i] += dt * 0.01f * sin(t * 0.6f + ph[i]) }
            }
            if (y[i] > 1.05f) { y[i] = -0.05f; x[i] = rnd.nextFloat() }
            if (y[i] < -0.05f) { y[i] = 1.05f; x[i] = rnd.nextFloat() }
            if (x[i] > 1.05f) x[i] = -0.05f
            if (x[i] < -0.05f) x[i] = 1.05f
        }
    }

    fun draw(c: Canvas, w: Int, h: Int, tint: Int) {
        if (n == 0) return
        val W = w.toFloat(); val H = h.toFloat()
        when (type) {
            Fx.RAIN -> {
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                for (i in 0 until n) {
                    val len = H * (0.025f + 0.03f * sz[i])
                    p.strokeWidth = W * (0.0015f + 0.0015f * sz[i])
                    p.color = Color.argb((45 + 70 * sz[i]).toInt(), 210, 225, 255)
                    val px = x[i] * W; val py = y[i] * H
                    c.drawLine(px, py, px + len * 0.11f, py + len, p)
                }
            }
            Fx.SNOW -> {
                p.style = Paint.Style.FILL
                for (i in 0 until n) {
                    p.color = Color.argb((120 + 110 * sz[i]).toInt(), 255, 255, 255)
                    c.drawCircle(x[i] * W, y[i] * H, W * (0.003f + 0.005f * sz[i]), p)
                }
            }
            Fx.STARS -> {
                p.style = Paint.Style.FILL
                for (i in 0 until n) {
                    val tw = 0.5f + 0.5f * sin(t * (1.2f + 2f * sp[i]) + ph[i])
                    p.color = Color.argb((40 + 200 * tw * (0.4f + 0.6f * sz[i])).toInt(), 255, 255, 255)
                    // stars only in the upper 70%
                    c.drawCircle(x[i] * W, y[i] * H * 0.7f, W * (0.0012f + 0.0028f * sz[i]), p)
                }
            }
            Fx.FIREFLIES, Fx.EMBERS -> {
                p.style = Paint.Style.FILL
                val base = if (type == Fx.FIREFLIES) Color.rgb(210, 255, 120) else Color.rgb(255, 140, 50)
                for (i in 0 until n) {
                    val fl = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (2f + 3f * sp[i]) + ph[i]))
                    val r = W * (0.004f + 0.006f * sz[i])
                    val cx = x[i] * W
                    val cy = if (type == Fx.FIREFLIES) (0.45f + 0.55f * y[i]) * H else y[i] * H
                    glow.shader = RadialGradient(cx, cy, r * 4f,
                        Color.argb((110 * fl).toInt(), Color.red(base), Color.green(base), Color.blue(base)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    c.drawCircle(cx, cy, r * 4f, glow)
                    p.color = Color.argb((230 * fl).toInt(), 255, 250, 220)
                    c.drawCircle(cx, cy, r * 0.6f, p)
                }
            }
            Fx.BOKEH -> {
                for (i in 0 until n) {
                    val r = W * (0.04f + 0.08f * sz[i])
                    val a = (25 + 35 * (0.5f + 0.5f * sin(t * 0.7f + ph[i]))).toInt()
                    val cx = x[i] * W; val cy = y[i] * H
                    glow.shader = RadialGradient(cx, cy, r,
                        Color.argb(a, Color.red(tint), Color.green(tint), Color.blue(tint)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    c.drawCircle(cx, cy, r, glow)
                }
            }
            Fx.DUST -> {
                p.style = Paint.Style.FILL
                for (i in 0 until n) {
                    val a = (30 + 90 * (0.5f + 0.5f * sin(t * 0.9f + ph[i])) * sz[i]).toInt()
                    p.color = Color.argb(a, 255, 245, 230)
                    c.drawCircle(x[i] * W, y[i] * H, W * (0.0015f + 0.003f * sz[i]), p)
                }
            }
        }
    }
}

/**
 * Drives the "living" look: slow breathing zoom, tilt parallax and particles.
 * Shared by the editor preview and the live wallpaper so they match.
 */
class LivingScene {
    var field: ParticleField? = null
    private var lastMs = 0L
    private var t = 0f
    var tiltX = 0f   // -1..1, from the phone's tilt
    var tiltY = 0f

    fun setType(type: Int) {
        if (field?.type != type) field = if (type == Fx.OFF) null else ParticleField(type)
    }

    fun reset() { lastMs = 0L }

    /** Draws one living frame. intro: 0→1 during the wake-up glide (1 = settled). */
    fun draw(
        c: Canvas, w: Int, h: Int, r: DepthRenderer,
        bg: android.graphics.Bitmap?, fg: android.graphics.Bitmap?,
        cfg: ClockConfig, now: java.util.Calendar, is24: Boolean,
        nowMs: Long, intro: Float, clockAlpha: Float, tilt3d: Boolean
    ) {
        val dt = if (lastMs == 0L) 16L else nowMs - lastMs
        lastMs = nowMs
        t += dt / 1000f
        field?.step(dt)
        val breathe = sin(t * 2f * PI.toFloat() / 9f)       // 9-second slow cycle
        val introK = 1f - intro
        val bgScale = 1.035f + 0.012f * breathe + 0.10f * introK
        val fgScale = 1.015f + 0.005f * breathe + 0.04f * introK
        val tx = if (tilt3d) tiltX else 0f
        val ty = if (tilt3d) tiltY else 0f
        val f = field
        val tint = r.autoTint(bg)
        r.drawLiving(
            c, w, h, bg, fg, cfg, now, is24,
            bgScale, fgScale, 0.02f * introK,
            -tx * 0.025f * w, -ty * 0.02f * h,       // background moves more…
            -tx * 0.010f * w, -ty * 0.008f * h,      // …than the subject: depth
            clockAlpha * ((intro - 0.3f) / 0.7f).coerceIn(0f, 1f),
            if (f != null && !Fx.inFront(f.type)) { cv: Canvas -> f.draw(cv, w, h, tint) } else null,
            if (f != null && Fx.inFront(f.type)) { cv: Canvas -> f.draw(cv, w, h, tint) } else null
        )
    }
}
