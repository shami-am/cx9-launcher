package app.cx9.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Handler
import android.os.PowerManager
import android.provider.Settings
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.Ch34xSerialDriver
import com.hoho.android.usbserial.driver.Cp21xxSerialDriver
import com.hoho.android.usbserial.driver.FtdiSerialDriver
import com.hoho.android.usbserial.driver.ProbeTable
import com.hoho.android.usbserial.driver.ProlificSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialDriver
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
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
import kotlin.math.roundToInt

enum class ObdStatus { NoAdapter, UsbAsleep, NeedsPermission, Connecting, NotAnswering, NoCar, Connected }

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

    /** Recent connection events, newest last, shown in the adapter window. */
    val events = mutableStateListOf<String>()

    /** The USB chip, e.g. "CH340 · 1A86:7523". */
    var chip by mutableStateOf<String?>(null)
        private set

    /** Every USB device the screen can see right now, e.g. "1A86:7523 USB Serial" or "None". */
    var usbSeen by mutableStateOf("—")
        private set
    private var lastUsbLogged: String? = null

    /** What the adapter calls itself and the speed it talks at, e.g. "ELM327 v1.5 · 38400 baud". */
    var elm by mutableStateOf<String?>(null)
        private set

    /** How the car talks, e.g. "ISO 15765-4 (CAN 11/500)". */
    var protocol by mutableStateOf<String?>(null)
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
    private var askedFor: Int? = null
    private val poke = Channel<Unit>(Channel.CONFLATED)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var reconnect = false
    private var screenOffAt = 0L
    private var screenOnAt = 0L

    // Whether an adapter has been seen since the screen last fully started. The screen's USB port
    // sometimes doesn't come back after sleep mode; then only a restart brings the adapter back.
    private val prefs = ctx.getSharedPreferences("cx9_obd", Context.MODE_PRIVATE)
    private val boot = bootId()

    @Volatile
    private var adapterThisBoot = prefs.getString("adapterBoot", null) == boot
    private var lastLoopAt = 0L
    private var silent = 0
    private var noPrompt = 0
    private var lateReply = false
    private var baro: Int? = null
    private var cycle = 0
    private var lastSpeedAt = 0L
    private var lastMovingAt = 0L
    private var lastDistanceRead = 0L
    private var lastDistanceOk = 0L

    // Mazda's own odometer request (22 DD01 to the engine computer): null = not tried yet on this connection.
    private var odoWorks: Boolean? = null
    private var odoMisses = 0

    /** Tyre pressures (psi) and temperatures (°C) for sensors 1-4; the last readings are kept between drives. */
    var tyrePsi by mutableStateOf<List<Double?>>(listOf(null, null, null, null))
        private set
    var tyreTemp by mutableStateOf<List<Int?>>(listOf(null, null, null, null))
        private set

    /** When the tyre readings were taken (wall clock), 0 if never. */
    var tyresAt by mutableLongStateOf(0L)
        private set

    /** Which sensor (0-3) is on the front left, front right, rear left and rear right wheel. */
    var tyreMap by mutableStateOf(listOf(0, 1, 2, 3))
        private set
    private var tyresWork: Boolean? = null

    /** Transmission fluid temperature (°C). */
    var atf by mutableStateOf<Double?>(null)
        private set

    /** True once the transmission didn't answer the temperature request on this connection. */
    val atfUnavailable: Boolean get() = atfWorks == false

    /** Engine oil temperature (°C), if the car shares it. */
    var oilTemp by mutableStateOf<Int?>(null)
        private set
    private var atfWorks: Boolean? = null
    private var atfMisses = 0
    private var oilWorks: Boolean? = null
    private var lastHeatRead = 0L
    private var engineOnSince = 0L
    private var atfLogged = false
    private var atfOdd = 0
    private var tyreMisses = 0
    private var lastTyreRead = 0L

    // How the transmission temperature is scaled. CX-9 owners' ScanGauge/Torque code is (A*256+B)*9/80+32 °F,
    // which is ÷16 in °C; ÷80 (seen in one forum post) is kept only as a fallback if ÷16 gives impossible numbers.
    private var atfDiv = 16
    private var protoNum: String? = null
    private var lastRpmAt = 0L
    private var lastSpeedSample = 0L
    private var lastFuelSample = 0L
    private var lambda: Double? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    log("USB device unplugged")
                    askedFor = null
                    reconnect = true
                    // Unplugged by hand while the screen was on (not part of going to sleep or waking up).
                    val power = c.getSystemService(Context.POWER_SERVICE) as PowerManager
                    if (power.isInteractive && SystemClock.elapsedRealtime() - screenOnAt > 15_000L) setAdapterThisBoot(false)
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    log("USB device plugged in")
                    askedFor = null
                }
                Intent.ACTION_SCREEN_OFF -> screenOffAt = SystemClock.elapsedRealtime()
                Intent.ACTION_SCREEN_ON -> {
                    screenOnAt = SystemClock.elapsedRealtime()
                    // After the car has been off, start the adapter again from scratch.
                    if (screenOffAt != 0L && SystemClock.elapsedRealtime() - screenOffAt > 20_000L && port != null) {
                        log("Screen back on: reconnecting")
                        reconnect = true
                    }
                }
                PERMISSION -> {
                    val ok = i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    log(if (ok) "USB access allowed" else "USB access not allowed")
                }
            }
            poke.trySend(Unit)
        }
    }

    init {
        loadTyres()
        atfDiv = prefs.getInt("atfDiv", 0).takeIf { it == 16 || it == 80 } ?: 16
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PERMISSION)
        }
        try {
            ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
        }
    }

    /** Starts (or keeps) talking to the adapter. It keeps going in the background for the trip computer. */
    fun resume() {
        visible = true
        if (job?.isActive != true) job = scope.launch { loop() }
        poke.trySend(Unit)
    }

    /** Closes the adapter and starts again from scratch. */
    fun reconnectNow() {
        log("Reconnect tapped")
        lastUsbLogged = null
        askedFor = null
        reconnect = true
        if (job?.isActive != true) job = scope.launch { loop() }
        poke.trySend(Unit)
    }

    private fun log(msg: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "   " + msg
        main.post {
            events.add(line)
            while (events.size > 40) events.removeAt(0)
        }
    }

    fun pause() {
        visible = false
    }

    fun askPermissionAgain() {
        askedFor = null
        poke.trySend(Unit)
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
        var failures = 0
        while (currentCoroutineContext().isActive) {
            // A long gap means the screen was asleep (car off): the old connection can't be trusted.
            val t = SystemClock.elapsedRealtime()
            if (lastLoopAt != 0L && t - lastLoopAt > 30_000L && port != null) {
                log("Woke up after ${(t - lastLoopAt) / 1000} s: reconnecting")
                reconnect = true
            }
            lastLoopAt = t
            try {
                if (reconnect) {
                    reconnect = false
                    close()
                }
                if (port == null) {
                    if (connect()) {
                        failures = 0
                    } else {
                        failures++
                        rest(if (failures < 10) 3_000L else 10_000L)
                        continue
                    }
                }
                poll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Connection lost: " + (e.message ?: e.javaClass.simpleName))
                close()
                status = ObdStatus.Connecting
                rest(2_000L)
            }
            if (status != ObdStatus.Connected) {
                lastSpeedSample = 0L
                lastFuelSample = 0L
            }
        }
    }

    /** Waits, but wakes up early when something happens (USB plugged in, screen on, Reconnect). */
    private suspend fun rest(ms: Long) {
        withTimeoutOrNull(ms) { poke.receive() }
    }

    private fun requestPermission(usb: UsbManager, device: UsbDevice) {
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(PERMISSION).setPackage(ctx.packageName), flags)
        log("Asking for USB access")
        usb.requestPermission(device, pi)
    }

    private fun setAdapterThisBoot(on: Boolean) {
        adapterThisBoot = on
        prefs.edit().putString("adapterBoot", if (on) boot else null).apply()
    }

    /** Identifies this power-up of the screen, so a full restart is told apart from waking from sleep. */
    private fun bootId(): String {
        val count = try {
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT)
        } catch (e: Exception) {
            -1
        }
        if (count >= 0) return "count:$count"
        // Fallback: when the screen started, to the nearest 10 minutes.
        return "since:" + (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 600_000L
    }

    private fun describe(d: UsbDevice): String {
        val name = try {
            d.productName
        } catch (e: Exception) {
            null
        }
        return String.format(Locale.US, "%04X:%04X", d.vendorId, d.productId) + (name?.let { " $it" } ?: "")
    }

    /** Serial chips with IDs the standard list doesn't know, matched by maker. */
    private fun fallbackDriver(usb: UsbManager, devices: List<UsbDevice>): UsbSerialDriver? {
        val table = ProbeTable()
        var any = false
        for (d in devices) {
            val cls: Class<out UsbSerialDriver>? = when (d.vendorId) {
                0x1A86 -> Ch34xSerialDriver::class.java
                0x0403 -> FtdiSerialDriver::class.java
                0x10C4 -> Cp21xxSerialDriver::class.java
                0x067B -> ProlificSerialDriver::class.java
                else -> null
            }
            if (cls != null) {
                table.addProduct(d.vendorId, d.productId, cls)
                any = true
            }
        }
        if (!any) return null
        val driver = UsbSerialProber(table).findAllDrivers(usb).firstOrNull()
        if (driver != null) log("Using ${chipName(driver)} for ${describe(driver.device)}")
        return driver
    }

    private fun chipName(d: UsbSerialDriver): String {
        val n = d.javaClass.simpleName
        return when {
            n.startsWith("Ch34") -> "CH340"
            n.startsWith("Ftdi") -> "FTDI"
            n.startsWith("Cp21") -> "CP210x"
            n.startsWith("Prolific") -> "PL2303"
            else -> n.removeSuffix("SerialDriver")
        }
    }

    private suspend fun connect(): Boolean {
        val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
        val devices = usb.deviceList.values.toList()
        usbSeen = if (devices.isEmpty()) "None" else devices.joinToString(", ") { describe(it) }
        if (usbSeen != lastUsbLogged) {
            lastUsbLogged = usbSeen
            log("USB devices the screen sees: $usbSeen")
        }
        val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usb).firstOrNull()
            ?: fallbackDriver(usb, devices)
        if (driver == null) {
            chip = null
            askedFor = null
            if (adapterThisBoot) {
                // It was working before the screen slept, and now the screen can't see it.
                if (status != ObdStatus.UsbAsleep) log("The screen's USB port didn't come back after sleep. Restart the screen.")
                status = ObdStatus.UsbAsleep
            } else {
                if (status != ObdStatus.NoAdapter) log("No adapter found on USB")
                status = ObdStatus.NoAdapter
            }
            return false
        }
        if (!adapterThisBoot) setAdapterThisBoot(true)
        val dev = driver.device
        chip = chipName(driver) + String.format(Locale.US, " · %04X:%04X", dev.vendorId, dev.productId)
        if (!usb.hasPermission(dev)) {
            if (status != ObdStatus.NeedsPermission) log("Found ${chipName(driver)}, waiting for USB access")
            status = ObdStatus.NeedsPermission
            // A replugged or re-woken adapter is a new device to Android, so ask again for it.
            if (askedFor != dev.deviceId) {
                askedFor = dev.deviceId
                requestPermission(usb, dev)
            }
            return false
        }
        status = ObdStatus.Connecting
        val connection = usb.openDevice(dev)
        if (connection == null) {
            log("Android couldn't open the USB adapter")
            status = ObdStatus.NotAnswering
            return false
        }
        val p = driver.ports.firstOrNull()
        if (p == null) {
            connection.close()
            return false
        }
        try {
            p.open(connection)
        } catch (e: Exception) {
            try {
                connection.close()
            } catch (x: Exception) {
            }
            log("Couldn't open the USB adapter: " + (e.message ?: e.javaClass.simpleName))
            status = ObdStatus.NotAnswering
            return false
        }
        port = p
        try {
            p.setDTR(true)
            p.setRTS(true)
        } catch (e: Exception) {
        }
        for (baud in listOf(38400, 115200, 9600, 57600)) {
            p.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            // Clear anything half-sent or left over from before the car was switched off.
            raw("\r")
            delay(200)
            drain()
            var r = send("ATZ", 3_000)
            if (!r.contains("ELM", ignoreCase = true)) r = send("ATI", 1_500)
            if (r.contains("ELM", ignoreCase = true)) {
                val name = r.lines().firstOrNull { it.contains("ELM", ignoreCase = true) }?.trim() ?: "ELM327"
                elm = "$name · $baud baud"
                log("Adapter answered: $name at $baud baud")
                for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0")) send(c, 1_500)
                noPrompt = 0
                silent = 0
                identifyCar()
                return true
            }
        }
        log("The adapter didn't answer at any speed")
        close()
        status = ObdStatus.NotAnswering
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
        val was = status
        status = if (pids.isEmpty()) ObdStatus.NoCar else ObdStatus.Connected
        if (pids.isEmpty() && was != ObdStatus.NoCar) log("No answer from the car (ignition off?)")
        if (pids.isNotEmpty()) {
            log("Car answered: ${pids.size} readings available")
            protocol = send("ATDP", 1_500).lines().firstOrNull()?.removePrefix("AUTO, ")?.trim()
            protoNum = send("ATDPN", 1_000).lines().firstOrNull()?.trim()?.removePrefix("A")?.takeIf { it.length == 1 }
            silent = 0
            baro = if (0x33 in pids) pid(0x33)?.getOrNull(0) else null
            readCodes()
            readDistance()
        }
    }

    private suspend fun poll() {
        if (noPrompt >= 4) throw IOException("The adapter stopped answering")
        if (status == ObdStatus.NoCar) {
            delay(5_000)
            identifyCar()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val sp = supported
        val detailed = this.detailed && visible
        var heard = false
        pid(0x0D)?.getOrNull(0)?.let {
            heard = true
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
            heard = true
            rpm = (it[0] * 256 + it[1]) / 4
            lastRpmAt = now
            if ((rpm ?: 0) > 400) {
                if (engineOnSince == 0L) engineOnSince = now
            } else {
                engineOnSince = 0L
            }
        }
        // Several rounds without an answer: the ignition was switched off.
        silent = if (heard) 0 else silent + 1
        if (silent >= 5) {
            silent = 0
            log("The car stopped answering (ignition off?)")
            status = ObdStatus.NoCar
            rpm = null
            speed = null
            lastSpeedSample = 0L
            lastFuelSample = 0L
            return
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
        if (tyresWork != false && now - lastTyreRead > (if (detailed) 15_000L else 60_000L)) readTyres()
        if (now - lastHeatRead > (if (detailed) 10_000L else 30_000L)) readHeat(sp)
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

    /** True while the car's own distance counter is being read, so GPS distance isn't added on top. */
    fun countsDistance(): Boolean =
        status == ObdStatus.Connected && SystemClock.elapsedRealtime() - lastDistanceOk < 90_000L

    private suspend fun readDistance() {
        val now = SystemClock.elapsedRealtime()
        lastDistanceRead = now
        // If the counter wasn't read for a while, GPS counted that stretch: start again from here.
        val continuous = lastDistanceOk != 0L && now - lastDistanceOk < 90_000L
        val sp = supported
        if (0x31 in sp) {
            pid(0x31)?.takeIf { it.size >= 2 }?.let {
                val km = it[0] * 256 + it[1]
                sinceClearedKm = km
                lastDistanceOk = now
                if (0xA6 !in sp) service.addCarDistance(km, continuous)
            }
        }
        if (0xA6 in sp) {
            pid(0xA6)?.takeIf { it.size >= 4 }?.let {
                val raw = (it[0].toLong() shl 24) or (it[1].toLong() shl 16) or (it[2].toLong() shl 8) or it[3].toLong()
                if (raw > 0) {
                    lastDistanceOk = now
                    service.setOdometerFromCar(raw / 10.0)
                }
            }
        } else if (odoWorks != false) {
            val km = readMazdaOdometer()
            if (km != null) {
                if (odoWorks != true) log("Odometer read from the car: " + String.format(Locale.US, "%,d km", km))
                odoWorks = true
                lastDistanceOk = now
                service.setOdometerFromCar(km.toDouble())
            } else if (odoWorks == null && ++odoMisses >= 2) {
                odoWorks = false
                log("The car didn't share its odometer")
            }
        }
    }

    /** Asks the engine computer for the odometer (Mazda request 22 DD01), in km. */
    private suspend fun readMazdaOdometer(): Int? {
        try {
            send("ATSH7E0", 1_000)
            val d = dataAfter(send("22DD01", 1_500), "62DD01") ?: return null
            if (d.size < 3) return null
            return (d[0] * 65_536 + d[1] * 256 + d[2]).takeIf { it in 1..2_000_000 }
        } finally {
            // Back to asking every module, as normal.
            send("ATSH7DF", 1_000)
        }
    }

    // ---------- Transmission and oil temperature ----------

    private suspend fun readHeat(sp: Set<Int>) {
        lastHeatRead = SystemClock.elapsedRealtime()
        if (atfWorks != false) readAtf()
        if (0x5C in sp) {
            pid(0x5C)?.getOrNull(0)?.let { oilTemp = it - 40 }
        } else if (oilWorks != false) {
            readMazdaOil()
        }
    }

    /** Mazda request 22 1E1C to the transmission computer (7E1). */
    private suspend fun readAtf() {
        val d = try {
            send("ATSH7E1", 1_000)
            dataAfter(send("221E1C", 1_500), "621E1C")
        } finally {
            send("ATSH7DF", 1_000)
        }
        if (d == null || d.size < 2) {
            if (atfWorks == null && ++atfMisses >= 2) {
                atfWorks = false
                log("The transmission didn't share its temperature")
            }
            return
        }
        atfWorks = true
        val raw = d[0] * 256 + d[1]
        val signed = (if (d[0] >= 128) d[0] - 256 else d[0]) * 256 + d[1]
        val by16 = signed / 16.0
        val by80 = raw / 80.0
        // Switch scale only on numbers that can't be real, three reads in a row (a stray reply can't flip it).
        val c = coolant
        val odd = when (atfDiv) {
            16 -> by16 > 150 && by80 in -30.0..150.0
            else -> by80 > 150 || (c != null && c >= 80 && by80 < 20 && by16 in 40.0..130.0)
        }
        atfOdd = if (odd) atfOdd + 1 else 0
        if (atfOdd >= 3) {
            atfOdd = 0
            atfDiv = if (atfDiv == 16) 80 else 16
            prefs.edit().putInt("atfDiv", atfDiv).apply()
            atfLogged = false
            log(String.format(Locale.US, "Transmission: switched to ÷%d (÷16 gave %.0f °C, ÷80 gave %.0f °C)", atfDiv, by16, by80))
        }
        if (!atfLogged) {
            atfLogged = true
            log(
                String.format(
                    Locale.US,
                    "Transmission: raw %d → %.0f °C (÷%d) · coolant %s",
                    raw, if (atfDiv == 16) by16 else by80, atfDiv, c?.let { "$it °C" } ?: "—",
                ),
            )
        }
        atf = if (atfDiv == 16) by16 else by80
    }

    /** Engine oil temperature by Mazda/Ford request 22 1310 to the engine computer, kept only if it makes sense. */
    private suspend fun readMazdaOil() {
        val d = try {
            send("ATSH7E0", 1_000)
            dataAfter(send("221310", 1_500), "621310")
        } finally {
            send("ATSH7DF", 1_000)
        }
        if (d == null || d.size < 2) {
            if (oilWorks == null) oilWorks = false
            return
        }
        val t = ((d[0] * 256 + d[1]) / 100.0 - 40).roundToInt()
        if (t !in -40..160) {
            oilWorks = false
            return
        }
        if (oilWorks == null) {
            // Only trust it once the engine is warm: oil then runs within about 40 °C of the coolant.
            val c = coolant ?: return
            if (c < 70) return
            if (kotlin.math.abs(t - c) > 40) {
                oilWorks = false
                return
            }
            oilWorks = true
            log("Engine oil temperature read from the car")
        }
        oilTemp = t
    }

    // ---------- Tyres ----------

    /** Pressure in psi at a position: 0 front left, 1 front right, 2 rear left, 3 rear right. */
    fun psiAt(pos: Int): Double? = tyrePsi.getOrNull(tyreMap[pos])

    fun tempAt(pos: Int): Int? = tyreTemp.getOrNull(tyreMap[pos])

    /** 0 fine, 1 a bit off, 2 low, for the worst tyre. */
    fun worstTyre(): Int = (0..3).maxOf { tyreLevel(psiAt(it)) }

    /** Puts [sensor] on the wheel at [pos]; the wheel that had it gets this wheel's old sensor. */
    fun assignTyre(pos: Int, sensor: Int) {
        val m = tyreMap.toMutableList()
        val other = m.indexOf(sensor)
        if (other < 0 || other == pos) return
        m[other] = m[pos]
        m[pos] = sensor
        changeTyreMap(m)
    }

    fun swapFrontRear() = changeTyreMap(listOf(tyreMap[2], tyreMap[3], tyreMap[0], tyreMap[1]))

    fun changeTyreMap(m: List<Int>) {
        if (m.sorted() != listOf(0, 1, 2, 3)) return
        tyreMap = m
        prefs.edit().putString("tyreMap", m.joinToString("")).apply()
    }

    private fun loadTyres() {
        prefs.getString("tyreMap", null)?.map { it - '0' }?.takeIf { it.sorted() == listOf(0, 1, 2, 3) }?.let { tyreMap = it }
        val saved = prefs.getString("tyres", null) ?: return
        try {
            val parts = saved.split("|")
            tyrePsi = parts[0].split(",").map { it.toDoubleOrNull() }
            tyreTemp = parts[1].split(",").map { it.toIntOrNull() }
            tyresAt = parts[2].toLong()
        } catch (e: Exception) {
        }
    }

    /**
     * Mazda's own requests to the instrument cluster (address 720): 22 2A05-2A08 pressures, 22 2A0A-2A0D temperatures.
     * The sensors only start sending after a few minutes of driving; until then the cluster answers 0 and the last
     * readings are kept.
     */
    private suspend fun readTyres() {
        lastTyreRead = SystemClock.elapsedRealtime()
        val psi = arrayOfNulls<Double>(4)
        val temp = arrayOfNulls<Int>(4)
        var answered = false
        try {
            send("ATSH720", 1_000)
            send("ATCRA728", 1_000)
            listOf("2A05", "2A06", "2A07", "2A08").forEachIndexed { i, did ->
                dataAfter(send("22$did", 1_500), "62$did")?.getOrNull(0)?.let {
                    answered = true
                    if (it > 0) psi[i] = it * 1.373 * 0.145037738
                }
            }
            if (psi.any { it != null }) {
                listOf("2A0A", "2A0B", "2A0C", "2A0D").forEachIndexed { i, did ->
                    dataAfter(send("22$did", 1_500), "62$did")?.getOrNull(0)?.let { if (it > 0) temp[i] = it - 50 }
                }
            }
        } finally {
            // Back to hearing the engine computers (7E8-7EF) and asking every module.
            send("ATSH7DF", 1_000)
            send("ATCF7E8", 1_000)
            send("ATCM7F8", 1_000)
        }
        // Make sure normal readings still come back; if not, start the adapter again and stop asking for tyres.
        if (pid(0x00, 2_000) == null) {
            log("Normal readings stopped after reading the tyres; resetting the adapter")
            tyresWork = false
            resetAdapter()
            return
        }
        if (!answered) {
            if (tyresWork == null && ++tyreMisses >= 2) {
                tyresWork = false
                log("The car didn't share tyre pressures")
            }
            return
        }
        if (tyresWork != true) log("Tyre pressures read from the car")
        tyresWork = true
        if (psi.any { it != null }) {
            tyrePsi = (0..3).map { psi[it] ?: tyrePsi.getOrNull(it) }
            tyreTemp = (0..3).map { temp[it] ?: tyreTemp.getOrNull(it) }
            tyresAt = System.currentTimeMillis()
            prefs.edit()
                .putString(
                    "tyres",
                    tyrePsi.joinToString(",") { it?.let { v -> String.format(Locale.US, "%.2f", v) } ?: "" } + "|" +
                        tyreTemp.joinToString(",") { it?.toString() ?: "" } + "|" + tyresAt,
                )
                .apply()
        }
    }

    private suspend fun resetAdapter() {
        send("ATZ", 3_000)
        for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1")) send(c, 1_500)
        send(protoNum?.let { "ATSP$it" } ?: "ATSP0", 1_500)
        noPrompt = 0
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
        if (lateReply) {
            // The last command timed out; throw away its late answer so replies don't get mixed up.
            drainLocked(p)
            lateReply = false
        }
        p.write((cmd + "\r").toByteArray(Charsets.US_ASCII), 500)
        val sb = StringBuilder()
        val buf = ByteArray(256)
        val end = SystemClock.elapsedRealtime() + timeout
        var prompt = false
        while (SystemClock.elapsedRealtime() < end) {
            val n = p.read(buf, 100)
            if (n > 0) {
                sb.append(String(buf, 0, n, Charsets.US_ASCII))
                if (sb.indexOf(">") >= 0) {
                    prompt = true
                    break
                }
            }
        }
        if (prompt) {
            noPrompt = 0
        } else {
            noPrompt++
            lateReply = true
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

    private suspend fun raw(text: String) = io.withLock {
        port?.write(text.toByteArray(Charsets.US_ASCII), 500)
    }

    private suspend fun drain() = io.withLock {
        port?.let { drainLocked(it) }
    }

    private fun drainLocked(p: UsbSerialPort) {
        val buf = ByteArray(256)
        repeat(20) {
            if (p.read(buf, 50) <= 0) return
        }
    }

    private fun close() {
        try {
            port?.close()
        } catch (e: Exception) {
        }
        port = null
        odoWorks = null
        odoMisses = 0
        tyresWork = null
        tyreMisses = 0
        atfWorks = null
        atfMisses = 0
        atfLogged = false
        atfOdd = 0
        oilWorks = null
        engineOnSince = 0L
        lateReply = false
        noPrompt = 0
        silent = 0
        lastSpeedSample = 0L
        lastFuelSample = 0L
    }

    companion object {
        const val PERMISSION = "app.cx9.launcher.USB_PERMISSION"

        /** Recommended cold pressure for all four tyres. */
        const val TYRE_REC = 35.0

        /** 2 low (20% under), 1 a bit off (5 psi under, or 6 over), 0 fine. */
        fun tyreLevel(p: Double?): Int = when {
            p == null -> 0
            p < TYRE_REC * 0.8 -> 2
            p <= TYRE_REC - 5 || p >= TYRE_REC + 6 -> 1
            else -> 0
        }
    }
}
