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

        private val tick = object : Runnable {
            override fun run() {
                drawFrame()
                val now = System.currentTimeMillis()
                handler.postDelayed(this, 60_000 - (now % 60_000) + 50)
            }
        }

        private val timeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { drawFrame() }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            cfg = Store.loadConfig(this@DepthWallpaperService)
            Store.prefs(this@DepthWallpaperService).registerOnSharedPreferenceChangeListener(this)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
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
            Store.prefs(this@DepthWallpaperService).unregisterOnSharedPreferenceChangeListener(this)
            try { unregisterReceiver(timeReceiver) } catch (e: Exception) {}
            super.onDestroy()
        }

        private fun loadImages() {
            Thread {
                val (b, f) = Store.loadImages(this@DepthWallpaperService)
                handler.post { bg = b; fg = f; drawFrame() }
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

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    renderer.draw(
                        canvas, canvas.width, canvas.height, bg, fg, cfg,
                        Calendar.getInstance(), DateFormat.is24HourFormat(this@DepthWallpaperService)
                    )
                }
            } catch (e: Exception) {
            } finally {
                if (canvas != null) try { holder.unlockCanvasAndPost(canvas) } catch (e: Exception) {}
            }
        }
    }
}
