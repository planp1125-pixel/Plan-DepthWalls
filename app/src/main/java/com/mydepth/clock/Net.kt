package com.mydepth.clock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class Wall(val id: String, val hdUrl: String, val thumbUrl: String, val motionUrl: String? = null)
data class Category(val id: String, val name: String, val items: List<Wall>)

/** The wallpaper library lives in the GitHub repo, so new wallpapers appear without an app update. */
object Catalog {
    const val BASE = "https://raw.githubusercontent.com/planp1125-pixel/Plan-DepthWalls/main/wallpapers/"
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    @Volatile var cached: List<Category>? = null

    fun load(ctx: Context, callback: (List<Category>?, fromNetwork: Boolean) -> Unit) {
        val file = File(ctx.filesDir, "catalog.json")
        io.execute {
            val net = try {
                val text = Http.getText(BASE + "catalog.json?t=" + System.currentTimeMillis() / 60000)
                val parsed = parse(text)
                file.writeText(text)
                parsed
            } catch (e: Exception) { null }
            val result = net ?: try { if (file.exists()) parse(file.readText()) else null } catch (e: Exception) { null }
            if (result != null) cached = result
            main.post { callback(result, net != null) }
        }
    }

    private fun parse(text: String): List<Category> {
        val root = JSONObject(text)
        val cats = root.getJSONArray("categories")
        val out = ArrayList<Category>()
        for (i in 0 until cats.length()) {
            val c = cats.getJSONObject(i)
            val items = c.getJSONArray("items")
            val walls = ArrayList<Wall>()
            for (j in 0 until items.length()) {
                val it = items.getJSONObject(j)
                val m = it.optString("motion", "")
                walls.add(Wall(it.getString("id"), BASE + it.getString("hd"), BASE + it.getString("thumb"), if (m.isNotEmpty()) BASE + m else null))
            }
            if (walls.isNotEmpty()) out.add(Category(c.getString("id"), c.getString("name"), walls))
        }
        return out
    }
}

object Http {
    fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "DepthClock/1.2")
        return conn
    }

    fun getText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    fun download(url: String, target: File) {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            val tmp = File(target.parentFile, target.name + ".part")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(target)
        } finally { c.disconnect() }
    }
}

/** Small image loader: memory + disk cache, loads thumbnails off the main thread. */
object Images {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    private val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun cacheFile(ctx: Context, url: String): File {
        val dir = File(ctx.cacheDir, "img").apply { mkdirs() }
        return File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length + ".jpg")
    }

    fun load(ctx: Context, url: String, view: ImageView, targetW: Int) {
        view.tag = url
        mem.get(url)?.let { view.setImageBitmap(it); return }
        view.setImageDrawable(null)
        val app = ctx.applicationContext
        pool.execute {
            val bmp = try {
                val f = cacheFile(app, url)
                if (!f.exists()) Http.download(url, f)
                decode(f, targetW)
            } catch (e: Exception) { null }
            if (bmp != null) {
                mem.put(url, bmp)
                main.post { if (view.tag == url) view.setImageBitmap(bmp) }
            }
        }
    }

    /** Downloads (or reuses) a full-size wallpaper. Callback on main thread. */
    fun loadHd(ctx: Context, url: String, maxSide: Int, callback: (Bitmap?) -> Unit) {
        val app = ctx.applicationContext
        pool.execute {
            val bmp = try {
                val f = cacheFile(app, url)
                if (!f.exists()) Http.download(url, f)
                val o = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = true
                }
                val b = BitmapFactory.decodeFile(f.absolutePath, o)
                if (b != null && maxOf(b.width, b.height) > maxSide) {
                    val s = maxSide.toFloat() / maxOf(b.width, b.height)
                    Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true)
                } else b
            } catch (e: Exception) { null }
            main.post { callback(bmp) }
        }
    }

    private fun decode(f: File, targetW: Int): Bitmap? {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, b)
        var sample = 1
        while (b.outWidth / (sample * 2) >= targetW) sample *= 2
        return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
