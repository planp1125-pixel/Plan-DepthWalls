package com.mydepth.clock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.text.format.DateFormat
import android.view.SurfaceHolder
import java.util.Calendar

/** The live wallpaper: redraws the clock behind the subject every minute. */
class DepthWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DepthEngine()

    inner class DepthEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val renderer = DepthRenderer()
        private val handler = Handler(Looper.getMainLooper())
        private var bg: Bitmap? = null
        private var fg: Bitmap? = null
        private var cfg = ClockConfig()
        private var isShown = false
        private var outline: OutlineSet? = null
        private var wakeStart = 0L
        private val wakeDuration = 800L

        private val wakeFrame = object : Runnable {
            override fun run() {
                drawFrame()
                if (SystemClock.uptimeMillis() - wakeStart < wakeDuration) handler.postDelayed(this, 16)
                else { wakeStart = 0L; drawFrame() }
            }
        }

        private val tick = object : Runnable {
            override fun run() {
                drawFrame()
                val now = System.currentTimeMillis()
                handler.postDelayed(this, 60_000 - (now % 60_000) + 50)
            }
        }

        private val timeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_ON) startWakeAnimation() else drawFrame()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            Fonts.init(this@DepthWallpaperService)
            cfg = Store.loadConfig(this@DepthWallpaperService)
            Store.prefs(this@DepthWallpaperService).registerOnSharedPreferenceChangeListener(this)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(timeReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(timeReceiver, filter)
            }
            loadImages()
        }

        override fun onDestroy() {
            handler.removeCallbacks(tick)
            handler.removeCallbacks(wakeFrame)
            Store.prefs(this@DepthWallpaperService).unregisterOnSharedPreferenceChangeListener(this)
            try { unregisterReceiver(timeReceiver) } catch (e: Exception) {}
            super.onDestroy()
        }

        private fun loadImages() {
            Thread {
                val (b, f) = Store.loadImages(this@DepthWallpaperService)
                val o = try { OutlineMaker.make(b, f) } catch (e: Throwable) { null }
                handler.post { bg = b; fg = f; outline = o; drawFrame() }
            }.start()
        }

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            if (key == Store.KEY_IMAGES) loadImages()
            else { cfg = Store.loadConfig(this@DepthWallpaperService); drawFrame() }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            isShown = visible
            handler.removeCallbacks(tick)
            if (visible) tick.run()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            isShown = false
            handler.removeCallbacks(tick)
            super.onSurfaceDestroyed(holder)
        }

        /** Screen just turned on: glowing outline smoothly turns into the full photo (like iOS waking from Always-On). */
        private fun startWakeAnimation() {
            if (isPreview || !AodPrefs.wakeAnim(this@DepthWallpaperService) || outline == null) return
            wakeStart = SystemClock.uptimeMillis()
            handler.removeCallbacks(wakeFrame)
            wakeFrame.run()
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val now = Calendar.getInstance()
                    val is24 = DateFormat.is24HourFormat(this@DepthWallpaperService)
                    if (wakeStart > 0L) {
                        val raw = ((SystemClock.uptimeMillis() - wakeStart).toFloat() / wakeDuration).coerceIn(0f, 1f)
                        val t = 1f - (1f - raw) * (1f - raw) * (1f - raw) // ease-out
                        renderer.drawTransition(
                            canvas, canvas.width, canvas.height, bg, fg, outline, cfg, now, is24,
                            0, 1f - t, t, 1f + 0.05f * (1f - t), 0f, 0f
                        )
                    } else {
                        renderer.draw(canvas, canvas.width, canvas.height, bg, fg, cfg, now, is24)
                    }
                }
            } catch (e: Exception) {
            } finally {
                if (canvas != null) try { holder.unlockCanvasAndPost(canvas) } catch (e: Exception) {}
            }
        }
    }
}
