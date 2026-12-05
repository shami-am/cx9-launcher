package app.cx9.launcher

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Current speed from the screen's GPS, updated every second while the home screen is showing. */
class SpeedState(ctx: Context) {
    var kmh by mutableStateOf<Int?>(null)
        private set

    private var lastFixAt = 0L
    private var lastMovingAt = 0L
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val t = SystemClock.elapsedRealtime()
            lastFixAt = t
            val v = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else null
            kmh = if (v != null && v < 3) 0 else v
            if ((kmh ?: 0) >= 5) lastMovingAt = t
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
    }

    /** True while driving, and for 30 seconds after the car stops (so it doesn't flicker at lights). */
    fun showing(): Boolean {
        val t = SystemClock.elapsedRealtime()
        return kmh != null && t - lastFixAt < 5_000 && ((kmh ?: 0) >= 5 || t - lastMovingAt < 30_000)
    }
}
