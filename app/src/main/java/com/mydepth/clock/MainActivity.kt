package com.mydepth.clock

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {

    companion object {
        private const val REQ_PHOTO = 41
        private val BG = Color.parseColor("#0E0E13")
        private val CARD = Color.parseColor("#1C1C24")
        private val ACCENT = Color.parseColor("#7C5CFF")
        private val SUB = Color.parseColor("#9A9AAE")
    }

    private var cfg = ClockConfig()
    private lateinit var preview: DepthPreviewView
    private lateinit var status: TextView
    private lateinit var sizeBar: SeekBar
    private val fontChips = mutableListOf<TextView>()
    private val styleChips = mutableListOf<TextView>()
    private val filterChips = mutableListOf<TextView>()
    private val colorSwatches = mutableListOf<TextView>()
    private val aodStyleChips = mutableListOf<TextView>()
    private var syncing = false
    private var screenW = 1080
    private var screenH = 2400

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        cfg = Store.loadConfig(this)
        readScreenSize()
        setContentView(buildUi())
        syncUi()

        Thread {
            val (b, f) = Store.loadImages(this)
            runOnUiThread {
                if (b == null) applyPreset(0, firstRun = true) else preview.setImages(b, f)
            }
        }.start()
        buildPresetThumbs()

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::aodSwitch.isInitialized) syncAodSwitch()
    }

    @Suppress("DEPRECATION")
    private fun readScreenSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = windowManager.maximumWindowMetrics.bounds
            screenW = min(b.width(), b.height()); screenH = max(b.width(), b.height())
        } else {
            val pt = Point(); windowManager.defaultDisplay.getRealSize(pt)
            screenW = min(pt.x, pt.y); screenH = max(pt.x, pt.y)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }

        root.addView(TextView(this).apply {
            text = "Depth Clock"
            setTextColor(Color.WHITE); textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(18), dp(12), dp(18), dp(6))
        })

        val ph = (screenH * 0.50f).toInt().coerceAtMost(resources.displayMetrics.heightPixels / 2)
        val pw = ph * screenW / screenH
        val holder = FrameLayout(this)
        preview = DepthPreviewView(this).apply {
            cfg = this@MainActivity.cfg
            onChange = { onConfigChanged() }
        }
        holder.addView(preview, FrameLayout.LayoutParams(pw, ph, Gravity.CENTER))
        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = round(Color.argb(200, 0, 0, 0), dp(20))
            visibility = View.GONE
        }
        holder.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ph))

        root.addView(TextView(this).apply {
            text = "Swipe ← → colour effects  •  Drag ↕ move  •  Pinch resize"
            setTextColor(SUB); textSize = 12f; gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
        })

        val scroll = ScrollView(this)
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(32))
        }
        scroll.addView(c)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Background
        c.addView(section("Background"))
        c.addView(bigButton("📷  Choose my photo (auto depth)", CARD) { pickPhoto() })
        c.addView(section("Prebuilt depth wallpapers"))
        presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        c.addView(hScroll(presetRow))

        // Font
        c.addView(section("Clock font"))
        val fontRow = row()
        Fonts.names.forEachIndexed { i, name ->
            val chip = chip("9:41", Fonts.typeface(i), 22f) { cfg.fontIndex = i; onConfigChanged(); syncUi() }
            chip.contentDescription = name
            fontChips.add(chip); fontRow.addView(chip)
        }
        c.addView(hScroll(fontRow))

        // Style
        c.addView(section("Clock style"))
        val styleRow = row()
        ClockStyles.names.forEachIndexed { i, name ->
            val chip = chip(name) { cfg.styleIndex = i; onConfigChanged(); syncUi() }
            styleChips.add(chip); styleRow.addView(chip)
        }
        c.addView(hScroll(styleRow))

        // Colour
        c.addView(section("Clock colour"))
        val colorRow = row()
        for (i in Palette.colors.indices) {
            val sw = TextView(this).apply {
                gravity = Gravity.CENTER; textSize = 10f
                setTextColor(Color.BLACK)
                if (i == 0) text = "Auto"
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) }
                setOnClickListener { cfg.colorIndex = i; onConfigChanged(); syncUi() }
            }
            colorSwatches.add(sw); colorRow.addView(sw)
        }
        c.addView(hScroll(colorRow))

        // Size
        c.addView(section("Clock size"))
        sizeBar = SeekBar(this).apply {
            max = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser && !syncing) { cfg.sizeFrac = (p + 10) / 100f; onConfigChanged() }
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        c.addView(sizeBar)

        // Filters
        c.addView(section("Colour effect (or swipe the preview)"))
        val filterRow = row()
        Filters.names.forEachIndexed { i, name ->
            val chip = chip(name) { cfg.filterIndex = i; preview.showLabel(name); onConfigChanged(); syncUi() }
            filterChips.add(chip); filterRow.addView(chip)
        }
        c.addView(hScroll(filterRow))

        // Toggles
        c.addView(section("Options"))
        c.addView(switchRow("Depth effect (clock behind subject)", cfg.depthOn) { cfg.depthOn = it; onConfigChanged() })
        c.addView(switchRow("Show date", cfg.showDate) { cfg.showDate = it; onConfigChanged() })

        c.addView(space(dp(14)))
        c.addView(bigButton("🔒  Set as Lock Screen & Home", ACCENT) { setWallpaper() })

        // Always-On
        c.addView(section("Always-On display"))
        aodSwitch = Switch(this)
        c.addView(switchRow("Show depth clock when screen turns off", AodPrefs.enabled(this), aodSwitch) { setAod(it) })
        c.addView(switchRow("Only while charging (saves battery)", AodPrefs.chargingOnly(this)) { AodPrefs.setChargingOnly(this, it) })
        c.addView(TextView(this).apply {
            text = "Always-On look"; setTextColor(SUB); textSize = 13f
            setPadding(0, dp(8), 0, dp(6))
        })
        val aodRow = row()
        listOf("✨ Glowing outline", "🌙 Dimmed photo").forEachIndexed { i, name ->
            val chip = chip(name) { AodPrefs.setStyle(this, i); syncUi() }
            aodStyleChips.add(chip); aodRow.addView(chip)
        }
        c.addView(hScroll(aodRow))
        c.addView(switchRow("Wake-up animation (outline → photo on lock screen)", AodPrefs.wakeAnim(this)) { AodPrefs.setWakeAnim(this, it) })
        c.addView(bigButton("👁  Preview Always-On (double-tap to see the transition)", CARD) {
            startActivity(Intent(this, AodActivity::class.java))
        })

        c.addView(TextView(this).apply {
            text = "Tips:\n• Your Moto's own lock-screen clock still shows on top. In Settings → Display → Lock screen (or Wallpaper & style → Clock) choose the smallest clock style.\n" +
                    "• For Always-On, set this app's Battery to \"Unrestricted\" (Settings → Apps → Depth Clock → Battery) and turn off Moto's own Always-On display.\n" +
                    "• Always-On keeps the screen on at very low brightness. Unlock (fingerprint/face) or double-tap and the outline smoothly turns into your wallpaper."
            setTextColor(SUB); textSize = 12.5f
            setPadding(0, dp(16), 0, 0)
        })
        return root
    }

    private lateinit var presetRow: LinearLayout
    private lateinit var aodSwitch: Switch

    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }

    private fun section(t: String) = TextView(this).apply {
        text = t; setTextColor(Color.WHITE); textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, dp(18), 0, dp(8))
    }

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

    private fun hScroll(child: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(child)
    }

    private fun space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, h) }

    private fun chip(text: String, tf: Typeface? = null, sizeSp: Float = 14f, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE); textSize = sizeSp; gravity = Gravity.CENTER
        if (tf != null) typeface = tf
        setPadding(dp(16), dp(9), dp(16), dp(9))
        background = round(CARD, dp(20))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun bigButton(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false
        setTextColor(Color.WHITE); textSize = 15f
        background = round(color, dp(14))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun switchRow(label: String, checked: Boolean, sw: Switch = Switch(this), onToggle: (Boolean) -> Unit): View {
        sw.text = label
        sw.setTextColor(Color.WHITE)
        sw.textSize = 14f
        sw.isChecked = checked
        sw.setPadding(0, dp(8), 0, dp(8))
        sw.setOnCheckedChangeListener { _, v -> if (!syncing) onToggle(v) }
        return sw
    }

    private fun syncUi() {
        syncing = true
        fontChips.forEachIndexed { i, v -> select(v, i == cfg.fontIndex) }
        styleChips.forEachIndexed { i, v -> select(v, i == cfg.styleIndex) }
        filterChips.forEachIndexed { i, v -> select(v, i == cfg.filterIndex) }
        val aodStyle = AodPrefs.style(this)
        aodStyleChips.forEachIndexed { i, v -> select(v, i == aodStyle) }
        colorSwatches.forEachIndexed { i, v ->
            val d = GradientDrawable().apply { shape = GradientDrawable.OVAL }
            if (i == 0) {
                d.setGradientType(GradientDrawable.SWEEP_GRADIENT)
                d.setColors(intArrayOf(Color.parseColor("#FFB3C7"), Color.parseColor("#9AD7FF"), Color.parseColor("#A8F0C6"), Color.parseColor("#FFE08A"), Color.parseColor("#FFB3C7")))
            } else d.setColor(Palette.colors[i])
            d.setStroke(dp(3), if (i == cfg.colorIndex) Color.WHITE else Color.parseColor("#33FFFFFF"))
            v.background = d
        }
        if (::sizeBar.isInitialized) sizeBar.progress = (cfg.sizeFrac * 100).toInt() - 10
        syncing = false
    }

    private fun select(v: TextView, sel: Boolean) {
        (v.background as GradientDrawable).setColor(if (sel) ACCENT else CARD)
    }

    private fun onConfigChanged() {
        Store.saveConfig(this, cfg)
        preview.invalidate()
        syncUi()
    }

    private fun showStatus(t: String?) {
        if (t == null) status.visibility = View.GONE
        else { status.text = t; status.visibility = View.VISIBLE }
    }

    // ------------------------------------------------------------------ presets

    private fun buildPresetThumbs() {
        val tw = dp(76)
        val th = tw * screenH / screenW
        val is24 = DateFormat.is24HourFormat(this)
        Thread {
            for (i in Presets.names.indices) {
                val (b, f) = Presets.generate(i, tw, th)
                val thumb = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                DepthRenderer().draw(Canvas(thumb), tw, th, b, f, ClockConfig(showDate = false), Calendar.getInstance(), is24)
                runOnUiThread {
                    val box = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) }
                        setOnClickListener { applyPreset(i) }
                    }
                    box.addView(ImageView(this).apply {
                        setImageBitmap(thumb)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        clipToOutline = true
                        background = round(CARD, dp(10))
                        layoutParams = LinearLayout.LayoutParams(tw, th)
                    })
                    box.addView(TextView(this).apply {
                        text = Presets.names[i]; setTextColor(SUB); textSize = 11f
                        setPadding(0, dp(4), 0, 0)
                    })
                    presetRow.addView(box)
                }
            }
        }.start()
    }

    private fun applyPreset(i: Int, firstRun: Boolean = false) {
        showStatus("Loading ${Presets.names[i]}…")
        val w = min(screenW, 1440)
        val h = w * screenH / screenW
        Thread {
            val (b, f) = Presets.generate(i, w, h)
            Store.saveImages(this, b, f)
            runOnUiThread {
                cfg.yFrac = 0.22f; cfg.sizeFrac = 0.30f; cfg.depthOn = true
                if (firstRun) cfg.filterIndex = 0
                preview.setImages(b, f)
                onConfigChanged()
                showStatus(null)
            }
        }.start()
    }

    // ------------------------------------------------------------------ photo

    @Suppress("DEPRECATION")
    private fun pickPhoto() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES)
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        }
        try {
            startActivityForResult(intent, REQ_PHOTO)
        } catch (e: ActivityNotFoundException) {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, REQ_PHOTO)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PHOTO && resultCode == RESULT_OK) {
            data?.data?.let { processPhoto(it) }
        }
    }

    private fun processPhoto(uri: Uri) {
        showStatus("✨ Finding the subject…")
        val maxSide = min(max(screenH, 1920), 2600)
        Thread {
            val bmp = try { ImageUtil.decode(this, uri, maxSide) } catch (e: Throwable) { null }
            runOnUiThread {
                if (bmp == null) {
                    showStatus(null); toast("Couldn't open that photo"); return@runOnUiThread
                }
                Segmenter.extract(bmp) { fg, err ->
                    showStatus("Saving…")
                    Thread {
                        Store.saveImages(this, bmp, fg)
                        runOnUiThread {
                            preview.setImages(bmp, fg)
                            showStatus(null)
                            if (fg == null) {
                                AlertDialog.Builder(this)
                                    .setMessage((err ?: "No subject found.") + "\n\nThe clock will show on top of the photo without depth.")
                                    .setPositiveButton("OK", null).show()
                            } else toast("Depth ready! Drag the clock so the subject overlaps it.")
                        }
                    }.start()
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ wallpaper & AOD

    private fun setWallpaper() {
        Store.saveConfig(this, cfg)
        val info = WallpaperManager.getInstance(this).wallpaperInfo
        if (info != null && info.packageName == packageName) {
            toast("Updated! Lock your phone to see it.")
            return
        }
        val component = ComponentName(this, DepthWallpaperService::class.java)
        try {
            startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            )
            toast("Tap 'Set wallpaper' → choose 'Home and lock screen'")
        } catch (e: Exception) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                toast("Pick 'Depth Clock' from the list")
            } catch (e2: Exception) {
                toast("Open Settings → Wallpaper → Live wallpapers → Depth Clock")
            }
        }
    }

    private fun setAod(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("One permission needed")
                .setMessage("To show the clock when the screen turns off, allow \"Display over other apps\" for Depth Clock on the next screen, then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    AodPrefs.setEnabled(this, true)
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel") { _, _ -> syncAodSwitch() }
                .setOnCancelListener { syncAodSwitch() }
                .show()
            return
        }
        AodPrefs.setEnabled(this, on)
        if (on) {
            try { AodPrefs.startService(this); toast("Always-On is on. Lock your phone to try it.") }
            catch (e: Exception) { toast("Couldn't start Always-On: ${e.message}") }
        } else AodPrefs.stopService(this)
    }

    private fun syncAodSwitch() {
        val wanted = AodPrefs.enabled(this)
        val allowed = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        val on = wanted && allowed
        syncing = true
        aodSwitch.isChecked = on
        syncing = false
        if (on) {
            try { AodPrefs.startService(this) } catch (e: Exception) {}
        }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
