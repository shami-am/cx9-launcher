package app.cx9.launcher

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every color the home screen uses, worked out from light/dark and the accent hue. */
data class Palette(
    val dark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val fg: Color,
    val fg2: Color,
    val ground: Color,
    val panel: Color,
    val sheet: Color,
    val line: Color,
)

object Colors {
    fun hsl(h: Float, s: Float, l: Float): Color {
        val a = s * min(l, 1f - l)
        fun f(n: Int): Float {
            val k = (n + h / 30f) % 12f
            return (l - a * max(-1f, min(min(k - 3f, 9f - k), 1f))).coerceIn(0f, 1f)
        }
        return Color(f(0), f(8), f(4))
    }

    private fun luminance(c: Color): Double {
        fun ch(v: Float): Double {
            val x = v.toDouble()
            return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    fun contrast(a: Color, b: Color): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** The accent for a hue, nudged lighter or darker until it stays readable on the panels. */
    fun accentFor(hue: Float, dark: Boolean): Color {
        val panel = if (dark) Color(0xFF0C0F14) else Color(0xFFFAFAF8)
        val target = if (dark) 4.5 else 3.2
        var l = if (dark) 0.58f else 0.48f
        var c = hsl(hue, 0.75f, l)
        var i = 0
        while (i < 20 && contrast(c, panel) < target) {
            l += if (dark) 0.02f else -0.02f
            c = hsl(hue, 0.75f, l)
            i++
        }
        return c
    }

    fun palette(dark: Boolean, hue: Float): Palette {
        val accent = accentFor(hue, dark)
        val onAccent = if (contrast(accent, Color.White) >= 3.0) Color.White else Color(0xFF11151B)
        return if (dark) {
            Palette(
                dark = true,
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.18f),
                fg = Color(0xFFF3F5F8),
                fg2 = Color(0xFFAEB6C2),
                ground = Color(0xFF0B0E13),
                panel = Color(0xB80C0F14),
                sheet = Color(0xFF151A21),
                line = Color(0x1AFFFFFF),
            )
        } else {
            Palette(
                dark = false,
                accent = accent,
                onAccent = onAccent,
                accentSoft = accent.copy(alpha = 0.18f),
                fg = Color(0xFF11151B),
                fg2 = Color(0xFF4B5563),
                ground = Color(0xFFE9ECF0),
                panel = Color(0xDBFAFAF8),
                sheet = Color(0xFFFAFAF8),
                line = Color(0x1411151B),
            )
        }
    }
}
