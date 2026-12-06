package app.cx9.launcher

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal val OK = Color(0xFF3FB950)
internal val WARN = Color(0xFFF5A524)
internal val ALERT = Color(0xFFE5484D)
internal val ALERT_TEXT = Color(0xFFFF8589)
internal val GO = Color(0xFF2EA043)

private data class Reading(val value: String, val unit: String, val status: String, val color: Color)

@Composable
internal fun tileBg(): Color = if (LocalPal.current.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)

@Composable
internal fun SectionLabel(text: String, size: Number = 18) {
    Txt(text.uppercase(), size, LocalPal.current.fg2, FontWeight.SemiBold, maxLines = 1)
}

@Composable
internal fun SmallButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.height(px(52)).clip(RoundedCornerShape(px(16))).background(tileBg()).clickable(onClick = onClick).padding(horizontal = px(22)),
        contentAlignment = Alignment.Center,
    ) {
        Txt(text, 18, weight = FontWeight.Medium, maxLines = 1)
    }
}

private fun ago(checkedAt: Long): String {
    if (checkedAt == 0L) return "—"
    val min = (SystemClock.elapsedRealtime() - checkedAt) / 60_000
    return when {
        min < 1 -> "Checked just now"
        min < 60 -> "Checked $min min ago"
        else -> "Checked " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - checkedAt)))
    }
}

/** The Car page: a Health tab (codes, live data, service) and a Trips & fuel tab. */
@Composable
fun CarPage(obd: ObdManager, service: ServiceStore, trips: TripStore, tab: Int, onTab: (Int) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmService by remember { mutableStateOf(false) }
    var editOdo by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var addFill by remember { mutableStateOf(false) }
    var deleteFill by remember { mutableStateOf<FillUp?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
        }
    }
    // Every reading is polled only while the Health tab is showing.
    DisposableEffect(tab) {
        obd.detailed = tab == 0
        onDispose { obd.detailed = false }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(start = px(40), end = px(40), top = px(20), bottom = px(28)),
        ) {
            Row(Modifier.fillMaxWidth().height(px(64)), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.height(px(64)).panel(18).clickable(onClick = onBack).padding(start = px(18), end = px(28)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ic.back, contentDescription = null, tint = pal.fg, modifier = Modifier.size(px(30)))
                    Gap(8)
                    Txt("Home", 22, weight = FontWeight.SemiBold)
                }
                Gap(24)
                Segmented(
                    labels = listOf("Health", "Trips & fuel"),
                    selected = tab,
                    onSelect = onTab,
                    height = 52,
                    font = 21,
                    pad = 6,
                    container = Modifier.panel(20),
                )
                Spacer(Modifier.weight(1f))
                StatusChip(obd)
            }
            Gap(24)
            if (tab == 0) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(32))) {
                    CheckEnginePanel(obd, onClear = { confirmClear = true }, modifier = Modifier.width(px(470)).fillMaxHeight())
                    LiveDataPanel(obd, Modifier.width(px(680)).fillMaxHeight())
                    ServicePanel(
                        service,
                        now,
                        onDone = { confirmService = true },
                        onEditOdo = { editOdo = true },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                TripsBody(
                    trips = trips,
                    now = now,
                    onReset = { confirmReset = true },
                    onAdd = { addFill = true },
                    onDelete = { deleteFill = it },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }

        if (confirmClear) {
            ConfirmDialog(
                title = "Clear trouble codes?",
                body = "This turns the check-engine light off and resets the engine's self-checks, which take a few drives to finish again. " +
                    "It doesn't fix anything: if the problem is still there, the code comes back.",
                confirm = "Clear codes",
                confirmColor = ALERT,
                onCancel = { confirmClear = false },
            ) {
                confirmClear = false
                scope.launch {
                    val ok = obd.clearCodes()
                    Toast.makeText(ctx, if (ok) "Trouble codes cleared" else "Couldn't clear the codes. Is the ignition on?", Toast.LENGTH_LONG).show()
                }
            }
        }
        if (confirmService) {
            val km = service.nextKm
            ConfirmDialog(
                title = "Mark the ${fmtKm(km)} service as done?",
                body = "It's recorded at ${fmtKm(service.odo.toInt())}, today. The next service will be due at ${fmtKm(km + 10_000)} " +
                    "or in 6 months, whichever comes first.",
                confirm = "Mark done",
                confirmColor = GO,
                onCancel = { confirmService = false },
            ) {
                confirmService = false
                service.markServiceDone(System.currentTimeMillis())
            }
        }
        if (editOdo) {
            OdometerDialog(service.odo.roundToInt(), onCancel = { editOdo = false }) { km ->
                editOdo = false
                service.setOdometerManual(km.toDouble())
            }
        }
        if (confirmReset) {
            ConfirmDialog(
                title = "Reset this trip?",
                body = "Distance, time, fuel and cost since ${fmtDate(trips.since.startedAt)} go back to zero. Your fill-up history isn't affected.",
                confirm = "Reset",
                confirmColor = ALERT,
                onCancel = { confirmReset = false },
            ) {
                confirmReset = false
                trips.resetSince()
            }
        }
        if (addFill) {
            AddFillUpDialog(trips, service.odo, onCancel = { addFill = false }) { litres, price, full ->
                addFill = false
                trips.addFillUp(litres, price, full, service.odo)
                Toast.makeText(ctx, "Fill-up saved", Toast.LENGTH_SHORT).show()
            }
        }
        deleteFill?.let { f ->
            ConfirmDialog(
                title = "Delete this fill-up?",
                body = "${shortDate(f.at, now)} · ${fmt1(f.litres)} L · SAR ${fmtMoney(f.total)}. This can't be undone.",
                confirm = "Delete",
                confirmColor = ALERT,
                onCancel = { deleteFill = null },
            ) {
                deleteFill = null
                trips.deleteFillUp(f.at)
            }
        }
    }
}

