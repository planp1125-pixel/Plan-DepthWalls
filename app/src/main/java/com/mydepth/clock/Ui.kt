package com.mydepth.clock

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Colours, sizes and small view builders shared by all screens (pure black theme). */
object Ui {
    val BG = Color.BLACK
    val SURFACE = Color.parseColor("#141417")
    val SURFACE2 = Color.parseColor("#222228")
    val ACCENT = Color.parseColor("#FF7A3D")
    val TEXT = Color.WHITE
    val SUB = Color.parseColor("#8E8E98")

    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()
    fun dpf(c: Context, v: Float): Float = v * c.resources.displayMetrics.density

    val bold: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun round(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (strokeW > 0) setStroke(strokeW, strokeColor)
    }

    fun ripple(content: android.graphics.drawable.Drawable?, mask: android.graphics.drawable.Drawable? = null) =
        RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), content, mask ?: content)

    fun text(c: Context, s: String, sp: Float, color: Int = TEXT, tf: Typeface = medium) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color); typeface = tf
    }

    fun icon(c: Context, res: Int, sizeDp: Int, tint: Int = TEXT) = ImageView(c).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp))
    }

    /** Round icon button with a label underneath (editor toolbar style). */
    fun toolButton(c: Context, res: Int, label: String, onClick: () -> Unit): LinearLayout {
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(dp(c, 70), WRAP)
            setOnClickListener { onClick() }
        }
        val circle = android.widget.FrameLayout(c).apply {
            background = ripple(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(170, 28, 28, 32))
                setStroke(dp(c, 1), Color.argb(60, 255, 255, 255))
            })
            layoutParams = LinearLayout.LayoutParams(dp(c, 54), dp(c, 54))
        }
        val ic = icon(c, res, 24)
        circle.addView(ic, android.widget.FrameLayout.LayoutParams(dp(c, 24), dp(c, 24), Gravity.CENTER))
        box.addView(circle)
        box.addView(text(c, label, 11.5f, Color.argb(220, 255, 255, 255)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(c, 5), 0, 0)
            maxLines = 1
        })
        return box
    }

    fun chip(c: Context, s: String, onClick: () -> Unit) = TextView(c).apply {
        text = s; textSize = 14f; setTextColor(TEXT); typeface = medium
        gravity = Gravity.CENTER
        setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9))
        background = round(SURFACE2, dpf(c, 20f))
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(c, 8) }
        setOnClickListener { onClick() }
    }

    fun setChipSelected(v: TextView, sel: Boolean) {
        (v.background as GradientDrawable).setColor(if (sel) ACCENT else SURFACE2)
        v.setTextColor(if (sel) Color.BLACK else TEXT)
    }

    @Suppress("DEPRECATION")
    fun screenSize(a: Activity): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = a.windowManager.maximumWindowMetrics.bounds
            Point(min(b.width(), b.height()), max(b.width(), b.height()))
        } else {
            val pt = Point(); a.windowManager.defaultDisplay.getRealSize(pt)
            Point(min(pt.x, pt.y), max(pt.x, pt.y))
        }
    }

    @Suppress("DEPRECATION")
    fun darkBars(a: Activity) {
        a.window.statusBarColor = BG
        a.window.navigationBarColor = BG
    }

    /** Draw behind status & navigation bars (for the full-screen editor). */
    @Suppress("DEPRECATION")
    fun edgeToEdge(a: Activity) {
        a.window.statusBarColor = Color.TRANSPARENT
        a.window.navigationBarColor = Color.TRANSPARENT
        a.window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        if (Build.VERSION.SDK_INT >= 28) {
            a.window.attributes = a.window.attributes.apply {
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    fun statusBarHeight(c: Context): Int {
        val id = c.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else dp(c, 24)
    }

    fun navBarHeight(c: Context): Int {
        val id = c.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else 0
    }
}
