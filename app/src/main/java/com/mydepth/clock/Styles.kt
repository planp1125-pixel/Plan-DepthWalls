package com.mydepth.clock

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface

object Fonts {
    val names = listOf(
        "Thin", "Light", "Regular", "Medium", "Bold", "Black",
        "Condensed", "Serif", "Serif Bold", "Mono", "Casual", "Cursive", "Small Caps"
    )

    private val cache = arrayOfNulls<Typeface>(names.size)

    fun typeface(i: Int): Typeface {
        val idx = i.coerceIn(0, names.size - 1)
        cache[idx]?.let { return it }
        val tf = when (idx) {
            0 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            1 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            2 -> Typeface.create("sans-serif", Typeface.NORMAL)
            3 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            4 -> Typeface.create("sans-serif", Typeface.BOLD)
            5 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
            6 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            7 -> Typeface.create("serif", Typeface.NORMAL)
            8 -> Typeface.create("serif", Typeface.BOLD)
            9 -> Typeface.create("monospace", Typeface.BOLD)
            10 -> Typeface.create("casual", Typeface.NORMAL)
            11 -> Typeface.create("cursive", Typeface.BOLD)
            else -> Typeface.create("sans-serif-smallcaps", Typeface.NORMAL)
        }
        cache[idx] = tf
        return tf
    }
}

object ClockStyles {
    val names = listOf("Solid", "Outline", "Glow", "Gradient", "Glass")
}

object Palette {
    /** Index 0 = Auto (picked from the photo). */
    val colors: IntArray = intArrayOf(
        Color.WHITE, // placeholder for Auto
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#111111"),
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
