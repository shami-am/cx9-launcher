package app.cx9.launcher

import android.content.Context
import android.os.Environment
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ServiceRecord(val km: Int, val at: Long, val title: String)

fun fmtKm(km: Int): String = String.format(Locale.US, "%,d km", km)
fun fmtDate(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date(ms))
fun fmtMonthYear(ms: Long): String = SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(ms))

private fun dateOf(y: Int, m: Int, d: Int): Long =
    Calendar.getInstance().apply {
        clear()
        set(y, m - 1, d, 12, 0)
    }.timeInMillis

private fun addMonths(ms: Long, months: Int): Long =
    Calendar.getInstance().apply {
        timeInMillis = ms
        add(Calendar.MONTH, months)
    }.timeInMillis

/** A copy of the service data in Downloads, so it survives uninstalling the app. */
object Backup {
    private fun file(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "CX9 Home/backup.json")

    fun exists(): Boolean = try {
        file().exists()
    } catch (e: Exception) {
        false
    }

    fun save(json: JSONObject): Boolean = try {
        val f = file()
        f.parentFile?.mkdirs()
        f.writeText(json.toString(2))
        true
    } catch (e: Exception) {
        false
    }

    fun load(): JSONObject? = try {
        val f = file()
        if (f.exists()) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }
}

/**
 * Service history and the maintenance schedule from the owner's manual
 * (all countries except Russia, Belarus, Azerbaijan and Kazakhstan):
 * a service every 10,000 km or 6 months.
 */
class ServiceStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("cx9_service", Context.MODE_PRIVATE)

    var odo by mutableDoubleStateOf(142_344.0)
        private set
    var odoFromCar by mutableStateOf(false)
        private set

    /** What has added distance since the odometer was last entered by hand: "gps", "car", or both. */
    var odoCounted by mutableStateOf<Set<String>>(emptySet())
        private set

    /** True when GPS has added distance since the car last reported its odometer (adapter not connected). */
    var gpsSinceCar by mutableStateOf(false)
        private set
    var lastServiceKm by mutableIntStateOf(140_000)
        private set
    var lastServiceAt by mutableLongStateOf(dateOf(2026, 11, 12))
        private set
    var extraOilDoneKm by mutableStateOf<Int?>(null)
        private set
    var coolantLastKm by mutableStateOf<Int?>(null)
        private set
    var coolantLastAt by mutableStateOf<Long?>(null)
        private set
    var registeredAt by mutableLongStateOf(dateOf(2018, 12, 1))
        private set
    var backupNote by mutableStateOf<String?>(null)
        private set
    var canUndo by mutableStateOf(false)
        private set
    val history = mutableStateListOf<ServiceRecord>()

    /** Adds other sections (trips and fill-ups) to the backup file. */
    var addToBackup: (JSONObject) -> Unit = {}

    /** Hands the restored backup to the other sections. */
    var onRestore: (JSONObject) -> Unit = {}

    /** True until the user changes something or a backup is restored on a fresh install. */
    private var fresh = false
    private var lastCarDistance: Int? = null
    private var undo: JSONObject? = null
    private var lastSave = 0L

    init {
        val saved = p.getString("data", null)
        if (saved != null) {
            load(JSONObject(saved))
        } else {
            fresh = true
            history.add(ServiceRecord(140_000, dateOf(2026, 11, 12), "140,000 km service"))
            save()
        }
    }

    // ---------- Schedule ----------

    val nextKm: Int get() = lastServiceKm + 10_000
    val nextDueAt: Long get() = addMonths(lastServiceAt, 6)
    val kmToNext: Int get() = nextKm - odo.toInt()
    val extraOilKm: Int get() = lastServiceKm + 5_000
    val extraOilPending: Boolean get() = extraOilDoneKm == null

    fun coolantDueKm(): Int = coolantLastKm?.plus(100_000) ?: 200_000
    fun coolantDueAt(): Long = coolantLastAt?.let { addMonths(it, 60) } ?: addMonths(registeredAt, 120)
    private fun coolantDue(km: Int, at: Long) = km >= coolantDueKm() || at >= coolantDueAt()

    /** How far through the current service interval the car is (0..1), by distance or time. */
    fun progress(now: Long): Float {
        val byKm = (odo - lastServiceKm) / 10_000.0
        val byTime = (now - lastServiceAt).toDouble() / (nextDueAt - lastServiceAt).coerceAtLeast(1L)
        return maxOf(byKm, byTime).toFloat().coerceIn(0f, 1.2f)
    }

    fun dueSoon(now: Long): Boolean =
        kmToNext <= 500 || now >= nextDueAt - 14L * 86_400_000L || (extraOilPending && odo >= extraOilKm)

    /** What a service at [km] includes, as (verb, list) rows. */
    fun work(km: Int, at: Long): List<Pair<String, String>> {
        val replace = mutableListOf("Engine oil", "oil filter")
        val check = mutableListOf("brakes")
        var clean: String? = null
        if (km % 20_000 == 0) replace.add("cabin air filter")
        if (km % 40_000 == 0) replace.add("brake fluid") else check.add("brake fluid level")
        if (km % 60_000 == 0) {
            replace.addAll(listOf("spark plugs", "fuel filter", "engine air filter"))
        } else if (km % 20_000 == 0) {
            clean = "Engine air filter"
        }
        if (coolantDue(km, at)) replace.add("engine coolant (FL-22)")
        check.addAll(listOf("battery", "tyres", "drive belts", "parking brake"))
        if (km % 20_000 == 0) check.addAll(listOf("cooling", "steering", "suspension", "fuel and brake lines"))
        if (km % 40_000 == 0) check.add("driveshaft boots")
        if (km % 80_000 == 0) check.add("exhaust")
        val rows = mutableListOf("Replace" to replace.joinToString(", "))
        clean?.let { rows.add("Clean" to it) }
        rows.add("Rotate" to "Tyres")
        rows.add("Check" to check.joinToString(", ").replaceFirstChar { it.uppercase() })
        if (km % 20_000 == 0) rows.add("Tighten" to "Chassis and body bolts")
        return rows
    }

    /** Bigger services and the coolant change, as (title, description, km). */
    fun comingUp(): List<Triple<String, String, Int>> {
        val out = mutableListOf<Triple<String, String, Int>>()
        var km = nextKm + 10_000
        while (km <= nextKm + 60_000 && out.size < 2) {
            val adds = mutableListOf<String>()
            if (km % 40_000 == 0) adds.add("brake fluid")
            if (km % 60_000 == 0) adds.addAll(listOf("spark plugs", "fuel filter", "new air filter"))
            if (adds.isNotEmpty()) out.add(Triple(fmtKm(km).removeSuffix(" km") + " km service", "Adds " + adds.joinToString(", "), km))
            km += 10_000
        }
        val first = coolantLastKm == null
        out.add(
            Triple(
                "Engine coolant",
                (if (first) "First change" else "Change") + " by " + fmtKm(coolantDueKm()) + " or " + fmtMonthYear(coolantDueAt()) + " · FL-22",
                coolantDueKm(),
            ),
        )
        return out
    }

    // ---------- Changes ----------

    fun markServiceDone(now: Long) {
        snapshot()
        val km = nextKm
        if (coolantDue(km, now)) {
            coolantLastKm = km
            coolantLastAt = now
        }
        lastServiceKm = km
        lastServiceAt = now
        extraOilDoneKm = null
        history.add(ServiceRecord(km, now, fmtKm(km).removeSuffix(" km") + " km service"))
        changed()
    }

    fun markExtraOilDone() {
        snapshot()
        extraOilDoneKm = odo.toInt()
        changed()
    }

    fun undoLast() {
        val u = undo ?: return
        load(u)
        undo = null
        canUndo = false
        changed()
    }

    fun setOdometerManual(km: Double) {
        odo = km
        odoFromCar = false
        odoCounted = emptySet()
        changed()
    }

    fun setOdometerFromCar(km: Double) {
        odoFromCar = true
        gpsSinceCar = false
        odo = km
        saveSoon()
    }

    /**
     * Distance from the car's "since codes were cleared" counter; only the increase is added.
     * [continuous] is false when the counter wasn't read for a while (GPS counted that stretch instead).
     */
    fun addCarDistance(counterKm: Int, continuous: Boolean) {
        val last = lastCarDistance
        if (continuous && last != null && counterKm >= last && counterKm - last < 3_000 && !odoFromCar) {
            if (counterKm > last) {
                odo += (counterKm - last)
                if ("car" !in odoCounted) odoCounted = odoCounted + "car"
            }
        }
        lastCarDistance = counterKm
        saveSoon()
    }

    /** Where the odometer reading comes from, in a few words. */
    fun odoSourceText(): String = when {
        odoFromCar && gpsSinceCar -> "From the car + GPS since"
        odoFromCar -> "Read from the car"
        odoCounted.containsAll(listOf("gps", "car")) -> "Your number + GPS and car distance"
        "car" in odoCounted -> "Your number + the car's distance"
        "gps" in odoCounted -> "Your number + GPS distance"
        else -> "Your number"
    }

    /** GPS distance while the car's own reading isn't available; the car's number replaces it at the next reading. */
    fun addGpsDistance(km: Double) {
        odo += km
        if (odoFromCar) {
            gpsSinceCar = true
        } else if ("gps" !in odoCounted) {
            odoCounted = odoCounted + "gps"
        }
        saveSoon()
    }

    private fun snapshot() {
        undo = toJson()
        canUndo = true
    }

    private fun changed() {
        fresh = false
        save()
        backup()
    }

    // ---------- Saving ----------

    private fun saveSoon() {
        val t = SystemClock.elapsedRealtime()
        if (t - lastSave > 30_000) save()
    }

    fun save() {
        lastSave = SystemClock.elapsedRealtime()
        p.edit().putString("data", toJson().toString()).apply()
    }

    /** Writes the backup file, but never overwrites an existing backup with fresh-install defaults. */
    fun backup() {
        if (fresh && Backup.exists()) return
        val json = toJson()
        try {
            addToBackup(json)
        } catch (e: Exception) {
        }
        backupNote = if (Backup.save(json)) "Saved to Downloads/CX9 Home" else "Couldn't save (storage permission needed)"
    }

    /** On a fresh install, picks up the backup file if there is one. */
    fun tryRestore(): Boolean {
        if (!fresh) return false
        val json = Backup.load() ?: return false
        load(json)
        fresh = false
        save()
        try {
            onRestore(json)
        } catch (e: Exception) {
        }
        backupNote = "Restored from Downloads/CX9 Home"
        return true
    }

    private fun toJson(): JSONObject {
        val h = JSONArray()
        history.forEach { h.put(JSONObject().put("km", it.km).put("at", it.at).put("title", it.title)) }
        return JSONObject()
            .put("version", 1)
            .put("odo", odo)
            .put("odoFromCar", odoFromCar)
            .put("odoCounted", odoCounted.joinToString(","))
            .put("gpsSinceCar", gpsSinceCar)
            .put("lastServiceKm", lastServiceKm)
            .put("lastServiceAt", lastServiceAt)
            .put("extraOilDoneKm", extraOilDoneKm ?: JSONObject.NULL)
            .put("coolantLastKm", coolantLastKm ?: JSONObject.NULL)
            .put("coolantLastAt", coolantLastAt ?: JSONObject.NULL)
            .put("registeredAt", registeredAt)
            .put("lastCarDistance", lastCarDistance ?: JSONObject.NULL)
            .put("history", h)
    }

    private fun load(j: JSONObject) {
        odo = j.optDouble("odo", odo)
        odoFromCar = j.optBoolean("odoFromCar", false)
        odoCounted = j.optString("odoCounted", "").split(",").filter { it.isNotBlank() }.toSet()
        gpsSinceCar = j.optBoolean("gpsSinceCar", false)
        lastServiceKm = j.optInt("lastServiceKm", lastServiceKm)
        lastServiceAt = j.optLong("lastServiceAt", lastServiceAt)
        extraOilDoneKm = if (j.isNull("extraOilDoneKm")) null else j.optInt("extraOilDoneKm")
        coolantLastKm = if (j.isNull("coolantLastKm")) null else j.optInt("coolantLastKm")
        coolantLastAt = if (j.isNull("coolantLastAt")) null else j.optLong("coolantLastAt")
        registeredAt = j.optLong("registeredAt", registeredAt)
        lastCarDistance = if (j.isNull("lastCarDistance")) null else j.optInt("lastCarDistance")
        history.clear()
        val h = j.optJSONArray("history")
        if (h != null) {
            for (i in 0 until h.length()) {
                val o = h.getJSONObject(i)
                history.add(ServiceRecord(o.getInt("km"), o.getLong("at"), o.optString("title")))
            }
        }
    }
}
