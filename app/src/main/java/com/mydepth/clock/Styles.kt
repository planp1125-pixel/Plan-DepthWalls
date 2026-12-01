package com.mydepth.clock

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface

object Fonts {
    /** name, asset file (null = system family), weight for variable fonts */
    private data class F(val name: String, val asset: String?, val family: String?, val weight: Int)

    private val list = listOf(
        F("Anton", "fonts/Anton-Regular.ttf", null, 0),
        F("Bebas", "fonts/BebasNeue-Regular.ttf", null, 0),
        F("Oswald", "fonts/Oswald-Var.ttf", null, 700),
        F("Shoulders", "fonts/BigShouldersDisplay-Var.ttf", null, 900),
        F("Teko", "fonts/Teko-Var.ttf", null, 600),
        F("Orbitron", "fonts/Orbitron-Var.ttf", null, 800),
        F("Bungee", "fonts/Bungee-Regular.ttf", null, 0),
        F("Rubik Mono", "fonts/RubikMonoOne-Regular.ttf", null, 0),
        F("Righteous", "fonts/Righteous-Regular.ttf", null, 0),
        F("Neon Lines", "fonts/Monoton-Regular.ttf", null, 0),
        F("Playfair", "fonts/PlayfairDisplay-Var.ttf", null, 800),
        F("Script", "fonts/Pacifico-Regular.ttf", null, 0),
        F("Thin", null, "sans-serif-thin", 0),
        F("Light", null, "sans-serif-light", 0),
        F("Bold", null, "sans-serif-black", 0),
        F("Condensed", null, "sans-serif-condensed", 1),
    )

    val names: List<String> = list.map { it.name }
    private val cache = arrayOfNulls<Typeface>(list.size)
    private var assets: android.content.res.AssetManager? = null

    fun init(ctx: android.content.Context) {
        if (assets == null) assets = ctx.applicationContext.assets
    }

    fun typeface(i: Int): Typeface {
        val idx = i.coerceIn(0, list.size - 1)
        cache[idx]?.let { return it }
        val f = list[idx]
        val am = assets
        val tf: Typeface = try {
            when {
                f.asset != null && am != null && f.weight > 0 && android.os.Build.VERSION.SDK_INT >= 26 ->
                    Typeface.Builder(am, f.asset).setFontVariationSettings("'wght' ${f.weight}").build()
                f.asset != null && am != null -> Typeface.createFromAsset(am, f.asset)
                f.family != null -> Typeface.create(f.family, if (f.weight == 1) Typeface.BOLD else Typeface.NORMAL)
                else -> Typeface.DEFAULT_BOLD
            }
        } catch (e: Exception) {
            Typeface.DEFAULT_BOLD
        }
        cache[idx] = tf
        return tf
    }
}

object ClockLayouts {
    val names = listOf("Stacked", "Classic")
    const val STACKED = 0
    const val CLASSIC = 1
}

object ClockStyles {
    val names = listOf("Solid", "Outline", "Glow", "Gradient", "Glass")
}

object Palette {
    /** Index 0 = Auto (picked from the photo). */
    val colors: IntArray = intArrayOf(
        Color.WHITE, // placeholder for Auto
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#E8875A"),
        Color.parseColor("#F5A623"),
        Color.parseColor("#FFE08A"),
        Color.parseColor("#FFB3C7"),
        Color.parseColor("#9AD7FF"),
        Color.parseColor("#A8F0C6"),
        Color.parseColor("#FF9F5A"),
        Color.parseColor("#FF5A5F"),
        Color.parseColor("#C3A6FF"),
        Color.parseColor("#7DF9FF"),
        Color.parseColor("#F5D0A9"),
    )

    fun color(i: Int, auto: Int): Int = if (i <= 0 || i >= colors.size) auto else colors[i]
}

/** iOS-style photo colour effects, chosen by swiping left/right. */
object Filters {
    val names = listOf(
        "Natural", "Vivid", "Warm", "Cool", "Mono", "Noir",
        "Faded", "Duotone Blue", "Duotone Rose", "Dusk"
    )

    private val cache = arrayOfNulls<ColorFilter>(names.size)

    fun filter(i: Int): ColorFilter? {
        if (i <= 0 || i >= names.size) return null
        cache[i]?.let { return it }
        val f = ColorMatrixColorFilter(build(i))
        cache[i] = f
        return f
    }

    private fun build(i: Int): ColorMatrix = when (i) {
        1 -> ColorMatrix().apply { setSaturation(1.5f); postConcat(contrast(1.1f, 0f)) }
        2 -> ColorMatrix().apply { setScale(1.12f, 1.0f, 0.82f, 1f) }
        3 -> ColorMatrix().apply { setScale(0.85f, 1.0f, 1.18f, 1f) }
        4 -> ColorMatrix().apply { setSaturation(0f) }
        5 -> ColorMatrix().apply { setSaturation(0f); postConcat(contrast(1.45f, -10f)) }
        6 -> ColorMatrix().apply { setSaturation(0.7f); postConcat(contrast(0.75f, 30f)) }
        7 -> duotone(Color.parseColor("#0B1E4D"), Color.parseColor("#9FD3FF"))
        8 -> duotone(Color.parseColor("#3A0D2E"), Color.parseColor("#FFC2D6"))
        else -> ColorMatrix().apply { setScale(0.9f, 0.75f, 1.05f, 1f); postConcat(contrast(1.05f, -25f)) }
    }

    private fun contrast(c: Float, b: Float): ColorMatrix {
        val t = 128f * (1f - c) + b
        return ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun duotone(dark: Int, light: Int): ColorMatrix {
        fun row(d: Int, l: Int): FloatArray {
            val k = (l - d) / 255f
            return floatArrayOf(0.299f * k, 0.587f * k, 0.114f * k, 0f, d.toFloat())
        }
        val m = row(Color.red(dark), Color.red(light)) +
                row(Color.green(dark), Color.green(light)) +
                row(Color.blue(dark), Color.blue(light)) +
                floatArrayOf(0f, 0f, 0f, 1f, 0f)
        return ColorMatrix(m)
    }
}
