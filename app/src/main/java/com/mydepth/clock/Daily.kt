package com.mydepth.clock

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Places the clock so the subject covers only the lower part of it (shared by editor + daily change). */
object AutoPlace {
    fun clockHeightFrac(cfg: ClockConfig, w: Int, h: Int): Float {
        val r = DepthRenderer()
        val tiny = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        r.draw(Canvas(tiny), w, h, null, null, cfg, Calendar.getInstance(), false)
        return (r.clockRect.height() / h).takeIf { it > 0.02f } ?: 0.28f
    }

    /** Returns the clock's vertical centre (fraction of screen height), or null if no subject. */
    fun yFrac(fg: Bitmap, viewW: Int, viewH: Int, clockH: Float): Float? {
        val sw = 90
        val sh = max(1, fg.height * sw / fg.width)
        val small = Bitmap.createScaledBitmap(fg, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        var top = -1
        for (y in 0 until sh) {
            var n = 0
            for (x in 0 until sw) if ((px[y * sw + x] ushr 24) > 128) n++
            if (n > sw * 0.04f) { top = y; break }
        }
        if (top < 0) return null
        val scale = max(viewW.toFloat() / fg.width, viewH.toFloat() / fg.height)
        val offY = (fg.height * scale - viewH) / 2f
        val topScreen = ((top.toFloat() / sh) * fg.height * scale - offY) / viewH
        // Hours stay fully visible; the subject covers only the lower part of the minutes.
        return (topScreen - clockH * 0.30f).coerceIn(0.11f + clockH / 2f, 0.62f)
    }
}

/** "Daily wallpaper": picks a new library wallpaper about once a day and applies it. */
object Daily {
    private const val JOB_ID = 7701
    private val main = Handler(Looper.getMainLooper())

    fun enabled(c: Context) = Store.prefs(c).getBoolean("daily_on", false)
    fun category(c: Context): String = Store.prefs(c).getString("daily_cat", "all") ?: "all"
    fun setCategory(c: Context, id: String) = Store.prefs(c).edit().putString("daily_cat", id).apply()

    fun setEnabled(c: Context, on: Boolean) {
        Store.prefs(c).edit().putBoolean("daily_on", on).apply()
        schedule(c)
    }

    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (!enabled(c)) { js.cancel(JOB_ID); return }
        if (js.getPendingJob(JOB_ID) != null) return
        val day = 24L * 60 * 60 * 1000
        val info = JobInfo.Builder(JOB_ID, ComponentName(c, DailyJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(day, 3L * 60 * 60 * 1000)
            .setPersisted(true)
            .build()
        js.schedule(info)
    }

    @Suppress("DEPRECATION")
    private fun screen(c: Context): Point {
        val d = c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val p = Point(); d.getRealSize(p)
        return Point(min(p.x, p.y), max(p.x, p.y))
    }

    /** Downloads, cuts out and applies a new wallpaper. done(ok, message) runs on the main thread. */
    fun changeNow(ctx: Context, done: (Boolean, String) -> Unit) {
        val c = ctx.applicationContext
        Fonts.init(c)
        Catalog.load(c) { list, _ ->
            val cat = category(c)
            val pool = list.orEmpty().filter { cat == "all" || it.id == cat }.flatMap { it.items }
            if (pool.isEmpty()) { done(false, "Couldn't load the wallpaper library"); return@load }
            val prefs = Store.prefs(c)
            val history = (prefs.getString("daily_hist", "") ?: "").split(",").filter { it.isNotEmpty() }
            val fresh = pool.filter { it.hdUrl !in history }.ifEmpty { pool }
            val pick = fresh[Random.nextInt(fresh.size)]
            val scr = screen(c)
            Images.loadHd(c, pick.hdUrl, min(max(scr.y, 1920), 2600)) { b ->
                if (b == null) { done(false, "Download failed"); return@loadHd }
                Segmenter.extract(b) { fg, _ ->
                    Thread {
                        try {
                            val cfg = Store.loadConfig(c)
                            if (fg != null) {
                                cfg.xFrac = 0.5f
                                val ch = AutoPlace.clockHeightFrac(cfg, scr.x, scr.y)
                                AutoPlace.yFrac(fg, scr.x, scr.y, ch)?.let { cfg.yFrac = it }
                            }
                            val mu = pick.motionUrl
                            if (mu != null) Motion.prepare(c, mu) else Motion.clear(c)
                            Fx.setCategory(c, Fx.categoryFromUrl(pick.hdUrl))
                            Store.saveConfig(c, cfg)
                            Store.saveImages(c, b, fg)
                            val newHist = (listOf(pick.hdUrl) + history).take(max(1, pool.size - 1)).joinToString(",")
                            prefs.edit().putString("daily_hist", newHist).putLong("daily_last", System.currentTimeMillis()).apply()
                            main.post { done(true, "New wallpaper applied") }
                        } catch (e: Throwable) {
                            main.post { done(false, "Couldn't apply: ${e.message}") }
                        }
                    }.start()
                }
            }
        }
    }
}

class DailyJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!Daily.enabled(this)) return false
        Daily.changeNow(this) { ok, _ -> jobFinished(params, !ok) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
