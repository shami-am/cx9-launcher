package app.cx9.launcher

import android.content.Context
import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * One trip counter.
 * [raw] is fuel measured from engine data before the fill-up correction;
 * [kmNoFuel] is distance driven while no engine data was coming in (estimated from the fill-up average instead).
 * [stops] and [stopMs] are breaks within the drive (not counted in driving time); [endedAt] is set once a drive is over.
 */
data class Trip(
    val startedAt: Long,
    val km: Double = 0.0,
    val ms: Long = 0L,
    val raw: Double = 0.0,
    val kmNoFuel: Double = 0.0,
    val stops: Int = 0,
    val stopMs: Long = 0L,
    val endedAt: Long = 0L,
) {
    val isEmpty: Boolean get() = km < 0.1 && ms < 60_000L

    fun toJson(): JSONObject = JSONObject()
        .put("startedAt", startedAt)
        .put("km", km)
        .put("ms", ms)
        .put("raw", raw)
        .put("kmNoFuel", kmNoFuel)
        .put("stops", stops)
        .put("stopMs", stopMs)
        .put("endedAt", endedAt)

    companion object {
        fun from(j: JSONObject?, fallbackStart: Long): Trip {
            j ?: return Trip(fallbackStart)
            return Trip(
                startedAt = j.optLong("startedAt", fallbackStart),
                km = j.optDouble("km", 0.0),
                ms = j.optLong("ms", 0L),
                raw = j.optDouble("raw", 0.0),
                kmNoFuel = j.optDouble("kmNoFuel", 0.0),
                stops = j.optInt("stops", 0),
                stopMs = j.optLong("stopMs", 0L),
                endedAt = j.optLong("endedAt", 0L),
            )
        }
    }
}

/** A place where parking ends the drive. */
data class Home(val id: Long, val name: String, val lat: Double, val lon: Double, val savedAt: Long) {
    fun metresTo(lat2: Double, lon2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat, lon, lat2, lon2, out)
        return out[0]
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("lat", lat)
        .put("lon", lon)
        .put("savedAt", savedAt)
}

/**
 * A fill-up. [segRaw] is the engine-data fuel estimate for the distance since the previous full tank,
 * kept only when the adapter covered nearly all of it; it's what corrects the estimate over time.
 */
data class FillUp(
    val at: Long,
    val litres: Double,
    val price: Double,
    val fuel: String,
    val full: Boolean,
    val odo: Double,
    val segRaw: Double? = null,
) {
    val total: Double get() = litres * price
}

/** Consumption between two full tanks, ending at the fill-up taken at [endAt]. */
data class TankSegment(val endAt: Long, val litres: Double, val km: Double) {
    val per100: Double get() = litres / km * 100.0
}

object Fuel {
    val ids = listOf("91", "95", "98")
    fun name(id: String) = "Gasoline $id"

    /** Aramco prices for November/December 2026, SAR per litre. */
    val defaultPrices = mapOf("91" to 2.18, "95" to 2.33, "98" to 5.09)
}

/** Stops shorter than this stay part of the drive. */
const val STOP_LIMIT = 3 * 60 * 60_000L

/** How close to a saved home counts as being at home. */
const val HOME_RADIUS_M = 300f

fun fmt1(v: Double): String = String.format(Locale.US, "%,.1f", v)
fun fmtMoney(v: Double): String = String.format(Locale.US, "%,.2f", v)

/**
 * Trip computer and fuel log.
 * Distance comes from GPS (the car's own speed only fills gaps without a GPS fix),
 * fuel from the OBD adapter's engine data, corrected by real full-to-full fill-ups.
 */
class TripStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("cx9_trips", Context.MODE_PRIVATE)
    private val lock = Any()

    var drive by mutableStateOf(Trip(System.currentTimeMillis()))
        private set
    var since by mutableStateOf(Trip(System.currentTimeMillis()))
        private set
    var fuel by mutableStateOf("91")
        private set
    var prices by mutableStateOf(Fuel.defaultPrices)
        private set

    /** Newest first. */
    val fillUps = mutableStateListOf<FillUp>()

    /** Places where turning the car off ends the drive. */
    val homes = mutableStateListOf<Home>()

    /** The drive before this one, so a wrongly split drive can be joined back. */
    var previous by mutableStateOf<Trip?>(null)
        private set

    /** Called after a change worth backing up (a fill-up, a reset). */
    var onChanged: () -> Unit = {}

    // Fuel and distance since the last full tank, for correcting the engine-data estimate.
    private var segRaw = 0.0
    private var segKm = 0.0
    private var segKmNoFuel = 0.0

    private var lastActiveWall = 0L
    private var lastOnWall = 0L
    private var lastLat: Double? = null
    private var lastLon: Double? = null
    private var endedAtHome = false
    private var lastTickEl = 0L
    private var lastMoveEl = 0L
    private var lastFuelEl = 0L
    private var lastGpsEl = 0L
    private var lastSave = 0L
    private var fresh = false

    init {
        val saved = p.getString("data", null)
        if (saved != null) {
            try {
                load(JSONObject(saved))
            } catch (e: Exception) {
                fresh = true
            }
        } else {
            fresh = true
        }
    }

    val price: Double get() = prices[fuel] ?: Fuel.defaultPrices[fuel] ?: 0.0

    // ---------- Live updates (GPS, adapter, 1-second ticker) ----------

    /**
     * Called every second with the screen state and, when GPS has an accurate fix, where the car is.
     * Stops of up to 3 hours stay part of the drive; turning the car off at a home ends it.
     */
    fun tick(interactive: Boolean, engineRunning: Boolean, moving: Boolean, lat: Double?, lon: Double?) {
        val el = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        var justOff = false
        synchronized(lock) {
            if (!interactive) {
                // The car was just switched off: save now, in case the screen goes into deep sleep.
                justOff = lastTickEl != 0L
                lastTickEl = 0L
            } else {
                // Back on after the screen was off for over a minute: was the car switched off at a home?
                if (lastOnWall != 0L && wall - lastOnWall > 60_000L) {
                    val la = lastLat
                    val lo = lastLon
                    if (la != null && lo != null && homeAt(la, lo) != null) endedAtHome = true
                }
                lastOnWall = wall
                if (lat != null && lon != null) {
                    lastLat = lat
                    lastLon = lon
                }
                running(el, engineRunning, moving)
            }
        }
        if (justOff) save() else saveSoon()
    }

    private fun running(el: Long, engineRunning: Boolean, moving: Boolean) {
        run {
            if (moving) lastMoveEl = el
            val dt = if (lastTickEl == 0L) 0L else (el - lastTickEl).coerceIn(0L, 5_000L)
            lastTickEl = el
            // Short stops (lights, traffic) still count as driving time.
            val driving = engineRunning || moving || (lastMoveEl != 0L && el - lastMoveEl < 120_000L)
            if (driving) {
                touch()
                if (dt > 0) {
                    drive = drive.copy(ms = drive.ms + dt)
                    since = since.copy(ms = since.ms + dt)
                }
            }
        }
    }

    fun addGpsKm(km: Double) {
        if (km <= 0) return
        synchronized(lock) {
            lastGpsEl = SystemClock.elapsedRealtime()
            addKm(km)
        }
    }

    /** Distance from the car's own speed; only used while GPS isn't counting (tunnels, car parks, no fix). */
    fun addCarKm(km: Double) {
        if (km <= 0) return
        synchronized(lock) {
            if (SystemClock.elapsedRealtime() - lastGpsEl < 3_000L) return
            addKm(km)
        }
    }

    private fun addKm(km: Double) {
        touch()
        val noFuel = SystemClock.elapsedRealtime() - lastFuelEl > 5_000L
        val nf = if (noFuel) km else 0.0
        drive = drive.copy(km = drive.km + km, kmNoFuel = drive.kmNoFuel + nf)
        since = since.copy(km = since.km + km, kmNoFuel = since.kmNoFuel + nf)
        segKm += km
        segKmNoFuel += nf
    }

    /** Fuel measured from engine data (litres, before correction). */
    fun addFuel(litres: Double) {
        synchronized(lock) {
            lastFuelEl = SystemClock.elapsedRealtime()
            if (litres <= 0) return
            touch()
            drive = drive.copy(raw = drive.raw + litres)
            since = since.copy(raw = since.raw + litres)
            segRaw += litres
        }
    }

    /** Called whenever the car is being driven. Decides whether this continues the drive or starts a new one. */
    private fun touch() {
        val wall = System.currentTimeMillis()
        val gap = wall - lastActiveWall
        when {
            lastActiveWall == 0L -> drive = Trip(wall)
            drive.isEmpty && gap > 60_000L -> drive = Trip(wall) // Nothing driven yet (e.g. after New drive): start the clock now.
            endedAtHome || gap > STOP_LIMIT -> startNew(wall)
            gap >= 3 * 60_000L -> drive = drive.copy(stops = drive.stops + 1, stopMs = drive.stopMs + gap)
        }
        endedAtHome = false
        lastActiveWall = wall
    }

    private fun startNew(wall: Long) {
        val d = drive
        if (!d.isEmpty) previous = d.copy(endedAt = if (lastActiveWall != 0L) lastActiveWall else wall)
        drive = Trip(wall)
    }

    fun homeAt(lat: Double, lon: Double): Home? = homes.firstOrNull { it.metresTo(lat, lon) <= HOME_RADIUS_M }

    // ---------- Drive and home changes ----------

    fun newDrive() {
        synchronized(lock) {
            val wall = System.currentTimeMillis()
            startNew(wall)
            lastActiveWall = wall
            endedAtHome = false
        }
        save()
        onChanged()
    }

    /** Joins the previous drive to this one, as if the drive had never been split. */
    fun joinPrevious() {
        synchronized(lock) {
            val p = previous ?: return
            val d = drive
            val gap = if (p.endedAt > 0) (d.startedAt - p.endedAt).coerceAtLeast(0L) else 0L
            val counted = gap >= 60_000L
            drive = Trip(
                startedAt = p.startedAt,
                km = p.km + d.km,
                ms = p.ms + d.ms,
                raw = p.raw + d.raw,
                kmNoFuel = p.kmNoFuel + d.kmNoFuel,
                stops = p.stops + d.stops + if (counted) 1 else 0,
                stopMs = p.stopMs + d.stopMs + if (counted) gap else 0L,
            )
            previous = null
        }
        save()
        onChanged()
    }

    fun addHome(name: String, lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        val clean = name.trim().ifEmpty { "Home ${homes.size + 1}" }
        homes.add(Home(now, clean, lat, lon, now))
        fresh = false
        save()
        onChanged()
    }

    fun removeHome(id: Long) {
        homes.removeAll { it.id == id }
        save()
        onChanged()
    }

    // ---------- Results ----------

    /** Full-to-full consumption segments, oldest first. */
    fun segments(): List<TankSegment> {
        val out = mutableListOf<TankSegment>()
        var acc = 0.0
        var prevFull: FillUp? = null
        for (f in fillUps.sortedBy { it.at }) {
            acc += f.litres
            if (f.full) {
                val pf = prevFull
                val km = if (pf != null) f.odo - pf.odo else 0.0
                if (pf != null && km >= 20) out.add(TankSegment(f.at, acc, km))
                prevFull = f
                acc = 0.0
            }
        }
        return out
    }

    /** Real consumption from fill-ups (L/100 km), over the last 10 tanks. */
    fun realPer100(): Double? {
        val s = segments().takeLast(10)
        val km = s.sumOf { it.km }
        if (km < 50) return null
        return s.sumOf { it.litres } / km * 100.0
    }

    /** How far engine-data fuel is from the pump, from the last 5 full tanks the adapter covered. */
    fun correction(): Double {
        val segs = segments().associateBy { it.endAt }
        val pairs = fillUps.sortedBy { it.at }
            .mapNotNull { f -> val s = segs[f.at]; val r = f.segRaw; if (s != null && r != null && r > 3) s.litres to r else null }
            .takeLast(5)
        if (pairs.isEmpty()) return 1.0
        return (pairs.sumOf { it.first } / pairs.sumOf { it.second }).coerceIn(0.6, 1.6)
    }

    /** True once at least one full tank has been used to correct the engine-data estimate. */
    fun corrected(): Boolean {
        val ends = segments().map { it.endAt }.toSet()
        return fillUps.any { it.at in ends && (it.segRaw ?: 0.0) > 3 }
    }

    /** Fuel used on a trip, or null when there's no way to know yet. */
    fun litres(t: Trip): Double? {
        val measured = t.raw * correction()
        if (t.kmNoFuel < 0.3) return measured
        val rate = realPer100() ?: return null
        return measured + t.kmNoFuel * rate / 100.0
    }

    /** Spend and litres over the last 30 days. */
    fun last30(now: Long): Pair<Double, Double> {
        val from = now - 30L * 86_400_000L
        val recent = fillUps.filter { it.at >= from }
        return recent.sumOf { it.total } to recent.sumOf { it.litres }
    }

    // ---------- Changes ----------

    fun selectFuel(id: String) {
        if (id !in Fuel.ids) return
        fuel = id
        save()
    }

    fun setPrice(id: String, v: Double) {
        if (v <= 0 || v > 100) return
        prices = prices + (id to v)
        save()
    }

    fun addFillUp(litres: Double, price: Double, full: Boolean, odo: Double) {
        if (litres <= 0) return
        synchronized(lock) {
            val covered = segKm >= 30 && segKmNoFuel <= segKm * 0.1 && segRaw > 3
            val f = FillUp(
                at = System.currentTimeMillis(),
                litres = litres,
                price = price,
                fuel = fuel,
                full = full,
                odo = odo,
                segRaw = if (full && covered) segRaw else null,
            )
            fillUps.add(0, f)
            if (full) {
                segRaw = 0.0
                segKm = 0.0
                segKmNoFuel = 0.0
            }
            if (price > 0) prices = prices + (fuel to price)
        }
        fresh = false
        save()
        onChanged()
    }

    fun deleteFillUp(at: Long) {
        fillUps.removeAll { it.at == at }
        fresh = false
        save()
        onChanged()
    }

    fun resetSince() {
        synchronized(lock) {
            since = Trip(System.currentTimeMillis())
        }
        fresh = false
        save()
        onChanged()
    }

    // ---------- Saving ----------

    private fun saveSoon() {
        if (SystemClock.elapsedRealtime() - lastSave > 30_000L) save()
    }

    fun save() {
        lastSave = SystemClock.elapsedRealtime()
        val json = synchronized(lock) { toJson() }
        p.edit().putString("data", json.toString()).apply()
    }

    /** On a fresh install, takes the trips and fill-ups from the backup file. */
    fun restore(j: JSONObject) {
        if (!fresh) return
        synchronized(lock) { load(j) }
        fresh = false
        save()
    }

    fun toJson(): JSONObject {
        val pr = JSONObject()
        prices.forEach { (k, v) -> pr.put(k, v) }
        val fills = JSONArray()
        fillUps.forEach {
            fills.put(
                JSONObject()
                    .put("at", it.at)
                    .put("litres", it.litres)
                    .put("price", it.price)
                    .put("fuel", it.fuel)
                    .put("full", it.full)
                    .put("odo", it.odo)
                    .put("segRaw", it.segRaw ?: JSONObject.NULL),
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("fuel", fuel)
            .put("prices", pr)
            .put("drive", drive.toJson())
            .put("since", since.toJson())
            .put("segRaw", segRaw)
            .put("segKm", segKm)
            .put("segKmNoFuel", segKmNoFuel)
            .put("lastActive", lastActiveWall)
            .put("lastOn", lastOnWall)
            .put("endedAtHome", endedAtHome)
            .put("fillUps", fills)
            .put("homes", JSONArray().also { a -> homes.forEach { a.put(it.toJson()) } })
            .also { j ->
                previous?.let { j.put("previous", it.toJson()) }
                val la = lastLat
                val lo = lastLon
                if (la != null && lo != null) j.put("lastLat", la).put("lastLon", lo)
            }
    }

    private fun load(j: JSONObject) {
        val now = System.currentTimeMillis()
        fuel = j.optString("fuel", "91").takeIf { it in Fuel.ids } ?: "91"
        val pr = j.optJSONObject("prices")
        prices = Fuel.ids.associateWith { id -> pr?.optDouble(id)?.takeIf { !it.isNaN() && it > 0 } ?: Fuel.defaultPrices.getValue(id) }
        drive = Trip.from(j.optJSONObject("drive"), now)
        since = Trip.from(j.optJSONObject("since"), now)
        segRaw = j.optDouble("segRaw", 0.0)
        segKm = j.optDouble("segKm", 0.0)
        segKmNoFuel = j.optDouble("segKmNoFuel", 0.0)
        lastActiveWall = j.optLong("lastActive", 0L)
        lastOnWall = j.optLong("lastOn", 0L)
        endedAtHome = j.optBoolean("endedAtHome", false)
        previous = j.optJSONObject("previous")?.let { Trip.from(it, now) }
        lastLat = if (j.has("lastLat")) j.optDouble("lastLat") else null
        lastLon = if (j.has("lastLon")) j.optDouble("lastLon") else null
        homes.clear()
        j.optJSONArray("homes")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                homes.add(Home(o.getLong("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"), o.optLong("savedAt", 0L)))
            }
        }
        fillUps.clear()
        val a = j.optJSONArray("fillUps")
        val list = mutableListOf<FillUp>()
        if (a != null) {
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                list.add(
                    FillUp(
                        at = o.getLong("at"),
                        litres = o.getDouble("litres"),
                        price = o.optDouble("price", 0.0),
                        fuel = o.optString("fuel", "91"),
                        full = o.optBoolean("full", true),
                        odo = o.optDouble("odo", 0.0),
                        segRaw = if (o.isNull("segRaw")) null else o.optDouble("segRaw"),
                    ),
                )
            }
        }
        fillUps.addAll(list.sortedByDescending { it.at })
    }
}