@Composable
private fun StatusChip(obd: ObdManager) {
    val pal = LocalPal.current
    val (text, color) = when (obd.status) {
        ObdStatus.NoAdapter -> "Adapter not plugged in" to pal.fg2
        ObdStatus.NeedsPermission -> "Tap to allow USB access" to WARN
        ObdStatus.Connecting -> "Connecting to the adapter…" to WARN
        ObdStatus.NoCar -> "Adapter found · turn the ignition on" to WARN
        ObdStatus.Connected -> "Adapter connected" to OK
    }
    Row(
        Modifier
            .height(px(52))
            .panel(26)
            .clickable(enabled = obd.status == ObdStatus.NeedsPermission) { obd.askPermissionAgain() }
            .padding(horizontal = px(22)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(px(12)).clip(CircleShape).background(color))
        Gap(12)
        Txt(text, 19, weight = FontWeight.Medium, maxLines = 1)
    }
}

// ---------- Check engine ----------

@Composable
private fun CheckEnginePanel(obd: ObdManager, onClear: () -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    val codes = obd.codes
    val pending = obd.pending.filter { codes == null || it !in codes }
    val any = !codes.isNullOrEmpty() || pending.isNotEmpty()
    Column(modifier.panel().padding(horizontal = px(34), vertical = px(32))) {
        SectionLabel("Check engine")
        Gap(18)
        when {
            codes == null -> {
                StatusRow(pal.line, Ic.check, "Not checked yet", if (obd.status == ObdStatus.Connected) "Reading codes…" else "Plug in the adapter and turn the ignition on")
                Spacer(Modifier.weight(1f))
            }
            !any -> {
                StatusRow(GO, Ic.check, "No trouble codes", ago(obd.codesCheckedAt))
                Gap(16)
                Txt("The engine computer isn't reporting any faults.", 19, pal.fg2, lineHeight = 26)
                Spacer(Modifier.weight(1f))
            }
            else -> {
                val n = codes.size
                val title = when {
                    n == 1 -> "1 trouble code"
                    n > 1 -> "$n trouble codes"
                    pending.size == 1 -> "1 pending code"
                    else -> "${pending.size} pending codes"
                }
                StatusRow(ALERT, Ic.alert, title, ago(obd.codesCheckedAt))
                Gap(18)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(px(12))) {
                    codes.forEach { CodeCard(it, false) }
                    pending.forEach { CodeCard(it, true) }
                }
            }
        }
        Gap(16)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Column {
                Txt("Since last clear", 17, pal.fg2)
                Gap(4)
                Txt(obd.sinceClearedKm?.let { fmtKm(it) } ?: "—", 24, weight = FontWeight.SemiBold, tabular = true)
            }
            if (any && obd.status == ObdStatus.Connected) {
                Box(
                    Modifier
                        .height(px(64))
                        .clip(RoundedCornerShape(px(18)))
                        .border(2.dp, ALERT, RoundedCornerShape(px(18)))
                        .clickable(onClick = onClear)
                        .padding(horizontal = px(28)),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("Clear codes…", 21, ALERT_TEXT, FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StatusRow(circle: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String) {
    val pal = LocalPal.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(px(64)).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(px(34)))
        }
        Gap(20)
        Column {
            Txt(title, 32, weight = FontWeight.SemiBold, maxLines = 1)
            Gap(4)
            Txt(sub, 19, pal.fg2, maxLines = 2)
        }
    }
}

@Composable
private fun CodeCard(code: String, pending: Boolean) {
    val pal = LocalPal.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(px(20)))
            .background(ALERT.copy(alpha = 0.14f))
            .padding(horizontal = px(22), vertical = px(18)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(code, 24, ALERT_TEXT, FontWeight.Bold)
            if (pending) {
                Gap(12)
                Txt("PENDING", 15, WARN, FontWeight.SemiBold)
            }
        }
        Gap(6)
        Txt(Dtc.describe(code), 21, weight = FontWeight.Medium, lineHeight = 27)
        Dtc.hint(code)?.let {
            Gap(6)
            Txt(it, 17, pal.fg2, lineHeight = 24)
        }
    }
}

