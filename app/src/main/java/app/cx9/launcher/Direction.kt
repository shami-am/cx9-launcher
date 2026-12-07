package app.cx9.launcher

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Direction to the Kaaba in Makkah, from wherever the car is. */
object Qibla {
    private const val KAABA_LAT = 21.4225
    private const val KAABA_LON = 39.8262

    /** Great-circle bearing to the Kaaba, degrees from north. */
    fun bearing(lat: Double, lon: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LON - lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun distanceKm(lat: Double, lon: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dp = p2 - p1
        val dl = Math.toRadians(KAABA_LON - lon)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 6371.0 * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Where the Qibla is compared with the car's front, in plain words. */
    fun phrase(relative: Double): String {
        val r = ((relative % 360) + 360) % 360
        val signed = if (r > 180) r - 360 else r
        val side = if (signed > 0) "right" else "left"
        return when {
            abs(signed) <= 15 -> "Straight ahead"
            abs(signed) >= 165 -> "Behind the car"
            abs(signed) < 75 -> "Ahead, to the $side"
            abs(signed) <= 105 -> "To the $side"
            else -> "Behind, to the $side"
        }
    }
}

private val CARDINALS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

fun cardinal(deg: Double): String = CARDINALS[((deg / 45).roundToInt() % 8 + 8) % 8]

/** The heading, elevation and Qibla line under the date on the home screen. */
@Composable
fun DirectionLine(speed: SpeedState, modifier: Modifier) {
    val pal = LocalPal.current
    val h = speed.heading?.toDouble()
    val lat = speed.lastLat
    val lon = speed.lastLon
    val qibla = if (lat != null && lon != null) Qibla.bearing(lat, lon) else null
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.compass, contentDescription = null, tint = pal.fg2, modifier = Modifier.size(px(28)))
        Gap(8)
        Txt(h?.let { cardinal(it) + " " + it.roundToInt() + "°" } ?: "—", 22, weight = FontWeight.Medium, tabular = true, maxLines = 1)
        Gap(22)
        Icon(Ic.mountain, contentDescription = null, tint = pal.fg2, modifier = Modifier.size(px(28)))
        Gap(8)
        Txt(speed.altitude?.let { "${it.roundToInt()} m" } ?: "—", 22, weight = FontWeight.Medium, tabular = true, maxLines = 1)
        Gap(22)
        Icon(Ic.kaaba, contentDescription = null, tint = pal.fg2, modifier = Modifier.size(px(24)))
        if (qibla != null && h != null) {
            Gap(6)
            Icon(
                Ic.arrowUp,
                contentDescription = null,
                tint = pal.accent,
                modifier = Modifier.size(px(24)).rotate((qibla - h).toFloat()),
            )
        }
        Gap(8)
        Txt("Qibla", 22, weight = FontWeight.Medium, maxLines = 1)
    }
}

