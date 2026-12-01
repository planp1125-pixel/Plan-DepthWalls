package com.mydepth.clock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * "Live motion": a short AI clip of the wallpaper (wheels spinning, rain falling…).
 * The clip is turned into ~2.5 s of frames once, then played on the lock screen when the
 * screen turns on, before it settles into the still depth wallpaper.
 */
object Motion {
    const val FPS = 15
    const val KEY = "motion_version"

    fun dir(c: Context) = File(c.filesDir, "motion").apply { mkdirs() }
    fun count(c: Context) = Store.prefs(c).getInt("motion_frames", 0)
    fun frame(c: Context, i: Int) = File(dir(c), String.format("f%03d.jpg", i))

    fun clear(c: Context) {
        dir(c).listFiles()?.forEach { it.delete() }
        Store.prefs(c).edit().putInt("motion_frames", 0).putLong(KEY, System.currentTimeMillis()).apply()
    }

    /** Blocking: call off the main thread. Returns true when frames are ready. */
    fun prepare(c: Context, url: String): Boolean {
        return try {
            val clip = File(c.cacheDir, "motion_clip.mp4")
            Http.download(url, clip)
            val r = MediaMetadataRetriever()
            r.setDataSource(clip.absolutePath)
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
            val n = min((min(durMs, 3000L) * FPS / 1000).toInt(), 45)
            val tmp = File(c.filesDir, "motion_tmp").apply { deleteRecursively(); mkdirs() }
            var made = 0
            for (i in 0 until n) {
                val us = i * 1_000_000L / FPS
                val b: Bitmap? = if (Build.VERSION.SDK_INT >= 27)
                    r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 720, 1280)
                else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                if (b == null) break
                FileOutputStream(File(tmp, String.format("f%03d.jpg", i))).use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                made++
            }
            r.release()
            clip.delete()
            if (made < 8) { tmp.deleteRecursively(); clear(c); return false }
            dir(c).listFiles()?.forEach { it.delete() }
            tmp.listFiles()?.forEach { it.renameTo(File(dir(c), it.name)) }
            tmp.deleteRecursively()
            Store.prefs(c).edit().putInt("motion_frames", made).putLong(KEY, System.currentTimeMillis()).apply()
            true
        } catch (e: Throwable) {
            clear(c)
            false
        }
    }

    /** Decodes one frame, reusing [reuse] when possible to avoid memory churn. */
    fun decode(c: Context, i: Int, reuse: Bitmap?): Bitmap? {
        val f = frame(c, i)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (reuse != null && reuse.isMutable) inBitmap = reuse
        }
        return try { BitmapFactory.decodeFile(f.absolutePath, o) }
        catch (e: IllegalArgumentException) { BitmapFactory.decodeFile(f.absolutePath) }
    }
}

object ClockPrefs {
    /** true = clock only on the lock screen; the home screen shows just the wallpaper. */
    fun lockOnly(c: Context) = Store.prefs(c).getBoolean("clock_lock_only", true)
    fun setLockOnly(c: Context, v: Boolean) = Store.prefs(c).edit().putBoolean("clock_lock_only", v).apply()
}