// ---------- Live data ----------

private fun battery(v: Double?, rpm: Int?): Reading? {
    v ?: return null
    val running = (rpm ?: 0) > 400
    val (s, c) = when {
        running && v < 13.2 -> "Low charging voltage" to WARN
        running && v > 15.0 -> "Voltage too high" to ALERT
        running -> "Charging normally" to OK
        v < 12.2 -> "Battery low" to WARN
        else -> "Engine off · normal" to OK
    }
    return Reading(String.format(Locale.US, "%.1f", v), "V", s, c)
}

private fun coolant(t: Int?): Reading? {
    t ?: return null
    val (s, c) = when {
        t < 70 -> "Warming up" to Color.Unspecified
        t <= 105 -> "Normal" to OK
        t <= 112 -> "Running hot" to WARN
        else -> "Overheating · stop safely" to ALERT
    }
    return Reading("$t", "°C", s, c)
}

private fun intake(t: Int?): Reading? {
    t ?: return null
    return if (t <= 65) Reading("$t", "°C", "Normal", OK) else Reading("$t", "°C", "Hot", WARN)
}

private fun boost(psi: Double?, peak: Double?): Reading? {
    psi ?: return null
    val shown = maxOf(0.0, psi)
    val status = if (peak != null && peak > 0.5) String.format(Locale.US, "Peak %.1f psi this drive", peak) else "No boost right now"
    return Reading(String.format(Locale.US, "%.1f", shown), "psi", status, OK)
}

@Composable
private fun LiveDataPanel(obd: ObdManager, modifier: Modifier) {
    val pal = LocalPal.current
    val connected = obd.status == ObdStatus.Connected
    val rpm = obd.rpm
    Column(modifier.panel().padding(horizontal = px(28), vertical = px(32))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = px(6)), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Live data")
            val right = when {
                !connected -> "Not connected"
                rpm != null && rpm > 400 -> "Engine running · " + String.format(Locale.US, "%,d", rpm) + " rpm"
                else -> "Engine off"
            }
            Txt(right, 18, pal.fg2, tabular = true, maxLines = 1)
        }
        Gap(20)
        val sp = obd.supported
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(px(16))) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(16))) {
                Tile("Battery", if (connected) battery(obd.volts, rpm) else null, connected, Modifier.weight(1f))
                Tile("Coolant", if (connected) coolant(obd.coolant) else null, connected && 0x05 in sp, Modifier.weight(1f))
                Tile("Turbo boost", if (connected) boost(obd.boostPsi, obd.peakBoostPsi) else null, connected && 0x0B in sp, Modifier.weight(1f))
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(16))) {
                TrimTile(if (connected) obd.stft else null, if (connected) obd.ltft else null, Modifier.weight(2f))
                Tile("Intake air", if (connected) intake(obd.intake) else null, connected && 0x0F in sp, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(label: String, r: Reading?, available: Boolean, modifier: Modifier) {
    val pal = LocalPal.current
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(px(20))).background(tileBg()).padding(horizontal = px(22), vertical = px(20)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(label, 18, pal.fg2, maxLines = 1)
        Row {
            Txt(r?.value ?: "—", 48, weight = FontWeight.Light, tabular = true, maxLines = 1, modifier = Modifier.alignByBaseline())
            if (r != null) Txt(" " + r.unit, 22, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dot = r?.color?.takeIf { it != Color.Unspecified } ?: pal.fg2
            Box(Modifier.size(px(10)).clip(CircleShape).background(dot))
            Gap(8)
            Txt(r?.status ?: if (available) "Waiting for data" else "Not available", 17, maxLines = 2)
        }
    }
}

@Composable
private fun TrimTile(stft: Double?, ltft: Double?, modifier: Modifier) {
    val pal = LocalPal.current
    val total = if (stft != null && ltft != null) stft + ltft else null
    val (status, color) = when {
        total == null -> "Not available" to pal.fg2
        abs(total) <= 10 -> "Normal (inside the green ±10% band)" to OK
        abs(total) <= 20 -> "A little off · keep an eye on it" to WARN
        else -> "Far off · have it checked" to ALERT
    }
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(px(20))).background(tileBg()).padding(horizontal = px(22), vertical = px(20)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt("Fuel trim", 18, pal.fg2)
        Column(verticalArrangement = Arrangement.spacedBy(px(10))) {
            TrimBar("Short term", stft)
            TrimBar("Long term", ltft)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(px(10)).clip(CircleShape).background(color))
            Gap(8)
            Txt(status, 17, maxLines = 1)
        }
    }
}

