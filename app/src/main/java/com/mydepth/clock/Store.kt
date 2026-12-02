package com.mydepth.clock

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

/** All user choices for the clock. Positions/sizes are fractions so they work on any screen size. */
data class ClockConfig(
    var fontIndex: Int = 0,
    var sizeFrac: Float = 0.40f,   // clock text size as a fraction of screen width
    var yFrac: Float = 0.30f,      // vertical centre of the clock as a fraction of screen height
    var xFrac: Float = 0.5f,       // horizontal centre of the clock as a fraction of screen width
    var layout: Int = ClockLayouts.STACKED,
    var color2Index: Int = -1,     // minutes colour, -1 = same as hours
    var colorIndex: Int = 0,
    var styleIndex: Int = 0,
    var filterIndex: Int = 0,
    var depthOn: Boolean = true,
    var showDate: Boolean = true,
    var fxType: Int = -1,          // lock-screen motion effect, -1 = auto by category
    var tilt3d: Boolean = true,    // tilt the phone: background and subject move differently
)

object Store {
    const val KEY_IMAGES = "img_version"
    private const val NAME = "depth_prefs"

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun loadConfig(c: Context): ClockConfig {
        val p = prefs(c)
        return ClockConfig(
            fontIndex = p.getInt("font2", 0),
            sizeFrac = p.getFloat("size2", 0.40f),
            yFrac = p.getFloat("y2", 0.30f),
            xFrac = p.getFloat("x2", 0.5f),
            layout = p.getInt("layout", ClockLayouts.STACKED),
            color2Index = p.getInt("color2", -1),
            colorIndex = p.getInt("color", 0),
            styleIndex = p.getInt("style", 0),
            filterIndex = p.getInt("filter", 0),
            depthOn = p.getBoolean("depth", true),
            showDate = p.getBoolean("date", true),
            fxType = p.getInt("fx", -1),
            tilt3d = p.getBoolean("tilt", true),
        )
    }

    fun saveConfig(c: Context, cfg: ClockConfig) {
        prefs(c).edit()
            .putInt("font2", cfg.fontIndex)
            .putFloat("size2", cfg.sizeFrac)
            .putFloat("y2", cfg.yFrac)
            .putFloat("x2", cfg.xFrac)
            .putInt("layout", cfg.layout)
            .putInt("color2", cfg.color2Index)
            .putInt("color", cfg.colorIndex)
            .putInt("style", cfg.styleIndex)
            .putInt("filter", cfg.filterIndex)
            .putBoolean("depth", cfg.depthOn)
            .putBoolean("date", cfg.showDate)
            .putInt("fx", cfg.fxType)
            .putBoolean("tilt", cfg.tilt3d)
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
