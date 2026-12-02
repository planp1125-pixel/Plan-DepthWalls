package com.mydepth.clock

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/** Full-screen editor: what you see is exactly what the lock screen will look like. */
class EditorActivity : Activity() {

    private lateinit var preview: DepthPreviewView
    private lateinit var loading: LinearLayout
    private lateinit var loadingText: TextView
    private lateinit var panel: LinearLayout
    private lateinit var depthLabel: TextView
    private var cfg = ClockConfig()
    private var bg: Bitmap? = null
    private var fg: Bitmap? = null
    private var openTool = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        Ui.edgeToEdge(this)
        cfg = Store.loadConfig(this).copy()

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = DepthPreviewView(this).apply {
            cfg = this@EditorActivity.cfg
            onChange = { syncPanel() }
        }
        root.addView(preview, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // top bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), Ui.statusBarHeight(this@EditorActivity) + dp(8), dp(16), dp(8))
        }
        val back = FrameLayout(this).apply {
            background = Ui.ripple(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(150, 0, 0, 0)) })
            setOnClickListener { finish() }
        }
        back.addView(Ui.icon(this, R.drawable.ic_back, 22), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        top.addView(back, LinearLayout.LayoutParams(dp(46), dp(46)))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val apply = Ui.text(this, "Apply", 16f, Color.BLACK, Ui.bold).apply {
            gravity = Gravity.CENTER
            background = Ui.ripple(Ui.round(Ui.ACCENT, dp(24).toFloat()))
            setPadding(dp(26), dp(11), dp(26), dp(11))
            setOnClickListener { applyWallpaper() }
        }
        top.addView(apply)
        root.addView(top, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))

        // bottom: panel + toolbar
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(30), 0, Ui.navBarHeight(this@EditorActivity) + dp(10))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, Color.argb(210, 0, 0, 0)))
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(Color.argb(235, 18, 18, 22), dp(22).toFloat())
            setPadding(dp(14), dp(14), dp(14), dp(14))
            visibility = View.GONE
        }
        bottom.addView(panel, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(12), 0, dp(12), dp(12)) })

        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), 0, dp(6), 0) }
        val depthBtn = Ui.toolButton(this, R.drawable.ic_layers, "Behind") { toggleDepth() }
        depthLabel = depthBtn.getChildAt(1) as TextView
        tools.addView(depthBtn)
        tools.addView(Ui.toolButton(this, R.drawable.ic_auto, "Auto") { autoPlace(true) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_clock, "Clock") { openPanel(2) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_text, "Font") { openPanel(3) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_drop, "Color") { openPanel(4) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_star, "Style") { openPanel(5) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_motion, "Motion") { openPanel(8) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_effects, "Effects") { openPanel(6) })
        tools.addView(Ui.toolButton(this, R.drawable.ic_size, "Size") { openPanel(7) })
        bottom.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tools) })
        root.addView(bottom, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))

        // loading overlay
        loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.round(Color.argb(220, 18, 18, 22), dp(20).toFloat())
            setPadding(dp(28), dp(22), dp(28), dp(22))
        }
        loading.addView(ProgressBar(this), LinearLayout.LayoutParams(dp(36), dp(36)))
        loadingText = Ui.text(this, "Loading…", 14f, Ui.TEXT).apply { setPadding(0, dp(12), 0, 0); gravity = Gravity.CENTER }
        loading.addView(loadingText)
        root.addView(loading, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))

        setContentView(root)
        preview.fxCategory = when {
            intent.getStringExtra("url") != null -> Fx.categoryFromUrl(intent.getStringExtra("url"))
            intent.getBooleanExtra("current", false) -> Fx.category(this)
            else -> null
        }
        syncDepthLabel()
        loadSource()
    }

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun setLoading(text: String?) {
        if (text == null) loading.visibility = View.GONE
        else { loadingText.text = text; loading.visibility = View.VISIBLE }
    }

    private fun maxSide(): Int {
        val s = Ui.screenSize(this)
        return min(max(s.y, 1920), 2600)
    }

    // ------------------------------------------------------------ loading images

    @Suppress("DEPRECATION")
    private fun loadSource() {
        val url = intent.getStringExtra("url")
        val file = intent.getStringExtra("file")
        val streamUri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> intent.data
        }
        when {
            intent.getBooleanExtra("current", false) -> {
                setLoading("Loading…")
                Thread {
                    val (b, f) = Store.loadImages(this)
                    runOnUiThread { bg = b; fg = f; preview.setImages(b, f); setLoading(null) }
                }.start()
            }
            url != null -> {
                setLoading("Downloading wallpaper…")
                Images.loadHd(this, url, maxSide()) { b ->
                    if (b == null) { setLoading(null); toast("Couldn't download. Check your internet."); finish() }
                    else cutOut(b)
                }
            }
            file != null -> {
                setLoading("Loading…")
                Thread {
                    File(file).setLastModified(System.currentTimeMillis())
                    val b = BitmapFactory.decodeFile(file, BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888; inMutable = true
                    })
                    runOnUiThread { if (b == null) { toast("Couldn't open photo"); finish() } else cutOut(b) }
                }.start()
            }
            streamUri != null -> {
                setLoading("Loading…")
                Thread {
                    val b = try { ImageUtil.decode(this, streamUri, maxSide()) } catch (e: Throwable) { null }
                    if (b != null) saveRecent(b)
                    runOnUiThread { if (b == null) { toast("Couldn't open photo"); finish() } else cutOut(b) }
                }.start()
            }
            else -> finish()
        }
    }

    private fun saveRecent(b: Bitmap) {
        try {
            val dir = File(filesDir, "recent").apply { mkdirs() }
            FileOutputStream(File(dir, "${System.currentTimeMillis()}.jpg")).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(15)?.forEach { it.delete() }
        } catch (e: Exception) {}
    }

    private fun cutOut(b: Bitmap) {
        bg = b
        preview.setImages(b, null)
        setLoading("✨ Finding the subject…")
        Segmenter.extract(b) { f, err ->
            fg = f
            preview.setImages(b, f)
            setLoading(null)
            if (f == null) toast(err ?: "No subject found — the clock will show on top.")
            else preview.postDelayed({ autoPlace(false) }, 120)
        }
    }

    // ------------------------------------------------------------ auto placement

    /** Puts the clock just above the subject so its lower part hides behind it (like iOS). */
    private fun autoPlace(fromButton: Boolean) {
        val f = fg
        if (f == null) {
            cfg.xFrac = 0.5f; cfg.yFrac = 0.26f
            preview.invalidate(); preview.flashBox()
            if (fromButton) toast("No subject found in this picture")
            return
        }
        val vh = preview.height.toFloat()
        val clockH = (preview.renderer.clockRect.height() / vh).takeIf { it > 0.02f } ?: 0.28f
        val y = AutoPlace.yFrac(f, preview.width, preview.height, clockH) ?: return
        cfg.yFrac = y
        cfg.xFrac = 0.5f
        if (!cfg.depthOn) { cfg.depthOn = true; syncDepthLabel() }
        preview.invalidate()
        preview.flashBox()
        if (fromButton) toast("Clock placed behind the subject")
    }

    // ------------------------------------------------------------ tools

    private fun toggleDepth() {
        cfg.depthOn = !cfg.depthOn
        syncDepthLabel()
        preview.invalidate(); preview.flashBox()
        if (fg == null && cfg.depthOn) toast("No subject found — depth needs a person, animal or object")
    }

    private fun syncDepthLabel() { depthLabel.text = if (cfg.depthOn) "Behind" else "Front" }

    private fun openPanel(tool: Int) {
        if (openTool == tool && panel.visibility == View.VISIBLE) {
            panel.visibility = View.GONE; openTool = -1; return
        }
        openTool = tool
        panel.removeAllViews()
        syncers.clear()
        when (tool) {
            2 -> {
                panel.addView(caption("Layout"))
                panel.addView(chipRow(ClockLayouts.names, { cfg.layout }) { cfg.layout = it })
                panel.addView(caption("Date"))
                panel.addView(chipRow(listOf("Show day", "Hide"), { if (cfg.showDate) 0 else 1 }) { cfg.showDate = it == 0 })
            }
            3 -> {
                panel.addView(caption("Font"))
                panel.addView(chipRow(Fonts.names, { cfg.fontIndex }, fontPreview = true) { cfg.fontIndex = it })
            }
            4 -> {
                panel.addView(caption("Hours colour"))
                panel.addView(swatchRow(false))
                panel.addView(caption("Minutes colour"))
                panel.addView(swatchRow(true))
            }
            5 -> {
                panel.addView(caption("Style"))
                panel.addView(chipRow(ClockStyles.names, { cfg.styleIndex }) { cfg.styleIndex = it })
            }
            6 -> {
                panel.addView(caption("Colour effect  ·  or swipe the picture"))
                panel.addView(chipRow(Filters.names, { cfg.filterIndex }) { cfg.filterIndex = it; preview.showLabel(Filters.names[it]) })
            }
            8 -> {
                panel.addView(caption("Lock-screen motion  ·  moves while locked, stops when you unlock"))
                panel.addView(chipRow(Fx.names, { Fx.ids.indexOf(cfg.fxType).coerceAtLeast(0) }) { cfg.fxType = Fx.ids[it] })
                panel.addView(caption("3D tilt  ·  tilt the phone: picture and subject move differently"))
                panel.addView(chipRow(listOf("On", "Off"), { if (cfg.tilt3d) 0 else 1 }) { cfg.tilt3d = it == 0 })
            }
            7 -> {
                panel.addView(caption("Clock size  ·  or pinch the clock"))
                panel.addView(SeekBar(this).apply {
                    max = 60
                    progress = (cfg.sizeFrac * 100).toInt() - 10
                    progressTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT)
                    thumbTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                            if (fromUser) { cfg.sizeFrac = (p + 10) / 100f; preview.invalidate(); preview.flashBox() }
                        }
                        override fun onStartTrackingTouch(sb: SeekBar) {}
                        override fun onStopTrackingTouch(sb: SeekBar) {}
                    })
                })
            }
        }
        panel.visibility = View.VISIBLE
    }

    private val syncers = mutableListOf<() -> Unit>()

    private fun syncPanel() { syncers.forEach { it() } }

    private fun caption(t: String) = Ui.text(this, t, 12.5f, Ui.SUB).apply { setPadding(dp(2), dp(2), 0, dp(8)) }

    private fun chipRow(names: List<String>, current: () -> Int, fontPreview: Boolean = false, onPick: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
        val chips = mutableListOf<TextView>()
        names.forEachIndexed { i, n ->
            val chip = Ui.chip(this, if (fontPreview) "09" else n) {
                onPick(i)
                chips.forEachIndexed { k, v -> Ui.setChipSelected(v, k == current()) }
                preview.invalidate()
            }
            if (fontPreview) {
                chip.typeface = Fonts.typeface(i)
                chip.textSize = 22f
                chip.setPadding(dp(18), dp(6), dp(18), dp(6))
                chip.contentDescription = n
            }
            chips.add(chip); row.addView(chip)
        }
        val sync = { chips.forEachIndexed { k, v -> Ui.setChipSelected(v, k == current()) } }
        sync()
        syncers.add(sync)
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    private fun swatchRow(minutes: Boolean): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(10)) }
        val views = mutableListOf<TextView>()
        // minutes: index -1 = "Same as hours"
        val values = if (minutes) listOf(-1) + Palette.colors.indices.toList() else Palette.colors.indices.toList()
        fun refresh() {
            values.forEachIndexed { k, v ->
                val d = GradientDrawable().apply { shape = GradientDrawable.OVAL }
                when {
                    v == -1 -> d.setColor(Ui.SURFACE2)
                    v == 0 -> {
                        d.setGradientType(GradientDrawable.SWEEP_GRADIENT)
                        d.setColors(intArrayOf(Color.parseColor("#FFB3C7"), Color.parseColor("#9AD7FF"), Color.parseColor("#A8F0C6"), Color.parseColor("#FFE08A"), Color.parseColor("#FFB3C7")))
                    }
                    else -> d.setColor(Palette.colors[v])
                }
                val sel = if (minutes) cfg.color2Index == v else cfg.colorIndex == v
                d.setStroke(dp(3), if (sel) Color.WHITE else Color.argb(50, 255, 255, 255))
                views[k].background = d
            }
        }
        values.forEach { v ->
            val sw = TextView(this).apply {
                gravity = Gravity.CENTER; textSize = 9.5f; setTextColor(if (v == -1) Color.WHITE else Color.BLACK)
                text = when (v) { -1 -> "Same"; 0 -> "Auto"; else -> "" }
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) }
                setOnClickListener {
                    if (minutes) cfg.color2Index = v else cfg.colorIndex = v
                    refresh(); preview.invalidate()
                }
            }
            views.add(sw); row.addView(sw)
        }
        refresh()
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    // ------------------------------------------------------------ apply

    private fun applyWallpaper() {
        val b = bg ?: return
        setLoading("Applying…")
        val f = fg
        val c = cfg.copy()
        val motion = intent.getStringExtra("motion")
        val keepMotion = intent.getBooleanExtra("current", false)
        Thread {
            if (motion != null) { runOnUiThread { setLoading("Preparing live motion…") }; Motion.prepare(this, motion) }
            else if (!keepMotion) Motion.clear(this)
            if (!keepMotion) Fx.setCategory(this, Fx.categoryFromUrl(intent.getStringExtra("url")))
            Store.saveImages(this, b, f)
            Store.saveConfig(this, c)
            runOnUiThread {
                setLoading(null)
                val info = WallpaperManager.getInstance(this).wallpaperInfo
                if (info != null && info.packageName == packageName) {
                    toast("Wallpaper updated ✓ Lock your phone to see it.")
                    finish()
                    return@runOnUiThread
                }
                val component = ComponentName(this, DepthWallpaperService::class.java)
                try {
                    startActivity(
                        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
                    )
                    toast("Tap “Set wallpaper” → “Home and lock screen”")
                } catch (e: Exception) {
                    try { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
                    catch (e2: Exception) { toast("Open Settings → Wallpaper → Live wallpapers → Depth Clock") }
                }
                finish()
            }
        }.start()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
