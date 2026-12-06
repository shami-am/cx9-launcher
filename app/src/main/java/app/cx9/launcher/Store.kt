package app.cx9.launcher

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** Saved settings. Each value is Compose state, so the screen updates the moment it changes. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("cx9", Context.MODE_PRIVATE)

    var hue by mutableFloatStateOf(p.getFloat("hue", 358f))
        private set
    var dim by mutableFloatStateOf(p.getFloat("dim", 30f))
        private set
    var bg by mutableStateOf(p.getString("bg", "dunes") ?: "dunes")
        private set
    var mode by mutableStateOf(p.getString("mode", "auto") ?: "auto")
        private set
    var photoVersion by mutableLongStateOf(p.getLong("photoVersion", 0L))
        private set
    var lat by mutableStateOf(p.getString("lat", null)?.toDoubleOrNull())
        private set
    var lon by mutableStateOf(p.getString("lon", null)?.toDoubleOrNull())
        private set

    /** User-chosen app for each of the first three shortcuts; null means "pick automatically". */
    val tiles = mutableStateListOf(p.getString("tile0", null), p.getString("tile1", null), p.getString("tile2", null))

    var askedLocation: Boolean
        get() = p.getBoolean("askedLocation", false)
        set(v) = p.edit().putBoolean("askedLocation", v).apply()

    var askedStorage: Boolean
        get() = p.getBoolean("askedStorage", false)
        set(v) = p.edit().putBoolean("askedStorage", v).apply()

    fun updateHue(v: Float) {
        hue = v
        p.edit().putFloat("hue", v).apply()
    }

    fun updateDim(v: Float) {
        dim = v
        p.edit().putFloat("dim", v).apply()
    }

    fun updateBg(v: String) {
        bg = v
        p.edit().putString("bg", v).apply()
    }

    fun updateMode(v: String) {
        mode = v
        p.edit().putString("mode", v).apply()
    }

    fun photoSaved() {
        photoVersion = System.currentTimeMillis()
        p.edit().putLong("photoVersion", photoVersion).apply()
        updateBg("photo")
    }

    fun updateLocation(la: Double, lo: Double) {
        lat = la
        lon = lo
        p.edit().putString("lat", la.toString()).putString("lon", lo.toString()).apply()
    }

    fun tile(slot: Int): ComponentName? = tiles[slot]?.let { ComponentName.unflattenFromString(it) }

    fun setTile(slot: Int, cn: ComponentName?) {
        tiles[slot] = cn?.flattenToString()
        p.edit().putString("tile$slot", tiles[slot]).apply()
    }

    fun resetTiles() {
        for (i in 0..2) setTile(i, null)
    }

    fun weather(): Weather? = p.getString("weather", null)?.let { s ->
        try {
            val j = JSONObject(s)
            Weather(j.getInt("t"), j.getInt("c"), j.getInt("h"), j.getInt("l"), j.getLong("at"))
        } catch (e: Exception) {
            null
        }
    }

    fun saveWeather(w: Weather) {
        val j = JSONObject().put("t", w.temp).put("c", w.code).put("h", w.hi).put("l", w.lo).put("at", w.at)
        p.edit().putString("weather", j.toString()).apply()
    }
}
