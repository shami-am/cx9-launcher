package app.cx9.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Line icons drawn from SVG path data on a 24×24 grid, so they match the mockup. */
object Ic {
    private fun nodes(d: String) = PathParser().parsePathString(d).toNodes()

    private fun build(name: String, strokes: List<String>, fills: List<String> = emptyList(), width: Float = 1.8f): ImageVector {
        val b = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        fills.forEach { b.addPath(pathData = nodes(it), fill = SolidColor(Color.Black)) }
        strokes.forEach {
            b.addPath(
                pathData = nodes(it),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun line(name: String, vararg d: String) = build(name, d.toList())

    val cast = line(
        "cast",
        "M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6",
        "M2 12a9 9 0 0 1 8 8",
        "M2 16a5 5 0 0 1 4 4",
        "M2 20h0.01",
    )
    val nav = line("nav", "M3 11L22 2L13 21L11 13Z")
    val camera = line(
        "camera",
        "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z",
        "M15 13a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
    )
    val grid = line("grid", "M3 3h7v7H3z", "M14 3h7v7h-7z", "M14 14h7v7h-7z", "M3 14h7v7H3z")
    val sun = line(
        "sun",
        "M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0z",
        "M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41",
    )
    val wifi = line(
        "wifi",
        "M5 12.55a11 11 0 0 1 14.08 0",
        "M1.42 9a16 16 0 0 1 21.16 0",
        "M8.53 16.11a6 6 0 0 1 6.95 0",
        "M12 20h0.01",
    )
    val hotspot = line(
        "hotspot",
        "M14 12a2 2 0 1 1-4 0a2 2 0 1 1 4 0z",
        "M16.24 7.76a6 6 0 0 1 0 8.49M7.76 16.24a6 6 0 0 1 0-8.49M19.07 4.93a10 10 0 0 1 0 14.14M4.93 19.07a10 10 0 0 1 0-14.14",
    )
    val bluetooth = line("bluetooth", "M6.5 6.5L17.5 17.5L12 23V1L17.5 6.5L6.5 17.5")
    val screenOff = line(
        "screenOff",
        "M4 4h16a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
        "M8 21h8M12 17v4",
        "M3 2l18 18",
    )
    val closeApps = line(
        "closeApps",
        "M6 3h12a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z",
        "M9 9l6 6M15 9l-6 6",
    )
    val tune = line("tune", "M21 4h-7M10 4H3M21 12h-9M8 12H3M21 20h-5M12 20H3M14 2v4M8 10v4M16 18v4")
    val weather = line(
        "weather",
        "M12 2v2M4.93 4.93l1.41 1.41M20 12h2M19.07 4.93l-1.41 1.41M15.95 12.65a4 4 0 0 0-5.93-4.13",
        "M13 22H7a5 5 0 1 1 4.9-6H13a3 3 0 0 1 0 6Z",
    )
    val music = line(
        "music",
        "M9 18V5l12-2v13",
        "M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
        "M21 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
    )
    val image = line(
        "image",
        "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M11 9a2 2 0 1 1-4 0a2 2 0 1 1 4 0z",
        "M21 15l-3.09-3.09a2 2 0 0 0-2.82 0L6 21",
    )
    val fuel = line("fuel", "M3 22h12", "M4 22V4a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v18", "M4 9h10", "M14 13h2a2 2 0 0 1 2 2v2a2 2 0 0 0 4 0V9.8a2 2 0 0 0-.6-1.4L18 5")
    val home = line("home", "M3 10.5 12 3l9 7.5", "M5 9.5V20a1 1 0 0 0 1 1h4v-6h4v6h4a1 1 0 0 0 1-1V9.5")
    val wrench = line("wrench", "M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2.4-.6-.6-2.4z")
    val chevron = line("chevron", "m9 18 6-6-6-6")
    val compass = build("compass", listOf("M12 2.5a9.5 9.5 0 1 1 0 19a9.5 9.5 0 1 1 0-19z"), listOf("M12 5.5L14.2 12L12 18.5L9.8 12Z"))
    val mountain = line("mountain", "M2.5 20L9 8.5L13 15L16 10.5L21.5 20Z")
    val kaaba = build("kaaba", emptyList(), listOf("M4 4h16v3.5H4z", "M4 10.5h16V20H4z"))
    val arrowUp = build("arrowUp", emptyList(), listOf("M12 3L19 13H14V21H10V13H5Z"))
    val plus = line("plus", "M12 5v14", "M5 12h14")
    val search = build("search", listOf("M11 4a7 7 0 1 1 0 14a7 7 0 1 1 0-14z", "M20 20l-4-4"), width = 2f)
    val check = line("check", "M20 6L9 17l-5-5")
    val gauge = line("gauge", "M12 14l4-4", "M3.34 19a10 10 0 1 1 17.32 0")
    val back = line("back", "M15 18l-6-6 6-6")
    val alert = build("alert", listOf("M12 6v8", "M12 18h0.01"), width = 2.6f)
    val pulse = line("pulse", "M22 12h-4l-3 9L9 3l-3 9H2")
    val video = line("video", "M4 5h16a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H4a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M10 9.5v5l4.5-2.5z")
    val play = build("play", emptyList(), listOf("M7 4L20 12L7 20Z"))
    val pause = build("pause", emptyList(), listOf("M6 4h4v16h-4z", "M14 4h4v16h-4z"))
    val prev = build("prev", listOf("M5 5v14"), listOf("M19 20L9 12L19 4Z"), width = 2.4f)
    val next = build("next", listOf("M19 5v14"), listOf("M5 4L15 12L5 20Z"), width = 2.4f)
}
