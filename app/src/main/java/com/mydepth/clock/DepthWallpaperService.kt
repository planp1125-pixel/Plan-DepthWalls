package com.mydepth.clock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.text.format.DateFormat
import android.view.SurfaceHolder
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/**
 * The live wallpaper.
 * - Clock behind the subject, updated every minute.
 * - Optional: clock only on the lock screen (fades out when you unlock).
 * - Wake animation when the screen turns on: glowing outline, depth motion, or a live motion clip.
 */
class DepthWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DepthEngine()

    inner class DepthEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val ctx: Context get() = this@DepthWallpaperService
        private val renderer = DepthRenderer()
        private val handler = Handler(Looper.getMainLooper())
        private val km by lazy { ctx.getSystemService(KeyguardManager::class.java) }
        private var bg: Bitmap? = null
        private var fg: Bitmap? = null
        private var outline: OutlineSet? = null
        private var cfg = ClockConfig()

        // clock fade (lock screen only mode)
        private var clockAlpha = 1f
        private var clockFrom = 1f
        private var clockTo = 1f
        private var clockFadeStart = 0L

        // wake animation
        private var wakeStart = 0L
        private var wakeMode = 0          // 1 outline, 2 depth, 3 live frames
        private var motionFrames = 0
        private var motionBmp: Bitmap? = null
        private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fSrc = Rect()
        private val fDst = RectF()

        private val tick = object : Runnable {
            override fun run() {
                drawFrame()
                val now = System.currentTimeMillis()
                handler.postDelayed(this, 60_000 - (now % 60_000) + 50)
            }
        }

        private val animFrame = object : Runnable {
            override fun run() {
                val busy = drawFrame()
                if (busy) handler.postDelayed(this, if (wakeMode == 3) 1000L / Motion.FPS else 16L)
            }
        }

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> { setClockTarget(animate = false); startWake() }
                    Intent.ACTION_SCREEN_OFF -> { stopWake(); setClockTarget(animate = false); drawFrame() }
                    Intent.ACTION_USER_PRESENT -> setClockTarget(animate = true)
                    else -> drawFrame()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            Fonts.init(ctx)
            cfg = Store.loadConfig(ctx)
            Store.prefs(ctx).registerOnSharedPreferenceChangeListener(this)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else ctx.registerReceiver(receiver, filter)
            motionFrames = Motion.count(ctx)
            setClockTarget(animate = false)
            loadImages()
        }

        override fun onDestroy() {
            handler.removeCallbacksAndMessages(null)
            Store.prefs(ctx).unregisterOnSharedPreferenceChangeListener(this)
            try { ctx.unregisterReceiver(receiver) } catch (e: Exception) {}
            super.onDestroy()
        }

        private fun loadImages() {
            Thread {
                val (b, f) = Store.loadImages(ctx)
                val o = try { OutlineMaker.make(b, f) } catch (e: Throwable) { null }
                handler.post { bg = b; fg = f; outline = o; drawFrame() }
            }.start()
        }

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            when (key) {
                Store.KEY_IMAGES -> loadImages()
                Motion.KEY -> { motionFrames = Motion.count(ctx); motionBmp = null }
                "clock_lock_only" -> { setClockTarget(animate = true) }
                else -> { cfg = Store.loadConfig(ctx); drawFrame() }
            }
        }

        private fun locked(): Boolean = try { km.isKeyguardLocked } catch (e: Exception) { true }

        private fun setClockTarget(animate: Boolean) {
            val target = if (!ClockPrefs.lockOnly(ctx) || locked()) 1f else 0f
            if (!animate || isPreview) {
                clockAlpha = target; clockFrom = target; clockTo = target; clockFadeStart = 0L
                drawFrame(); return
            }
            if (target == clockTo && clockFadeStart == 0L && clockAlpha == target) return
            clockFrom = clockAlpha; clockTo = target; clockFadeStart = SystemClock.uptimeMillis()
            handler.removeCallbacks(animFrame); animFrame.run()
        }

        private fun startWake() {
            if (isPreview) return
            val style = AodPrefs.wakeStyle(ctx)
            wakeMode = when {
                style == 3 && motionFrames > 0 -> 3
                style == 3 || style == 2 -> 2
                style == 1 && outline != null -> 1
                else -> 0
            }
            if (wakeMode == 0 || bg == null) { wakeStart = 0L; drawFrame(); return }
            wakeStart = SystemClock.uptimeMillis()
            handler.removeCallbacks(animFrame)
            animFrame.run()
        }

        private fun stopWake() {
            wakeStart = 0L
            handler.removeCallbacks(animFrame)
            motionBmp = null
        }

        override fun onVisibilityChanged(visible: Boolean) {
            handler.removeCallbacks(tick)
            if (visible) { setClockTarget(animate = false); tick.run() }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            handler.removeCallbacksAndMessages(null)
            super.onSurfaceDestroyed(holder)
        }

        private fun ease(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

        /** Draws one frame. Returns true while an animation is still running. */
        private fun drawFrame(): Boolean {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            var busy = false
            try {
                canvas = holder.lockCanvas() ?: return false
                val w = canvas.width; val h = canvas.height
                val now = Calendar.getInstance()
                val is24 = DateFormat.is24HourFormat(ctx)
                val t0 = SystemClock.uptimeMillis()

                // clock fade in/out
                if (clockFadeStart > 0L) {
                    val p = ((t0 - clockFadeStart) / 400f).coerceIn(0f, 1f)
                    clockAlpha = clockFrom + (clockTo - clockFrom) * ease(p)
                    if (p >= 1f) clockFadeStart = 0L else busy = true
                }

                if (wakeStart > 0L) {
                    val el = t0 - wakeStart
                    when (wakeMode) {
                        1 -> { // glowing outline -> photo
                            val t = ease((el / 800f).coerceIn(0f, 1f))
                            renderer.drawTransition(canvas, w, h, bg, fg, outline, cfg, now, is24, 0, 1f - t, t, 1f + 0.05f * (1f - t), 0f, 0f)
                            if (el < 800) busy = true else wakeStart = 0L
                        }
                        2 -> { // depth motion: background and subject settle at different speeds
                            val t = ease((el / 1300f).coerceIn(0f, 1f))
                            renderer.drawLayered(canvas, w, h, bg, fg, cfg, now, is24,
                                1f + 0.12f * (1f - t), 1f + 0.05f * (1f - t), 0.02f * (1f - t),
                                clockAlpha * ((t - 0.35f) / 0.65f).coerceIn(0f, 1f))
                            if (el < 1300) busy = true else wakeStart = 0L
                        }
                        3 -> { // live motion frames, then cross-fade into the still wallpaper
                            val playMs = motionFrames * 1000L / Motion.FPS
                            if (el < playMs) {
                                val i = min((el * Motion.FPS / 1000).toInt(), motionFrames - 1)
                                val b = Motion.decode(ctx, i, motionBmp)
                                if (b != null) {
                                    motionBmp = b
                                    val scale = max(w.toFloat() / b.width, h.toFloat() / b.height)
                                    val vw = (w / scale).toInt(); val vh = (h / scale).toInt()
                                    fSrc.set((b.width - vw) / 2, (b.height - vh) / 2, (b.width + vw) / 2, (b.height + vh) / 2)
                                    fDst.set(0f, 0f, w.toFloat(), h.toFloat())
                                    framePaint.colorFilter = Filters.filter(cfg.filterIndex)
                                    canvas.drawBitmap(b, fSrc, fDst, framePaint)
                                } else renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, 0f)
                                busy = true
                            } else {
                                val t = ease(((el - playMs) / 500f).coerceIn(0f, 1f))
                                motionBmp?.let { b ->
                                    framePaint.colorFilter = Filters.filter(cfg.filterIndex)
                                    canvas.drawBitmap(b, fSrc, fDst, framePaint)
                                }
                                val l = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (t * 255).toInt())
                                renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, clockAlpha)
                                canvas.restoreToCount(l)
                                if (t < 1f) busy = true else { wakeStart = 0L; motionBmp = null }
                            }
                        }
                        else -> { wakeStart = 0L; renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, clockAlpha) }
                    }
                } else {
                    renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, clockAlpha)
                }
            } catch (e: Exception) {
            } finally {
                if (canvas != null) try { holder.unlockCanvasAndPost(canvas) } catch (e: Exception) {}
            }
            return busy
        }
    }
}
