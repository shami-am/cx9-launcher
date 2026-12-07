package app.cx9.launcher

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Current speed and distance from the screen's GPS, updated every second (also while other apps are in front). */
class SpeedState(ctx: Context, private val onDistanceKm: (Double) -> Unit = {}) {
    private val prefs = ctx.getSharedPreferences("cx9_gps", Context.MODE_PRIVATE)

    /**
     * Direction the car is facing, in degrees from north. GPS only knows it while moving, so the last
     * direction driven is kept (and saved) for when the car is parked.
     */
    var heading by mutableStateOf<Float?>(prefs.getFloat("heading", -1f).takeIf { it >= 0f })
        private set

    /** Elevation above sea level in metres, smoothed. */
    var altitude by mutableStateOf<Double?>(prefs.getFloat("alt", Float.NaN).takeIf { !it.isNaN() }?.toDouble())
        private set

    /** Last known latitude/longitude, kept between drives (for the Qibla when there's no fix yet). */
    var lastLat by mutableStateOf<Double?>(prefs.getFloat("lat", Float.NaN).takeIf { !it.isNaN() }?.toDouble())
        private set
    var lastLon by mutableStateOf<Double?>(prefs.getFloat("lon", Float.NaN).takeIf { !it.isNaN() }?.toDouble())
        private set
    private var lastSaved = 0L

    var kmh by mutableStateOf<Int?>(null)
        private set

    /** Where the car is: the last accurate GPS fix (within 50 m). */
    var position by mutableStateOf<Location?>(null)
        private set
    private var positionAt = 0L

    private var lastFixAt = 0L
    private var lastMovingAt = 0L
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var prev: Location? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val t = SystemClock.elapsedRealtime()
            lastFixAt = t
            val v = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else null
            if (location.hasAccuracy() && location.accuracy <= 50f) {
                position = location
                positionAt = t
                lastLat = location.latitude
                lastLon = location.longitude
                // Course over ground is only meaningful when moving at a reasonable speed.
                if (location.hasBearing() && (v ?: 0) >= 8) heading = location.bearing
                val alt = when {
                    Build.VERSION.SDK_INT >= 34 && location.hasMslAltitude() -> location.mslAltitudeMeters
                    location.hasAltitude() -> location.altitude
                    else -> null
                }
                if (alt != null) altitude = altitude?.let { it * 0.8 + alt * 0.2 } ?: alt
                if (t - lastSaved > 10_000) {
                    lastSaved = t
                    prefs.edit()
                        .putFloat("heading", heading ?: -1f)
                        .putFloat("alt", altitude?.toFloat() ?: Float.NaN)
                        .putFloat("lat", location.latitude.toFloat())
                        .putFloat("lon", location.longitude.toFloat())
                        .apply()
                }
            }
            kmh = if (v != null && v < 3) 0 else v
            if ((kmh ?: 0) >= 5) lastMovingAt = t
            // Distance driven, for the trip computer (and the odometer when no adapter is connected).
            val p = prev
            if (p != null && (kmh ?: 0) >= 5 && location.hasAccuracy() && location.accuracy < 30f) {
                val d = p.distanceTo(location) / 1000.0
                if (d < 0.2) onDistanceKm(d)
            }
            prev = location
        }

        @Deprecated("Deprecated in Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun start() {
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        } catch (e: Exception) {
            // No location permission yet, or no GPS.
        }
    }

    fun stop() {
        try {
            lm.removeUpdates(listener)
        } catch (e: Exception) {
        }
        kmh = null
        prev = null
    }

    /** The accurate position, if it's less than 10 seconds old. */
    fun freshPosition(): Location? = position?.takeIf { SystemClock.elapsedRealtime() - positionAt < 10_000 }

    /** True when the last GPS fix is recent. */
    fun fresh(): Boolean = kmh != null && SystemClock.elapsedRealtime() - lastFixAt < 3_000

    /** True while driving, and for 30 seconds after the car stops (so it doesn't flicker at lights). */
    fun showing(): Boolean {
        val t = SystemClock.elapsedRealtime()
        return kmh != null && t - lastFixAt < 5_000 && ((kmh ?: 0) >= 5 || t - lastMovingAt < 30_000)
    }
}
