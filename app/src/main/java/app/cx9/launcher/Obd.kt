package app.cx9.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

enum class ObdStatus { NoAdapter, NeedsPermission, Connecting, NoCar, Connected }

/**
 * Talks to an ELM327 OBD-II adapter plugged into the screen's USB port
 * (CH340, FTDI, CP210x and PL2303 chips all work through usb-serial-for-android).
 */
class ObdManager(private val ctx: Context, private val service: ServiceStore, private val trips: TripStore) {
    var status by mutableStateOf(ObdStatus.NoAdapter)
        private set
    var rpm by mutableStateOf<Int?>(null)
        private set
    var speed by mutableStateOf<Int?>(null)
        private set
    var coolant by mutableStateOf<Int?>(null)
        private set
    var intake by mutableStateOf<Int?>(null)
        private set
    var boostPsi by mutableStateOf<Double?>(null)
        private set
    var peakBoostPsi by mutableStateOf<Double?>(null)
        private set
    var stft by mutableStateOf<Double?>(null)
        private set
    var ltft by mutableStateOf<Double?>(null)
        private set
    var volts by mutableStateOf<Double?>(null)
        private set

    /** Stored trouble codes; null until they've been read once. */
    var codes by mutableStateOf<List<String>?>(null)
        private set
    var pending by mutableStateOf<List<String>>(emptyList())
        private set
    var sinceClearedKm by mutableStateOf<Int?>(null)
        private set
    var codesCheckedAt by mutableLongStateOf(0L)
        private set
    var supported by mutableStateOf<Set<Int>>(emptySet())
        private set

    /** True while the Car health page is open, so every reading is polled. */
    @Volatile
    var detailed = false

    /** True while the home screen app is in front; polling slows down a little otherwise. */
    @Volatile
    private var visible = false
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val io = Mutex()
    private var port: UsbSerialPort? = null
    private var askedPermission = false
    private var baro: Int? = null
    private var cycle = 0
    private var lastSpeedAt = 0L
    private var lastMovingAt = 0L
    private var lastDistanceRead = 0L
    private var lastRpmAt = 0L
    private var lastSpeedSample = 0L
    private var lastFuelSample = 0L
    private var lambda: Double? = null

    /** Starts (or keeps) talking to the adapter. It keeps going in the background for the trip computer. */
    fun resume() {
        visible = true
        if (job?.isActive != true) job = scope.launch { loop() }
    }

    fun pause() {
        visible = false
    }

    fun askPermissionAgain() {
        askedPermission = false
    }

    /** Speed from the car itself, if the adapter is connected and the reading is fresh. */
    fun carSpeed(): Int? {
        val t = SystemClock.elapsedRealtime()
        return if (status == ObdStatus.Connected && t - lastSpeedAt < 3_000) speed else null
    }

    fun carMoving(): Boolean {
        val v = carSpeed() ?: return false
        return v >= 5 || SystemClock.elapsedRealtime() - lastMovingAt < 30_000
    }

    fun engineRunning(): Boolean =
        status == ObdStatus.Connected && (rpm ?: 0) > 400 && SystemClock.elapsedRealtime() - lastRpmAt < 3_000

    private suspend fun loop() {
        while (currentCoroutineContext().isActive) {
            try {
                if (port == null) {
                    if (!connect()) {
                        delay(3_000)
                        continue
                    }
                }
                poll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                close()
                status = ObdStatus.NoAdapter
                delay(2_000)
            }
            if (status != ObdStatus.Connected) {
                lastSpeedSample = 0L
                lastFuelSample = 0L
            }
        }
    }

