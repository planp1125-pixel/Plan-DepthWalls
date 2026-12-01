package com.mydepth.clock

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Home: Wallpapers (categories) · My Photos · Settings. */
class MainActivity : Activity() {

    companion object { private const val REQ_PHOTO = 41 }

    private lateinit var content: FrameLayout
    private val tabs = mutableListOf<Pair<ImageView, TextView>>()
    private var current = -1
    private var aodSwitch: Switch? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        Ui.darkBars(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(bottomBar())
        setContentView(root)
        select(0)
        Daily.schedule(this)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    override fun onResume() {
        super.onResume()
        if (current == 1) select(1, force = true) // refresh recent photos
        aodSwitch?.let { syncAod(it) }
    }

    private fun dp(v: Int) = Ui.dp(this, v)

    // ------------------------------------------------------------ bottom bar

    private fun bottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B0B0D"))
            setPadding(0, dp(8), 0, dp(10))
        }
        val items = listOf(R.drawable.ic_grid to "Wallpapers", R.drawable.ic_photo to "My Photos", R.drawable.ic_tune to "Settings")
        items.forEachIndexed { i, (icon, label) ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { select(i) }
            }
            val pill = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(dp(64), dp(32)) }
            val iv = Ui.icon(this, icon, 22)
            pill.addView(iv, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            box.addView(pill)
            val tv = Ui.text(this, label, 12f, Ui.SUB).apply { setPadding(0, dp(3), 0, 0) }
            box.addView(tv)
            bar.addView(box, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            tabs.add(iv to tv)
        }
        return bar
    }

    private fun select(i: Int, force: Boolean = false) {
        if (i == current && !force) return
        current = i
        tabs.forEachIndexed { k, (iv, tv) ->
            val on = k == i
            iv.imageTintList = android.content.res.ColorStateList.valueOf(if (on) Ui.ACCENT else Ui.SUB)
            tv.setTextColor(if (on) Ui.TEXT else Ui.SUB)
            (iv.parent as View).background = if (on) Ui.round(Color.argb(40, 255, 122, 61), dp(16).toFloat()) else null
        }
        content.removeAllViews()
        aodSwitch = null
        content.addView(
            when (i) {
                0 -> wallpapersPage()
                1 -> photosPage()
                else -> settingsPage()
            }
        )
    }

    private fun header(title: String, accent: String = ""): View {
        return TextView(this).apply {
            textSize = 28f
            typeface = Ui.bold
            setTextColor(Ui.TEXT)
            val s = android.text.SpannableString(title + accent)
            if (accent.isNotEmpty()) s.setSpan(
                android.text.style.ForegroundColorSpan(Ui.ACCENT), title.length, title.length + accent.length, 0
            )
            text = s
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }
    }

    // ------------------------------------------------------------ wallpapers tab

    private fun wallpapersPage(): View {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(header("Depth", "Walls"))
        val holder = FrameLayout(this)
        page.addView(holder, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))

        val spinner = ProgressBar(this)
        holder.addView(spinner, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))

        val grid = GridView(this).apply {
            numColumns = 2
            horizontalSpacing = dp(12)
            verticalSpacing = dp(12)
            setPadding(dp(16), 0, dp(16), dp(16))
            clipToPadding = false
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
        }
        holder.addView(grid)

        fun show(list: List<Category>?) {
            spinner.visibility = View.GONE
            if (list.isNullOrEmpty()) {
                holder.addView(Ui.text(this, "Couldn't load wallpapers.\nCheck your internet and reopen the app.", 15f, Ui.SUB).apply {
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
                return
            }
            grid.adapter = CategoryAdapter(this, list)
            grid.setOnItemClickListener { _, _, pos, _ ->
                startActivity(Intent(this, CategoryActivity::class.java).putExtra("cat", list[pos].id))
            }
        }
        Catalog.cached?.let { show(it) }
        Catalog.load(this) { list, _ -> if (list != null || Catalog.cached == null) show(list) }
        return page
    }

    private class CategoryAdapter(val ctx: Context, val list: List<Category>) : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(p: Int) = list[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            val d = { v: Int -> Ui.dp(ctx, v) }
            val tile = (convert as? FrameLayout) ?: FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(Ui.MATCH, d(118))
                background = Ui.round(Ui.SURFACE, d(22).toFloat())
                clipToOutline = true
                addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; id = 1 })
                addView(View(ctx).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(Color.TRANSPARENT, Color.argb(200, 0, 0, 0))
                    )
                })
                addView(Ui.text(ctx, "", 19f, Ui.TEXT, Ui.bold).apply { id = 2 },
                    FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START).apply {
                        leftMargin = d(14); bottomMargin = d(12)
                    })
                addView(Ui.text(ctx, "", 13f, Ui.TEXT, Ui.bold).apply {
                    id = 3
                    background = Ui.round(Color.argb(170, 0, 0, 0), d(14).toFloat())
                    setPadding(d(10), d(4), d(10), d(4))
                }, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = d(10); bottomMargin = d(10)
                })
            }
            val c = list[p]
            tile.findViewById<TextView>(2).text = c.name
            tile.findViewById<TextView>(3).text = c.items.size.toString()
            Images.load(ctx, c.items.first().thumbUrl, tile.findViewById(1), 360)
            return tile
        }
    }

    // ------------------------------------------------------------ my photos tab

    private fun recentDir() = File(filesDir, "recent").apply { mkdirs() }

    private fun photosPage(): View {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(header("My ", "Photos"))

        val add = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.ripple(Ui.round(Ui.SURFACE, dp(20).toFloat()))
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setOnClickListener { pickPhoto() }
        }
        val circle = FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.ACCENT) }
        }
        circle.addView(Ui.icon(this, R.drawable.ic_add, 26, Color.BLACK), FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        add.addView(circle, LinearLayout.LayoutParams(dp(48), dp(48)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        texts.addView(Ui.text(this, "Choose a photo", 17f, Ui.TEXT, Ui.bold))
        texts.addView(Ui.text(this, "From your gallery or downloads. The subject is cut out automatically.", 13f, Ui.SUB))
        add.addView(texts)
        page.addView(add, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(16), 0, dp(16), dp(8)) })

        val files = recentDir().listFiles { f -> f.name.endsWith(".jpg") }?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            page.addView(Ui.text(this, "Photos you use will show up here.", 14f, Ui.SUB).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0)
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            return page
        }
        page.addView(Ui.text(this, "Recent", 15f, Ui.TEXT, Ui.bold).apply { setPadding(dp(20), dp(14), 0, dp(10)) })
        val grid = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = dp(8); verticalSpacing = dp(8)
            setPadding(dp(16), 0, dp(16), dp(16)); clipToPadding = false
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        val screen = Ui.screenSize(this)
        val cellH = ((resources.displayMetrics.widthPixels - dp(48)) / 3) * screen.y / screen.x
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = files.size
            override fun getItem(p: Int) = files[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
                val iv = (convert as? ImageView) ?: ImageView(this@MainActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = Ui.round(Ui.SURFACE, dp(14).toFloat()); clipToOutline = true
                    layoutParams = ViewGroup.LayoutParams(Ui.MATCH, cellH)
                }
                val f = files[p]
                iv.tag = f.path
                iv.setImageDrawable(null)
                Thread {
                    val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 })
                    iv.post { if (iv.tag == f.path) iv.setImageBitmap(b) }
                }.start()
                return iv
            }
        }
        grid.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, EditorActivity::class.java).putExtra("file", files[pos].path))
        }
        page.addView(grid, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        return page
    }

    @Suppress("DEPRECATION")
    private fun pickPhoto() {
        val intent = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES)
        else Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        try { startActivityForResult(intent, REQ_PHOTO) }
        catch (e: Exception) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, REQ_PHOTO) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PHOTO && resultCode == RESULT_OK) {
            data?.data?.let { startActivity(Intent(this, EditorActivity::class.java).setData(it)) }
        }
    }

    // ------------------------------------------------------------ settings tab

    private fun settingsPage(): View {
        val scroll = ScrollView(this)
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(30)) }
        scroll.addView(c)
        c.addView(header("Settings"))

        c.addView(card(listOf(
            row("Edit current wallpaper", "Change the clock, font and colours of what's applied now") {
                if (Store.hasImages(this)) startActivity(Intent(this, EditorActivity::class.java).putExtra("current", true))
                else Toast.makeText(this, "Pick a wallpaper first", Toast.LENGTH_SHORT).show()
            }
        )))

        c.addView(section("Lock screen"))
        c.addView(card(listOf(
            chipsRow("Show clock on", listOf("Lock screen only", "Lock & home screen"), if (ClockPrefs.lockOnly(this)) 0 else 1) {
                ClockPrefs.setLockOnly(this, it == 0)
            },
            chipsRow("Wake-up animation", AodPrefs.wakeNames, AodPrefs.wakeStyle(this)) { AodPrefs.setWakeStyle(this, it) },
            Ui.text(this, "Depth motion: picture and subject glide into place, then the clock fades in.\nLive motion: wallpapers with a motion clip (wheels, rain…) move for a moment, then stop. Others use depth motion.", 12.5f, Ui.SUB)
                .apply { setPadding(dp(16), 0, dp(16), dp(14)) },
        )))

        c.addView(section("Daily wallpaper"))
        val dailyCats = listOf("all" to "All categories") + (Catalog.cached ?: emptyList()).map { it.id to it.name }
        val curCat = dailyCats.indexOfFirst { it.first == Daily.category(this) }.coerceAtLeast(0)
        c.addView(card(listOf(
            switchRow("Change wallpaper every day", "A new dark wallpaper with your clock, applied automatically", Daily.enabled(this)) {
                Daily.setEnabled(this, it)
                Toast.makeText(this, if (it) "Daily wallpaper is on" else "Daily wallpaper is off", Toast.LENGTH_SHORT).show()
            },
            chipsRow("From", dailyCats.map { it.second }, curCat) { Daily.setCategory(this, dailyCats[it].first) },
            row("Change now", "Pick and apply a new wallpaper right away") {
                Toast.makeText(this, "Getting a new wallpaper…", Toast.LENGTH_SHORT).show()
                Daily.changeNow(this) { _, msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
            },
        )))

        c.addView(section("Always-On display"))
        val sw = Switch(this)
        aodSwitch = sw
        c.addView(card(listOf(
            switchRow("Depth clock when screen turns off", "Black screen with a glowing outline", AodPrefs.enabled(this), sw) { setAod(it, sw) },
            switchRow("Only while charging", "Saves battery", AodPrefs.chargingOnly(this)) { AodPrefs.setChargingOnly(this, it) },
            chipsRow("Look", listOf("Glowing outline", "Dimmed photo"), AodPrefs.style(this)) { AodPrefs.setStyle(this, it) },
            chipsRow("Turn off after (on battery)", AodPrefs.timeoutNames, AodPrefs.timeoutIndex(this)) { AodPrefs.setTimeoutIndex(this, it) },
            chipsRow("Stop below battery", AodPrefs.minBatteryNames, AodPrefs.minBatteryIndex(this)) { AodPrefs.setMinBatteryIndex(this, it) },
            Ui.text(this, "Also saves battery automatically: slowest screen refresh rate, and it switches off in a pocket or when the phone lies face-down. \"Glowing outline\" uses the least power on your OLED screen.", 12.5f, Ui.SUB)
                .apply { setPadding(dp(16), 0, dp(16), dp(14)) },
            row("Preview Always-On", "Double-tap it to see the unlock transition") { startActivity(Intent(this, AodActivity::class.java)) },
        )))

        c.addView(section("Tips"))
        c.addView(card(listOf(
            Ui.text(this, "• Moto still shows its own small clock on the lock screen. Pick the smallest clock style in Settings → Display → Lock screen.\n\n" +
                    "• For Always-On, set Battery for Depth Clock to \"Unrestricted\" and turn off Moto's own Always-On display.\n\n" +
                    "• You can also share any image to Depth Clock from your gallery or file manager.", 13.5f, Ui.SUB)
                .apply { setPadding(dp(16), dp(14), dp(16), dp(14)) }
        )))
        return scroll
    }

    private fun section(t: String) = Ui.text(this, t, 14f, Ui.ACCENT, Ui.bold).apply { setPadding(dp(22), dp(18), 0, dp(8)) }

    private fun card(rows: List<View>): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.round(Ui.SURFACE, dp(20).toFloat())
            clipToOutline = true
        }
        rows.forEachIndexed { i, v ->
            if (i > 0) box.addView(View(this).apply { setBackgroundColor(Color.parseColor("#1F1F24")) }, LinearLayout.LayoutParams(Ui.MATCH, 1))
            box.addView(v)
        }
        box.layoutParams = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(16), 0, dp(16), 0) }
        return box
    }

    private fun textBlock(title: String, sub: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(Ui.text(this@MainActivity, title, 15.5f, Ui.TEXT))
        if (sub.isNotEmpty()) addView(Ui.text(this@MainActivity, sub, 12.5f, Ui.SUB))
    }

    private fun row(title: String, sub: String, onClick: () -> Unit): View = textBlock(title, sub).apply {
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = Ui.ripple(null, android.graphics.drawable.ColorDrawable(Color.WHITE))
        setOnClickListener { onClick() }
    }

    private fun switchRow(title: String, sub: String, checked: Boolean, sw: Switch = Switch(this), onToggle: (Boolean) -> Unit): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
        }
        r.addView(textBlock(title, sub), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        sw.isChecked = checked
        sw.thumbTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Ui.ACCENT, Color.LTGRAY)
        )
        sw.trackTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.argb(120, 255, 122, 61), Color.DKGRAY)
        )
        var fromUser = false
        sw.setOnTouchListener { _, _ -> fromUser = true; false }
        sw.setOnCheckedChangeListener { _, v -> if (fromUser) { fromUser = false; onToggle(v) } }
        r.addView(sw)
        r.setOnClickListener { fromUser = true; sw.toggle() }
        return r
    }

    private fun chipsRow(title: String, names: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(14)) }
        r.addView(Ui.text(this, title, 15.5f, Ui.TEXT).apply { setPadding(0, 0, 0, dp(8)) })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val views = mutableListOf<TextView>()
        names.forEachIndexed { i, n ->
            val ch = Ui.chip(this, n) { onPick(i); views.forEachIndexed { k, v -> Ui.setChipSelected(v, k == i) } }
            views.add(ch); chips.addView(ch)
        }
        views.forEachIndexed { k, v -> Ui.setChipSelected(v, k == selected) }
        r.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        return r
    }

    private fun setAod(on: Boolean, sw: Switch) {
        if (on && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("One permission needed")
                .setMessage("Allow \"Display over other apps\" for Depth Clock on the next screen, then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    AodPrefs.setEnabled(this, true)
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel") { _, _ -> sw.isChecked = false }
                .setOnCancelListener { sw.isChecked = false }
                .show()
            return
        }
        AodPrefs.setEnabled(this, on)
        if (on) {
            try { AodPrefs.startService(this); Toast.makeText(this, "Always-On is on. Lock your phone to try it.", Toast.LENGTH_LONG).show() }
            catch (e: Exception) { Toast.makeText(this, "Couldn't start Always-On: ${e.message}", Toast.LENGTH_LONG).show() }
        } else AodPrefs.stopService(this)
    }

    private fun syncAod(sw: Switch) {
        val allowed = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        val on = AodPrefs.enabled(this) && allowed
        sw.isChecked = on
        if (on) try { AodPrefs.startService(this) } catch (e: Exception) {}
    }
}
