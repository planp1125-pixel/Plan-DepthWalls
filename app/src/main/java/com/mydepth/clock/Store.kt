package com.mydepth.clock

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

/** All user choices for the clock. Positions/sizes are fractions so they work on any screen size. */
data class ClockConfig(
    var fontIndex: Int = 4,
    var sizeFrac: Float = 0.30f,   // clock text size as a fraction of screen width
    var yFrac: Float = 0.22f,      // vertical centre of the clock as a fraction of screen height
    var colorIndex: Int = 1,
    var styleIndex: Int = 0,
    var filterIndex: Int = 0,
    var depthOn: Boolean = true,
    var showDate: Boolean = true,
)

object Store {
    const val KEY_IMAGES = "img_version"
    private const val NAME = "depth_prefs"

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun loadConfig(c: Context): ClockConfig {
        val p = prefs(c)
        return ClockConfig(
            fontIndex = p.getInt("font", 4),
            sizeFrac = p.getFloat("size", 0.30f),
            yFrac = p.getFloat("y", 0.22f),
            colorIndex = p.getInt("color", 1),
            styleIndex = p.getInt("style", 0),
            filterIndex = p.getInt("filter", 0),
            depthOn = p.getBoolean("depth", true),
            showDate = p.getBoolean("date", true),
        )
    }

    fun saveConfig(c: Context, cfg: ClockConfig) {
        prefs(c).edit()
            .putInt("font", cfg.fontIndex)
            .putFloat("size", cfg.sizeFrac)
            .putFloat("y", cfg.yFrac)
            .putInt("color", cfg.colorIndex)
            .putInt("style", cfg.styleIndex)
            .putInt("filter", cfg.filterIndex)
            .putBoolean("depth", cfg.depthOn)
            .putBoolean("date", cfg.showDate)
            .apply()
    }

    fun hasImages(c: Context): Boolean = bgFile(c).exists()

    private fun bgFile(c: Context) = File(c.filesDir, "bg.jpg")
    private fun fgFile(c: Context) = File(c.filesDir, "fg.png")

    /** Saves the background and (optional) cut-out subject, then tells the wallpaper to reload. Call off the main thread. */
    fun saveImages(c: Context, bg: Bitmap, fg: Bitmap?) {
        writeAtomic(bgFile(c)) { bg.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (fg != null) {
            writeAtomic(fgFile(c)) { fg.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            fgFile(c).delete()
        }
        prefs(c).edit().putLong(KEY_IMAGES, System.currentTimeMillis()).apply()
    }

    /** Call off the main thread. */
    fun loadImages(c: Context): Pair<Bitmap?, Bitmap?> {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bg = bgFile(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath, opts) }
        val fg = fgFile(c).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath, opts) }
        return Pair(bg, fg)
    }

    private fun writeAtomic(target: File, block: (FileOutputStream) -> Unit) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { block(it) }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