@Composable
private fun TrimBar(label: String, v: Double?) {
    val pal = LocalPal.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 17, pal.fg2, maxLines = 1, modifier = Modifier.width(px(104)))
        Gap(16)
        BoxWithConstraints(Modifier.weight(1f).height(px(24))) {
            val w = maxWidth
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(px(12)).clip(RoundedCornerShape(px(6))).background(tileBg()))
            Box(Modifier.align(Alignment.Center).fillMaxWidth(0.4f).height(px(12)).background(OK.copy(alpha = 0.28f)))
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(pal.fg2.copy(alpha = 0.6f)))
            if (v != null) {
                val f = ((v + 25) / 50).coerceIn(0.0, 1.0).toFloat()
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = w * f - px(3))
                        .width(px(6))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(px(3)))
                        .background(pal.fg),
                )
            }
        }
        Gap(16)
        val text = v?.let { (if (it >= 0) "+" else "−") + String.format(Locale.US, "%.1f%%", abs(it)) } ?: "—"
        Txt(text, 22, weight = FontWeight.Medium, tabular = true, maxLines = 1, modifier = Modifier.width(px(86)))
    }
}

// ---------- Service ----------

@Composable
private fun ServicePanel(service: ServiceStore, now: Long, onDone: () -> Unit, onEditOdo: () -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    val nextKm = service.nextKm
    val left = service.kmToNext
    val overdue = left <= 0 || now >= service.nextDueAt
    val frac = service.progress(now)
    val red = overdue || frac >= 0.9f
    val amber = frac >= 0.75f
    val statusColor = if (red) ALERT_TEXT else if (amber) Color(0xFFF5C26B) else pal.fg
    val status = if (overdue) "Due now" else "Due in ${fmtKm(left)} or by ${fmtDate(service.nextDueAt)}"
    val last = service.history.lastOrNull()

    Column(
        modifier.panel().padding(start = px(30), end = px(30), top = px(26), bottom = px(18)),
        verticalArrangement = Arrangement.spacedBy(px(12)),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Service")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("Odometer ", 17, pal.fg2, maxLines = 1)
                Txt(fmtKm(service.odo.roundToInt()), 22, weight = FontWeight.SemiBold, tabular = true, maxLines = 1)
                Gap(14)
                SmallButton("Update", onEditOdo)
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(px(20)))
                .background(if (red) ALERT.copy(alpha = 0.12f) else tileBg())
                .padding(horizontal = px(20), vertical = px(16)),
            verticalArrangement = Arrangement.spacedBy(px(10)),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(fmtKm(nextKm).removeSuffix(" km") + " km service", 23, weight = FontWeight.SemiBold, maxLines = 1)
                    Gap(3)
                    Txt(status, 17, statusColor, FontWeight.Medium, maxLines = 1)
                    if (last != null) {
                        Gap(3)
                        Txt("Last service: ${fmtKm(last.km)} · ${fmtDate(last.at)}", 15, pal.fg2, maxLines = 1)
                    }
                }
                Gap(12)
                if (service.canUndo) {
                    SmallButton("Undo") { service.undoLast() }
                    Gap(10)
                }
                PillButton("Done…", GO, Color.White, onDone)
            }
            Box(Modifier.fillMaxWidth().height(px(6)).clip(RoundedCornerShape(px(3))).background(pal.line)) {
                Box(
                    Modifier
                        .fillMaxWidth(frac.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(px(3)))
                        .background(if (red) ALERT else if (amber) WARN else OK),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(px(5))) {
                service.work(nextKm, service.nextDueAt).forEach { (verb, what) ->
                    Row {
                        Txt(verb, 16, pal.fg2, FontWeight.SemiBold, modifier = Modifier.width(px(76)))
                        Gap(8)
                        Txt(what, 16, lineHeight = 22)
                    }
                }
            }
        }

        if (service.extraOilPending) {
            val oilLeft = service.extraOilKm - service.odo.roundToInt()
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(px(16))).background(tileBg()).padding(horizontal = px(18), vertical = px(10)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Extra oil change · hot climate", 19, weight = FontWeight.SemiBold, maxLines = 1)
                    Txt(if (oilLeft > 0) "At ${fmtKm(service.extraOilKm)} · in ${fmtKm(oilLeft)}" else "Due now (${fmtKm(service.extraOilKm)})", 15, if (oilLeft > 0) pal.fg2 else Color(0xFFF5C26B), maxLines = 1)
                }
                SmallButton("Done") { service.markExtraOilDone() }
            }
        }

        SectionLabel("Coming up", 16)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            service.comingUp().forEach { (title, sub, km) ->
                Row(Modifier.fillMaxWidth().padding(vertical = px(9)), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(title, 19, weight = FontWeight.SemiBold, maxLines = 1)
                        Txt(sub, 15, pal.fg2, maxLines = 2)
                    }
                    Gap(14)
                    val d = km - service.odo.roundToInt()
                    Txt(if (d > 0) "in ${fmtKm(d)}" else "due now", 17, weight = FontWeight.Medium, tabular = true, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
            }
            Gap(10)
            Txt("From your owner's manual (schedule for all countries except Russia, Belarus, Azerbaijan and Kazakhstan).", 14, pal.fg2)
            service.backupNote?.let {
                Gap(6)
                Txt("Backup: $it", 14, pal.fg2)
            }
        }
    }
}