/** Compass dial (car's front always up), Qibla, heading and elevation. */
@Composable
fun DirectionPage(speed: SpeedState, onBack: () -> Unit) {
    val pal = LocalPal.current
    val h = speed.heading?.toDouble()
    val lat = speed.lastLat
    val lon = speed.lastLon
    val qibla = if (lat != null && lon != null) Qibla.bearing(lat, lon) else null
    val dist = if (lat != null && lon != null) Qibla.distanceKm(lat, lon) else null
    val up = h ?: 0.0 // Without a heading yet, show north at the top.

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(start = px(40), end = px(40), top = px(20), bottom = px(28)),
    ) {
        PageHeader("Direction & Qibla", null, onBack)
        Gap(24)
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(24))) {
            Box(Modifier.width(px(600)).fillMaxHeight().panel(), contentAlignment = Alignment.Center) {
                Dial(up, qibla, h != null, Modifier.size(px(470)))
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(px(24))) {
                // Qibla
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(px(28)))
                        .background(Color(0xCC781C20))
                        .padding(horizontal = px(34)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(px(96)).clip(CircleShape).background(ALERT), contentAlignment = Alignment.Center) {
                        if (qibla != null && h != null) {
                            Icon(Ic.arrowUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(px(56)).rotate((qibla - h).toFloat()))
                        } else {
                            Icon(Ic.kaaba, contentDescription = null, tint = Color.White, modifier = Modifier.size(px(48)))
                        }
                    }
                    Gap(34)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(px(8))) {
                        Txt("Qibla", 24, Color(0xFFFFC9CB), maxLines = 1)
                        Txt(
                            when {
                                qibla == null -> "Waiting for GPS"
                                h == null -> "Drive a little to set the direction"
                                else -> Qibla.phrase(qibla - h)
                            },
                            if (qibla != null && h == null) 40 else 54,
                            Color.White,
                            FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        if (qibla != null && dist != null) {
                            Txt(
                                String.format(Locale.US, "%d° from north (%s) · Makkah is %,d km away", qibla.roundToInt(), cardinal(qibla), dist.roundToInt()),
                                23,
                                Color(0xFFFFDADB),
                                tabular = true,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(24))) {
                    BigStat(
                        "Heading",
                        h?.let { cardinal(it) } ?: "—",
                        h?.let { " ${it.roundToInt()}°" } ?: "",
                        "From GPS while driving; when parked, the last direction you drove in",
                        Modifier.weight(1f).fillMaxHeight(),
                    )
                    BigStat(
                        "Elevation",
                        speed.altitude?.roundToInt()?.toString() ?: "—",
                        if (speed.altitude != null) " m" else "",
                        "Above sea level, from GPS",
                        Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun BigStat(label: String, value: String, unit: String, note: String, modifier: Modifier) {
    val pal = LocalPal.current
    Column(modifier.panel().padding(horizontal = px(32), vertical = px(26)), verticalArrangement = Arrangement.SpaceBetween) {
        Txt(label, 24, pal.fg2, maxLines = 1)
        Row {
            Txt(value, 96, weight = FontWeight.Light, tabular = true, maxLines = 1, lineHeight = 100, modifier = Modifier.alignByBaseline())
            if (unit.isNotEmpty()) Txt(unit, 40, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
        }
        Txt(note, 20, pal.fg2, maxLines = 2, lineHeight = 26)
    }
}

/** The dial: ticks and N/E/S/W turn with the car; the car stays pointing up; the Kaaba marker shows the Qibla. */
@Composable
private fun Dial(up: Double, qibla: Double?, hasHeading: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    val fg = pal.fg
    val fg2 = pal.fg2
    Canvas(modifier) {
        val k = size.width / 480f
        val c = Offset(size.width / 2, size.height / 2)
        fun at(bearing: Double, r: Float): Offset {
            val t = Math.toRadians(bearing - up)
            return Offset(c.x + (r * k * sin(t)).toFloat(), c.y - (r * k * cos(t)).toFloat())
        }
        drawCircle(fg.copy(alpha = 0.04f), radius = 226 * k, center = c)
        drawCircle(fg.copy(alpha = 0.22f), radius = 226 * k, center = c, style = Stroke(width = 2 * k))
        for (b in 0 until 360 step 10) {
            val big = b % 30 == 0
            drawLine(
                fg.copy(alpha = if (big) 0.85f else 0.45f),
                at(b.toDouble(), 222f),
                at(b.toDouble(), if (big) 198f else 208f),
                strokeWidth = (if (big) 3 else 2) * k,
            )
        }
        // The car's front: a marker at the top of the ring.
        val tip = androidx.compose.ui.graphics.Path().apply {
            moveTo(c.x, c.y - 234 * k)
            lineTo(c.x - 12 * k, c.y - 214 * k)
            lineTo(c.x + 12 * k, c.y - 214 * k)
            close()
        }
        drawPath(tip, fg)
        drawIntoCanvas { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W").forEach { (b, label) ->
                val p = at(b.toDouble(), 172f)
                paint.textSize = (if (b == 0) 34 else 28) * k
                paint.color = (if (b == 0) ALERT_TEXT else fg2).toArgb()
                canvas.nativeCanvas.drawText(label, p.x, p.y + paint.textSize * 0.36f, paint)
            }
        }
        if (qibla != null && hasHeading) {
            val q = at(qibla, 150f)
            drawLine(
                ALERT,
                c,
                at(qibla, 116f),
                strokeWidth = 5 * k,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * k, 12 * k)),
            )
            drawCircle(ALERT, radius = 34 * k, center = q)
            drawRect(Color(0xFF11151B), topLeft = Offset(q.x - 15 * k, q.y - 15 * k), size = Size(30 * k, 30 * k))
            drawRect(Color(0xFFE0B254), topLeft = Offset(q.x - 15 * k, q.y - 9 * k), size = Size(30 * k, 5 * k))
        }
        // The car, always pointing up.
        drawRoundRect(fg.copy(alpha = 0.12f), topLeft = Offset(c.x - 24 * k, c.y - 44 * k), size = Size(48 * k, 88 * k), cornerRadius = CornerRadius(16 * k))
        drawRoundRect(
            fg.copy(alpha = 0.6f),
            topLeft = Offset(c.x - 24 * k, c.y - 44 * k),
            size = Size(48 * k, 88 * k),
            cornerRadius = CornerRadius(16 * k),
            style = Stroke(width = 3 * k),
        )
        val screen = androidx.compose.ui.graphics.Path().apply {
            moveTo(c.x - 16 * k, c.y - 18 * k)
            quadraticTo(c.x, c.y - 28 * k, c.x + 16 * k, c.y - 18 * k)
        }
        drawPath(screen, fg.copy(alpha = 0.7f), style = Stroke(width = 3 * k))
    }
}
