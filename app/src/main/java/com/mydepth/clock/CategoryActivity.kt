package com.mydepth.clock

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout

/** Grid of wallpapers in one category. Tap one to open the editor. */
class CategoryActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        Ui.darkBars(this)
        val catId = intent.getStringExtra("cat") ?: run { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(10), dp(16), dp(10))
        }
        val back = FrameLayout(this).apply {
            background = Ui.ripple(Ui.round(Ui.SURFACE, dp(22).toFloat()))
            setOnClickListener { finish() }
        }
        back.addView(Ui.icon(this, R.drawable.ic_back, 22), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = Ui.text(this, "", 22f, Ui.TEXT, Ui.bold).apply { setPadding(dp(12), 0, 0, 0) }
        bar.addView(title, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val count = Ui.text(this, "", 14f, Ui.SUB)
        bar.addView(count)
        root.addView(bar)

        val grid = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = dp(8)
            verticalSpacing = dp(8)
            setPadding(dp(12), dp(4), dp(12), dp(16))
            clipToPadding = false
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        root.addView(grid, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        setContentView(root)

        fun show(list: List<Category>?) {
            val cat = list?.firstOrNull { it.id == catId } ?: return
            title.text = cat.name
            count.text = "${cat.items.size} wallpapers"
            val screen = Ui.screenSize(this)
            val cellW = (resources.displayMetrics.widthPixels - dp(24) - dp(16)) / 3
            val cellH = cellW * screen.y / screen.x
            grid.adapter = object : BaseAdapter() {
                override fun getCount() = cat.items.size
                override fun getItem(p: Int) = cat.items[p]
                override fun getItemId(p: Int) = p.toLong()
                override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
                    val iv = (convert as? ImageView) ?: ImageView(this@CategoryActivity).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = Ui.round(Ui.SURFACE, dp(16).toFloat())
                        clipToOutline = true
                        layoutParams = ViewGroup.LayoutParams(Ui.MATCH, cellH)
                    }
                    Images.load(this@CategoryActivity, cat.items[p].thumbUrl, iv, cellW)
                    return iv
                }
            }
            grid.setOnItemClickListener { _, _, pos, _ ->
                startActivity(Intent(this, EditorActivity::class.java).putExtra("url", cat.items[pos].hdUrl).putExtra("motion", cat.items[pos].motionUrl))
            }
        }
        val cached = Catalog.cached
        if (cached != null) show(cached) else Catalog.load(this) { list, _ -> show(list) }
    }

    private fun dp(v: Int) = Ui.dp(this, v)
}
