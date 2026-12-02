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
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
 * Lock screen: the wallpaper is alive (rain, stars, 3D tilt, slow depth drift) with the clock behind the subject.
 * Unlock: motion stops, the clock fades out (lock-screen-only mode) and the home screen shows a still wallpaper.
 */
class DepthWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DepthEngine()

    inner class DepthEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener, SensorEventListener {
        private val ctx: Context get() = this@DepthWallpaperService
        private val renderer = DepthRenderer()
        private val handler = Handler(Looper.getMainLooper())
        private val km by lazy { ctx.getSystemService(KeyguardManager::class.java) }
        private val sm by lazy { ctx.getSystemService(SensorManager::class.java) }
        private var bg: Bitmap? = null
        private var fg: Bitmap? = null
        private var outline: OutlineSet? = null
        private var cfg = ClockConfig()
        private val scene = LivingScene()

        private var clockAlpha = 1f
        private var clockFrom = 1f
        private var clockTo = 1f
        private var clockFadeStart = 0L

        private var wakeStart = 0L
        private var wakeMode = 0            // 0 none, 1 outline, 2 depth glide, 3 live frames
        private var livingUntil = 0L        // lock-screen motion runs until this time
        private var settleStart = 0L        // unlock: fade from motion to still
        private var motionFrames = 0
        private var motionBmp: Bitmap? = null
        private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fSrc = Rect()
        private val fDst = RectF()

        private var sensorOn = false
        private var ax0 = Float.NaN
        private var ay0 = Float.NaN

        private val LIVING_MS = 30_000L     // motion stops after 30 s on the lock screen to save battery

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
                if (busy) handler.postDelayed(this, if (wakeMode == 3 && inFrames()) 1000L / Motion.FPS else 33L)
                else stopSensor()
            }
        }

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> { setClockTarget(false); if (locked()) startLiving() else drawFrame() }
                    Intent.ACTION_SCREEN_OFF -> { stopAll(); setClockTarget(false) }
                    Intent.ACTION_USER_PRESENT -> unlocked()
                    else -> if (livingUntil == 0L) drawFrame()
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
            setClockTarget(false)
            loadImages()
        }

        override fun onDestroy() {
            handler.removeCallbacksAndMessages(null)
            stopSensor()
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
                "clock_lock_only" -> setClockTarget(true)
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
            clockFrom = clockAlpha; clockTo = target; clockFadeStart = SystemClock.uptimeMillis()
            kick()
        }

        private fun kick() { handler.removeCallbacks(animFrame); animFrame.run() }

        private fun effectOn(): Boolean = Fx.resolve(ctx, cfg) != Fx.OFF || cfg.tilt3d

        private fun startLiving() {
            if (isPreview || bg == null) { drawFrame(); return }
            val style = AodPrefs.wakeStyle(ctx)
            wakeMode = when {
                style == 3 && motionFrames > 0 -> 3
                style == 1 && outline != null -> 1
                style == 0 -> 0
                else -> 2
            }
            scene.setType(Fx.resolve(ctx, cfg))
            scene.reset()
            wakeStart = SystemClock.uptimeMillis()
            livingUntil = if (effectOn() || wakeMode != 0) wakeStart + (if (effectOn()) LIVING_MS else 1500L) else 0L
            settleStart = 0L
            if (cfg.tilt3d) startSensor()
            kick()
        }

        private fun unlocked() {
            if (livingUntil > 0L) {
                livingUntil = 0L
                wakeStart = 0L
                settleStart = SystemClock.uptimeMillis()
            }
            stopSensor()
            setClockTarget(true)
            kick()
        }

        private fun stopAll() {
            handler.removeCallbacks(animFrame)
            livingUntil = 0L; wakeStart = 0L; settleStart = 0L
            motionBmp = null
            stopSensor()
        }

        // ---------------- tilt sensor (only while the lock screen is alive) ----------------
        private fun startSensor() {
            if (sensorOn) return
            val s = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            ax0 = Float.NaN; ay0 = Float.NaN
            sensorOn = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        }

        private fun stopSensor() {
            if (!sensorOn) return
            try { sm?.unregisterListener(this) } catch (e: Exception) {}
            sensorOn = false
            scene.tiltX = 0f; scene.tiltY = 0f
        }

        override fun onSensorChanged(e: SensorEvent) {
            val ax = e.values[0]; val ay = e.values[1]
            if (ax0.isNaN()) { ax0 = ax; ay0 = ay }
            val tx = ((ax - ax0) / 3.5f).coerceIn(-1f, 1f)
            val ty = ((ay - ay0) / 3.5f).coerceIn(-1f, 1f)
            scene.tiltX += (tx - scene.tiltX) * 0.15f
            scene.tiltY += (ty - scene.tiltY) * 0.15f
        }

        override fun onAccuracyChanged(s: Sensor?, a: Int) {}

        override fun onVisibilityChanged(visible: Boolean) {
            handler.removeCallbacks(tick)
            if (visible) {
                setClockTarget(false)
                tick.run()
                if (livingUntil > SystemClock.uptimeMillis() || settleStart > 0L) kick()
            } else {
                handler.removeCallbacks(animFrame)
                stopSensor()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            handler.removeCallbacksAndMessages(null)
            stopSensor()
            super.onSurfaceDestroyed(holder)
        }

        private fun ease(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

        private fun inFrames(): Boolean =
            wakeStart > 0L && SystemClock.uptimeMillis() - wakeStart < motionFrames * 1000L / Motion.FPS

        private fun drawFrameImage(canvas: Canvas, b: Bitmap, w: Int, h: Int) {
            val scale = max(w.toFloat() / b.width, h.toFloat() / b.height)
            val vw = (w / scale).toInt(); val vh = (h / scale).toInt()
            fSrc.set((b.width - vw) / 2, (b.height - vh) / 2, (b.width + vw) / 2, (b.height + vh) / 2)
            fDst.set(0f, 0f, w.toFloat(), h.toFloat())
            framePaint.colorFilter = Filters.filter(cfg.filterIndex)
            canvas.drawBitmap(b, fSrc, fDst, framePaint)
        }

        /** Draws one frame. Returns true while something is still moving. */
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

                if (clockFadeStart > 0L) {
                    val p = ((t0 - clockFadeStart) / 450f).coerceIn(0f, 1f)
                    clockAlpha = clockFrom + (clockTo - clockFrom) * ease(p)
                    if (p >= 1f) clockFadeStart = 0L else busy = true
                }

                val living = livingUntil > t0
                when {
                    settleStart > 0L -> {
                        // unlocked: motion fades into the still wallpaper
                        val p = ease(((t0 - settleStart) / 500f).coerceIn(0f, 1f))
                        scene.draw(canvas, w, h, renderer, bg, fg, cfg, now, is24, t0, 1f, clockAlpha, cfg.tilt3d)
                        val l = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (p * 255).toInt())
                        renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, clockAlpha)
                        canvas.restoreToCount(l)
                        if (p < 1f) busy = true else settleStart = 0L
                    }
                    living -> {
                        busy = true
                        val el = t0 - wakeStart
                        val playMs = motionFrames * 1000L / Motion.FPS
                        when {
                            wakeMode == 3 && el < playMs -> {
                                val i = min((el * Motion.FPS / 1000).toInt(), motionFrames - 1)
                                val b = Motion.decode(ctx, i, motionBmp)
                                if (b != null) { motionBmp = b; drawFrameImage(canvas, b, w, h) }
                                else renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, 0f)
                            }
                            wakeMode == 3 && el < playMs + 500 -> {
                                motionBmp?.let { drawFrameImage(canvas, it, w, h) }
                                val p = ease(((el - playMs) / 500f).coerceIn(0f, 1f))
                                val l = canvas.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (p * 255).toInt())
                                scene.draw(canvas, w, h, renderer, bg, fg, cfg, now, is24, t0, 1f, clockAlpha, cfg.tilt3d)
                                canvas.restoreToCount(l)
                            }
                            wakeMode == 1 && el < 800 -> {
                                val t = ease((el / 800f).coerceIn(0f, 1f))
                                renderer.drawTransition(canvas, w, h, bg, fg, outline, cfg, now, is24, 0, 1f - t, t, 1f + 0.05f * (1f - t), 0f, 0f)
                            }
                            else -> {
                                motionBmp = null
                                val intro = if (wakeMode == 2) ease((el / 1300f).coerceIn(0f, 1f)) else 1f
                                if (effectOn()) {
                                    scene.draw(canvas, w, h, renderer, bg, fg, cfg, now, is24, t0, intro, clockAlpha, cfg.tilt3d)
                                } else {
                                    renderer.drawLayered(canvas, w, h, bg, fg, cfg, now, is24,
                                        1f + 0.12f * (1f - intro), 1f + 0.05f * (1f - intro), 0.02f * (1f - intro),
                                        clockAlpha * ((intro - 0.35f) / 0.65f).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                    else -> {
                        if (livingUntil != 0L) {
                            // 30 s are up: settle gently into the still wallpaper
                            livingUntil = 0L; stopSensor(); settleStart = t0; busy = true
                            scene.draw(canvas, w, h, renderer, bg, fg, cfg, now, is24, t0, 1f, clockAlpha, cfg.tilt3d)
                        } else renderer.draw(canvas, w, h, bg, fg, cfg, now, is24, clockAlpha)
                    }
                }
            } catch (e: Exception) {
            } finally {
                if (canvas != null) try { holder.unlockCanvasAndPost(canvas) } catch (e: Exception) {}
            }
            return busy
        }
    }
}