    private fun requestPermission(usb: UsbManager, device: UsbDevice) {
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent("app.cx9.launcher.USB_PERMISSION").setPackage(ctx.packageName), flags)
        usb.requestPermission(device, pi)
    }

    private suspend fun connect(): Boolean {
        val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
        val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usb).firstOrNull()
        if (driver == null) {
            status = ObdStatus.NoAdapter
            askedPermission = false
            return false
        }
        if (!usb.hasPermission(driver.device)) {
            status = ObdStatus.NeedsPermission
            if (!askedPermission) {
                askedPermission = true
                requestPermission(usb, driver.device)
            }
            return false
        }
        status = ObdStatus.Connecting
        val connection = usb.openDevice(driver.device) ?: return false
        val p = driver.ports.firstOrNull() ?: return false
        p.open(connection)
        port = p
        for (baud in listOf(38400, 115200, 9600)) {
            p.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            val r = send("ATZ", 2_500)
            if (r.contains("ELM", ignoreCase = true)) {
                for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0")) send(c, 1_500)
                identifyCar()
                return true
            }
        }
        close()
        return false
    }

    /** Asks the car which readings it supports. With the ignition off, nothing answers. */
    private suspend fun identifyCar() {
        val pids = HashSet<Int>()
        var base = 0
        while (base <= 0xA0) {
            val d = pid(base, 6_000) ?: break
            if (d.size < 4) break
            for (i in 0 until 32) {
                if ((d[i / 8] shr (7 - i % 8)) and 1 == 1) pids.add(base + i + 1)
            }
            if (!pids.contains(base + 0x20)) break
            base += 0x20
        }
        supported = pids
        status = if (pids.isEmpty()) ObdStatus.NoCar else ObdStatus.Connected
        if (pids.isNotEmpty()) {
            baro = if (0x33 in pids) pid(0x33)?.getOrNull(0) else null
            readCodes()
            readDistance()
        }
    }

    private suspend fun poll() {
        if (status == ObdStatus.NoCar) {
            delay(5_000)
            identifyCar()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val sp = supported
        val detailed = this.detailed && visible
        pid(0x0D)?.getOrNull(0)?.let {
            speed = it
            lastSpeedAt = now
            if (it >= 5) lastMovingAt = now
            // The car's own speed fills distance gaps when GPS has no fix.
            if (lastSpeedSample != 0L) {
                val dt = (now - lastSpeedSample).coerceAtMost(5_000L)
                trips.addCarKm(it * dt / 3_600_000.0)
            }
            lastSpeedSample = now
        }
        pid(0x0C)?.takeIf { it.size >= 2 }?.let {
            rpm = (it[0] * 256 + it[1]) / 4
            lastRpmAt = now
        }
        fuelRate(sp)?.let { lph ->
            val dt = if (lastFuelSample != 0L) (now - lastFuelSample).coerceAtMost(5_000L) else 0L
            trips.addFuel(lph * dt / 3_600_000.0)
            lastFuelSample = now
        }
        if (detailed || cycle % 25 == 0) {
            if (0x05 in sp) pid(0x05)?.getOrNull(0)?.let { coolant = it - 40 }
            volts = readVolts()
        }
        if (detailed) {
            if (0x0F in sp) pid(0x0F)?.getOrNull(0)?.let { intake = it - 40 }
            if (0x0B in sp) {
                pid(0x0B)?.getOrNull(0)?.let { map ->
                    val psi = (map - (baro ?: 101)) * 0.145038
                    boostPsi = psi
                    if (psi > (peakBoostPsi ?: 0.0)) peakBoostPsi = psi
                }
            }
            if (0x06 in sp) pid(0x06)?.getOrNull(0)?.let { stft = (it - 128) * 100.0 / 128 }
            if (0x07 in sp) pid(0x07)?.getOrNull(0)?.let { ltft = (it - 128) * 100.0 / 128 }
        }
        if (now - codesCheckedAt > 60_000) readCodes()
        if (now - lastDistanceRead > 30_000) readDistance()
        cycle++
        delay(if (detailed) 150 else 400)
    }

    /**
     * Fuel flow in litres per hour: the engine's own fuel-rate reading if it has one, otherwise worked out
     * from the air flow (MAF) and the air-fuel ratio, or from manifold pressure as a last resort.
     * The fill-ups correct whatever error is left.
     */
    private suspend fun fuelRate(sp: Set<Int>): Double? {
        if (0x5E in sp) {
            pid(0x5E)?.takeIf { it.size >= 2 }?.let { return (it[0] * 256 + it[1]) / 20.0 }
        }
        val grams: Double = when {
            0x10 in sp -> pid(0x10)?.takeIf { it.size >= 2 }?.let { (it[0] * 256 + it[1]) / 100.0 } ?: return null
            0x0B in sp && 0x0F in sp -> {
                val map = pid(0x0B)?.getOrNull(0) ?: return null
                val iat = pid(0x0F)?.getOrNull(0)?.minus(40) ?: return null
                val r = rpm ?: return null
                // Speed-density: 2.5 L engine, about 85% volumetric efficiency.
                val imap = r * map / (iat + 273.15) / 2.0
                imap / 60.0 * 0.85 * 2.488 * 28.97 / 8.314
            }
            else -> return null
        }
        if (0x44 in sp && cycle % 2 == 0) {
            pid(0x44)?.takeIf { it.size >= 2 }?.let { lambda = (it[0] * 256 + it[1]) * 2.0 / 65536.0 }
        }
        val lam = lambda
        val ratio = when {
            lam == null || lam < 0.6 -> 1.0
            lam > 1.5 -> return 0.0 // Fuel cut while coasting.
            else -> lam
        }
        // Grams of air per second → grams of fuel (stoichiometric 14.7:1) → litres (petrol ≈ 745 g/L) per hour.
        return grams / (14.7 * ratio) / 745.0 * 3_600.0
    }

    private suspend fun readVolts(): Double? {
        val r = send("ATRV", 1_000)
        return Regex("""(\d+(\.\d+)?)\s*V""").find(r)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private suspend fun readDistance() {
        lastDistanceRead = SystemClock.elapsedRealtime()
        val sp = supported
        if (0x31 in sp) {
            pid(0x31)?.takeIf { it.size >= 2 }?.let {
                val km = it[0] * 256 + it[1]
                sinceClearedKm = km
                if (0xA6 !in sp) service.addCarDistance(km)
            }
        }
        if (0xA6 in sp) {
            pid(0xA6)?.takeIf { it.size >= 4 }?.let {
                val raw = (it[0].toLong() shl 24) or (it[1].toLong() shl 16) or (it[2].toLong() shl 8) or it[3].toLong()
                if (raw > 0) service.setOdometerFromCar(raw / 10.0)
            }
        }
    }

    private suspend fun readCodes() {
        codesCheckedAt = SystemClock.elapsedRealtime()
        parseDtcs(send("03", 4_000), "43")?.let { codes = it }
        parseDtcs(send("07", 4_000), "47")?.let { pending = it }
    }

    /** Clears stored codes (mode 04). Returns true if the car confirmed. */
    suspend fun clearCodes(): Boolean = withContext(Dispatchers.IO) {
        try {
            val ok = send("04", 5_000).contains("44")
            if (ok) {
                peakBoostPsi = null
                readCodes()
                readDistance()
            }
            ok
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun pid(n: Int, timeout: Long = 1_200): IntArray? {
        val hex = String.format(Locale.US, "%02X", n)
        return dataAfter(send("01$hex", timeout), "41$hex")
    }

    private fun isHex(s: String) = s.isNotEmpty() && s.all { it.isDigit() || it in 'A'..'F' }

    private fun dataAfter(resp: String, prefix: String): IntArray? {
        for (raw in resp.lines()) {
            var line = raw.replace(" ", "").uppercase()
            if (line.length > 2 && line[1] == ':') line = line.substring(2)
            val i = line.indexOf(prefix)
            if (i < 0) continue
            val hex = line.substring(i + prefix.length)
            if (!isHex(hex) || hex.length % 2 != 0) continue
            return IntArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16) }
        }
        return null
    }

    /** Reads mode 03/07 replies, single-frame or multi-frame, from one or more modules. */
    private fun parseDtcs(resp: String, prefix: String): List<String>? {
        val lines = resp.uppercase().lines().map { it.replace(" ", "") }.filter { it.isNotEmpty() }
        val hasReply = lines.any { it.contains(prefix) }
        if (!hasReply) return if (resp.contains("NO DATA", ignoreCase = true)) emptyList() else null
        val segments = mutableListOf<String>()
        var multi = StringBuilder()
        for (l in lines) {
            if (l.length > 2 && l[1] == ':' && isHex(l.substring(2))) {
                if (l[0] == '0' && multi.isNotEmpty()) {
                    segments.add(multi.toString())
                    multi = StringBuilder()
                }
                multi.append(l.substring(2))
            } else if (l.startsWith(prefix) && isHex(l)) {
                segments.add(l)
            }
        }
        if (multi.isNotEmpty()) segments.add(multi.toString())
        val found = LinkedHashSet<String>()
        for (seg in segments) {
            val k = seg.indexOf(prefix)
            if (k < 0) continue
            val bytes = seg.substring(k + 2).chunked(2).filter { it.length == 2 }.mapNotNull { it.toIntOrNull(16) }
            // On CAN cars the first byte is how many codes follow.
            val data = if (bytes.size % 2 == 1 && bytes.isNotEmpty() && bytes.size >= 1 + bytes[0] * 2) bytes.drop(1) else bytes
            for (q in 0 until data.size / 2) {
                val a = data[q * 2]
                val b = data[q * 2 + 1]
                if (a == 0 && b == 0) continue
                val letter = "PCBU"[a shr 6]
                found.add(String.format(Locale.US, "%c%d%X%02X", letter, (a shr 4) and 3, a and 0xF, b))
            }
        }
        return found.toList()
    }

    private suspend fun send(cmd: String, timeout: Long = 1_200): String = io.withLock {
        val p = port ?: throw IOException("Adapter not open")
        p.write((cmd + "\r").toByteArray(Charsets.US_ASCII), 500)
        val sb = StringBuilder()
        val buf = ByteArray(256)
        val end = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < end) {
            val n = p.read(buf, 100)
            if (n > 0) {
                sb.append(String(buf, 0, n, Charsets.US_ASCII))
                if (sb.indexOf(">") >= 0) break
            }
        }
        sb.toString()
            .replace(">", "")
            .replace("SEARCHING...", "")
            .replace("\r", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(cmd, ignoreCase = true) }
            .joinToString("\n")
    }

    private fun close() {
        try {
            port?.close()
        } catch (e: Exception) {
        }
        port = null
    }
}