// ---------- Dialogs ----------

@Composable
internal fun DialogFrame(width: Number, onDismiss: () -> Unit, top: Boolean = false, content: @Composable () -> Unit) {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(px(32))
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .padding(top = if (top) px(70) else px(0)),
        contentAlignment = if (top) Alignment.TopCenter else Alignment.Center,
    ) {
        Column(
            Modifier
                .width(px(width))
                .clip(shape)
                .background(pal.sheet)
                .border(1.dp, pal.line, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = px(44), vertical = px(40)),
        ) {
            content()
        }
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, confirm: String, confirmColor: Color, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val pal = LocalPal.current
    DialogFrame(800, onCancel) {
        Txt(title, 34, weight = FontWeight.SemiBold)
        Gap(18)
        Txt(body, 21, pal.fg2, lineHeight = 30)
        Gap(30)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            PillButton("Cancel", tileBg(), pal.fg, onCancel)
            Gap(16)
            PillButton(confirm, confirmColor, Color.White, onConfirm)
        }
    }
}

@Composable
private fun OdometerDialog(current: Int, onCancel: () -> Unit, onSave: (Int) -> Unit) {
    val pal = LocalPal.current
    var text by remember { mutableStateOf(current.toString()) }
    DialogFrame(700, onCancel) {
        Txt("Update odometer", 34, weight = FontWeight.SemiBold)
        Gap(18)
        Txt("Enter the reading from the instrument cluster. After this, the app adds the distance you drive.", 19, pal.fg2, lineHeight = 27)
        Gap(18)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(7) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(fontSize = tx(32), fontWeight = FontWeight.SemiBold, color = pal.fg),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = pal.accent,
                    unfocusedBorderColor = pal.line,
                    cursorColor = pal.accent,
                    focusedTextColor = pal.fg,
                    unfocusedTextColor = pal.fg,
                ),
                modifier = Modifier.weight(1f),
            )
            Gap(14)
            Txt("km", 24, pal.fg2)
        }
        Gap(26)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            PillButton("Cancel", tileBg(), pal.fg, onCancel)
            Gap(16)
            PillButton("Save", pal.accent, pal.onAccent) {
                val km = text.toIntOrNull()
                if (km != null && km > 0) onSave(km) else onCancel()
            }
        }
    }
}
