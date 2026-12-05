package app.cx9.launcher

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** Sunrise and sunset from the standard sunrise equation, used by the Auto light/dark mode. */
object Sun {
    /** Sunrise and sunset for the local day containing [epochMs], as epoch milliseconds. Null near the poles. */
    fun times(epochMs: Long, lat: Double, lon: Double): Pair<Long, Long>? {
        val localDay = Math.floorDiv(epochMs + TimeZone.getDefault().getOffset(epochMs), 86_400_000L)
        val n = (localDay + 2440588L - 2451545L).toDouble()
        val jStar = n - lon / 360.0
        val m = (357.5291 + 0.98560028 * jStar).mod(360.0)
        val mr = Math.toRadians(m)
        val c = 1.9148 * sin(mr) + 0.02 * sin(2 * mr) + 0.0003 * sin(3 * mr)
        val lambda = (m + c + 180.0 + 102.9372).mod(360.0)
        val lr = Math.toRadians(lambda)
        val transit = 2451545.0 + jStar + 0.0053 * sin(mr) - 0.0069 * sin(2 * lr)
        val sinD = sin(lr) * sin(Math.toRadians(23.4397))
        val cosD = cos(asin(sinD))
        val latR = Math.toRadians(lat)
        val cosW = (sin(Math.toRadians(-0.833)) - sin(latR) * sinD) / (cos(latR) * cosD)
        if (cosW < -1.0 || cosW > 1.0) return null
        val w = Math.toDegrees(acos(cosW))
        fun toMs(j: Double) = ((j - 2440587.5) * 86_400_000.0).toLong()
        return toMs(transit - w / 360.0) to toMs(transit + w / 360.0)
    }

    fun isNight(now: Long, lat: Double?, lon: Double?): Boolean {
        val t = if (lat != null && lon != null) times(now, lat, lon) else null
        if (t == null) {
            val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
            return hour < 6 || hour >= 18
        }
        return now < t.first || now >= t.second
    }
}
