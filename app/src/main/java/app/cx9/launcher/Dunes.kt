package app.cx9.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.max

private class DuneColors(
    val sky1: Color, val sky2: Color, val sky3: Color, val sun: Color,
    val d1: Color, val d2: Color, val d3: Color,
)

private val duskColors = DuneColors(
    Color(0xFF141A2E), Color(0xFF4A3552), Color(0xFFC9774F), Color(0xFFF2B66D),
    Color(0xFF6E3B2E), Color(0xFF4A2620), Color(0xFF2A1714),
)
private val dayColors = DuneColors(
    Color(0xFF8EC3E6), Color(0xFFCFE3EE), Color(0xFFF3DDBF), Color(0xFFFFF4D6),
    Color(0xFFE2B47E), Color(0xFFCF9A62), Color(0xFFB37C47),
)

private fun path(d: String) = PathParser().parsePathString(d).toPath()

private val dune1 = path("M0 420 C 300 360 520 380 760 410 S 1240 360 1500 392 S 1800 410 1920 380 L1920 720 L0 720 Z")
private val dune2 = path("M0 505 C 260 450 560 470 820 500 S 1300 452 1600 482 S 1860 500 1920 470 L1920 720 L0 720 Z")
private val dune3 = path("M0 595 C 380 522 700 560 1000 600 S 1500 540 1920 580 L1920 720 L0 720 Z")

/** The built-in background: desert dunes, at dusk in dark mode and by day in light mode. */
@Composable
fun Dunes(dark: Boolean, modifier: Modifier = Modifier) {
    val c = if (dark) duskColors else dayColors
    Canvas(modifier) {
        val s = max(size.width / 1920f, size.height / 720f)
        val ox = (size.width - 1920f * s) / 2f
        val oy = (size.height - 720f * s) / 2f
        drawRect(Brush.verticalGradient(0f to c.sky1, 0.55f to c.sky2, 1f to c.sky3))
        withTransform({
            translate(ox, oy)
            scale(s, s, pivot = Offset.Zero)
        }) {
            drawCircle(c.sun, radius = 64f, center = Offset(1390f, 372f))
            drawPath(dune1, c.d1)
            drawPath(dune2, c.d2)
            drawPath(dune3, c.d3)
        }
    }
}
