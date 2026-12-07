package app.cx9.launcher

import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ---------- Small shared pieces ----------

/** A row of options in a rounded tray; the selected one is filled with the accent colour. */
@Composable
internal fun Segmented(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    height: Number = 50,
    font: Number = 18,
    pad: Number = 5,
    container: Modifier? = null,
) {
    val pal = LocalPal.current
    val tray = container ?: Modifier.clip(RoundedCornerShape(px(18))).background(tileBg())
    Row(tray.padding(px(pad)), horizontalArrangement = Arrangement.spacedBy(px(4))) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .height(px(height))
                    .clip(RoundedCornerShape(px(14)))
                    .background(if (on) pal.accent else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = px(24)),
                contentAlignment = Alignment.Center,
            ) {
                Txt(label, font, if (on) pal.onAccent else pal.fg, FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

private fun cleanNumber(v: String): String {
    val out = StringBuilder()
    var dot = false
    for (c in v.replace(',', '.')) {
        if (c.isDigit()) out.append(c)
        else if (c == '.' && !dot) {
            dot = true
            out.append(c)
        }
    }
    return out.toString().take(7)
}

/** A number box sized for the 1920×720 layout. */
@Composable
internal fun NumField(value: String, onChange: (String) -> Unit, size: Number, modifier: Modifier = Modifier) =
    Field(value, onChange, size, modifier, numeric = true)

/** A text box sized for the 1920×720 layout. */
@Composable
internal fun Field(
    value: String,
    onChange: (String) -> Unit,
    size: Number,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    placeholder: String = "",
) {
    val pal = LocalPal.current
    val focus = LocalFocusManager.current
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val shape = RoundedCornerShape(px(16))
    BasicTextField(
        value = value,
        onValueChange = { onChange(if (numeric) cleanNumber(it) else it.take(30)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
            capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        textStyle = TextStyle(fontSize = tx(size), fontWeight = FontWeight.SemiBold, color = pal.fg, fontFeatureSettings = "tnum"),
        cursorBrush = SolidColor(pal.accent),
        interactionSource = src,
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(px(68))
                    .clip(shape)
                    .background(tileBg())
                    .border(2.dp, if (focused) pal.accent else pal.fg.copy(alpha = 0.18f), shape)
                    .padding(horizontal = px(18)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Txt(placeholder, size, pal.fg2.copy(alpha = 0.6f), maxLines = 1)
                inner()
            }
        },
    )
}

private fun dur(ms: Long): String {
    val m = ms / 60_000
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

private fun fmtDistance(m: Float): String = when {
    m < 1_000f -> "${m.roundToInt()} m"
    m < 100_000f -> String.format(Locale.US, "%.1f km", m / 1_000f)
    else -> String.format(Locale.US, "%,d km", (m / 1_000f).roundToInt())
}

private fun stopsText(t: Trip): String = when (t.stops) {
    0 -> ""
    1 -> " · 1 stop of ${dur(t.stopMs)}, not counted in driving time"
    else -> " · ${t.stops} stops (${dur(t.stopMs)}), not counted in driving time"
}

private fun fmtPrice(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun hm(ms: Long): String {
    val min = ms / 60_000
    return String.format(Locale.US, "%d:%02d", min / 60, min % 60)
}

private fun sameDay(a: Long, b: Long): Boolean {
    val x = Calendar.getInstance().apply { timeInMillis = a }
    val y = Calendar.getInstance().apply { timeInMillis = b }
    return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
}

/** "3 Dec", or "3 Dec 2025" for another year. */
internal fun shortDate(at: Long, now: Long): String {
    val y = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.YEAR)
    val thisYear = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
    return SimpleDateFormat(if (y == thisYear) "d MMM" else "d MMM yyyy", Locale.ENGLISH).format(Date(at))
}

private fun startedText(at: Long, now: Long): String {
    val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(at))
    return when {
        sameDay(at, now) -> "today at $time"
        sameDay(at, now - 86_400_000L) -> "yesterday at $time"
        else -> shortDate(at, now) + " at " + time
    }
}

private fun fuelNote(trips: TripStore, t: Trip): String {
    if (t.km < 0.05 && t.raw <= 0) return ""
    return when {
        trips.litres(t) == null -> " Fuel needs the adapter, or two full fill-ups to learn your average."
        t.raw > 0 && t.kmNoFuel >= 0.3 -> " Fuel is from engine data, plus your fill-up average for the distance without the adapter."
        t.raw > 0 && trips.corrected() -> " Fuel is estimated from engine data and corrected by your fill-ups."
        t.raw > 0 -> " Fuel is estimated from engine data. It gets more accurate after two full fill-ups."
        else -> " Fuel is estimated from your fill-up average."
    }
}

// ---------- The page ----------

/** Trip computer and fuel log, opened from its own button on the home screen. */
@Composable
fun TripsPage(obd: ObdManager, service: ServiceStore, trips: TripStore, speed: SpeedState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    var dlg by remember { mutableStateOf<String?>(null) } // "new", "join" or "reset"
    var addFill by remember { mutableStateOf(false) }
    var deleteFill by remember { mutableStateOf<FillUp?>(null) }
    var homesOpen by remember { mutableStateOf(false) }
    var adapterOpen by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(start = px(40), end = px(40), top = px(20), bottom = px(28)),
        ) {
            PageHeader("Trips & fuel", obd, onBack, onStatus = { adapterOpen = true }) {
                Row(
                    Modifier
                        .height(px(52))
                        .panel(26)
                        .clickable { homesOpen = true }
                        .padding(start = px(18), end = px(24)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ic.home, contentDescription = null, tint = pal.fg, modifier = Modifier.size(px(26)))
                    Gap(10)
                    Txt("Homes · ${trips.homes.size}", 19, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Gap(24)
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(32))) {
                TripPanel(trips, now, onAction = { dlg = it }, modifier = Modifier.width(px(600)).fillMaxHeight())
                FuelPanel(trips, onAdd = { addFill = true }, modifier = Modifier.width(px(540)).fillMaxHeight())
                FillUpsPanel(trips, now, onDelete = { deleteFill = it }, modifier = Modifier.weight(1f).fillMaxHeight())
            }
        }

        when (dlg) {
            "new" -> ConfirmDialog(
                title = "Start a new drive?",
                body = "This drive's distance, time, fuel and cost go back to zero. Since reset and your fill-ups aren't affected.",
                confirm = "New drive",
                confirmColor = ALERT,
                onCancel = { dlg = null },
            ) {
                dlg = null
                trips.newDrive()
            }
            "join" -> trips.previous?.let { p ->
                val ended = if (p.endedAt > 0) "ended " + startedText(p.endedAt, now) else "came before this one"
                ConfirmDialog(
                    title = "Join with the previous drive?",
                    body = "Adds the drive that $ended (${fmt1(p.km)} km, ${hm(p.ms)} h) to this one, so they count as a single drive.",
                    confirm = "Join",
                    confirmColor = ALERT,
                    onCancel = { dlg = null },
                ) {
                    dlg = null
                    trips.joinPrevious()
                }
            }
            "reset" -> ConfirmDialog(
                title = "Reset this trip?",
                body = "Distance, time, fuel and cost since ${fmtDate(trips.since.startedAt)} go back to zero. Your fill-up history isn't affected.",
                confirm = "Reset",
                confirmColor = ALERT,
                onCancel = { dlg = null },
            ) {
                dlg = null
                trips.resetSince()
            }
        }
        if (addFill) {
            AddFillUpDialog(trips, service.odo, service.odoFromCar, onCancel = { addFill = false }) { litres, price, full ->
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
        if (homesOpen) HomesDialog(trips, speed, onClose = { homesOpen = false })
        if (adapterOpen) AdapterDialog(obd, onClose = { adapterOpen = false })
    }
}

@Composable
private fun TripPanel(trips: TripStore, now: Long, onAction: (String) -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    var seg by remember { mutableIntStateOf(0) }
    val t = if (seg == 0) trips.drive else trips.since
    val litres = trips.litres(t)
    val price = trips.price
    val stats = listOf(
        Triple("Distance", if (t.km >= 100) String.format(Locale.US, "%,d", t.km.roundToInt()) else fmt1(t.km), "km"),
        Triple("Driving time", hm(t.ms), "h"),
        Triple("Average speed", if (t.ms >= 60_000L) (t.km / (t.ms / 3_600_000.0)).roundToInt().toString() else "—", "km/h"),
        Triple("Fuel used", litres?.let { fmt1(it) } ?: "—", "L"),
        Triple("Consumption", if (litres != null && t.km >= 1) fmt1(litres / t.km * 100) else "—", "L/100 km"),
        Triple("Cost", litres?.let { fmtMoney(it * price) } ?: "—", "SAR"),
    )
    val note = if (seg == 0) {
        val start = if (now - t.startedAt < 60_000L) "Started just now" else "Started " + startedText(t.startedAt, now)
        start + stopsText(t) + "." + if (litres == null) fuelNote(trips, t) else ""
    } else {
        "Since " + fmtDate(t.startedAt) + "." + fuelNote(trips, t)
    }

    Column(
        modifier.panel().padding(horizontal = px(34), vertical = px(30)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Trip")
            Segmented(listOf("This drive", "Since reset"), seg, { seg = it })
        }
        Column(verticalArrangement = Arrangement.spacedBy(px(22))) {
            stats.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(24))) {
                    pair.forEach { (label, value, unit) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(px(4))) {
                            Txt(label, 18, pal.fg2, maxLines = 1)
                            Row {
                                Txt(value, 44, weight = FontWeight.Light, tabular = true, maxLines = 1, modifier = Modifier.alignByBaseline())
                                Txt(" $unit", 20, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
                            }
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(px(12))) {
            Txt(note, 16, pal.fg2, lineHeight = 22, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(px(12))) {
                if (seg == 0) {
                    SmallButton("New drive…") { onAction("new") }
                    if (trips.previous != null) SmallButton("Join previous…") { onAction("join") }
                } else {
                    SmallButton("Reset…") { onAction("reset") }
                }
            }
        }
    }
}

@Composable
private fun FuelPanel(trips: TripStore, onAdd: () -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    // Re-read the price when the fuel type changes or a fill-up updates it.
    var priceText by remember(trips.fuel, trips.fillUps.size) { mutableStateOf(fmtPrice(trips.price)) }
    Column(modifier.panel().padding(horizontal = px(34), vertical = px(30))) {
        SectionLabel("Fuel")
        Gap(18)
        Txt("Fuel type", 17, pal.fg2)
        Gap(10)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(12))) {
            Fuel.ids.forEach { id ->
                val on = id == trips.fuel
                val shape = RoundedCornerShape(px(18))
                Box(
                    Modifier
                        .weight(1f)
                        .height(px(64))
                        .clip(shape)
                        .background(if (on) pal.accent.copy(alpha = 0.18f) else tileBg())
                        .border(2.dp, if (on) pal.accent else pal.fg.copy(alpha = 0.14f), shape)
                        .clickable { trips.selectFuel(id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(id, 20, weight = FontWeight.SemiBold)
                }
            }
        }
        Gap(24)
        Txt("Price per litre", 17, pal.fg2)
        Gap(10)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("SAR", 26, pal.fg2)
            Gap(14)
            NumField(
                value = priceText,
                onChange = { v ->
                    priceText = v
                    v.toDoubleOrNull()?.let { trips.setPrice(trips.fuel, it) }
                },
                size = 34,
                modifier = Modifier.width(px(180)),
            )
            Gap(14)
            Txt("per litre", 18, pal.fg2)
        }
        Gap(14)
        Txt(
            "Each fuel type keeps its own price. Aramco reviews prices monthly, so update it here when they change.",
            16,
            pal.fg2,
            lineHeight = 22,
        )
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .fillMaxWidth()
                .height(px(76))
                .clip(RoundedCornerShape(px(20)))
                .background(pal.accent)
                .clickable(onClick = onAdd),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.plus, contentDescription = null, tint = pal.onAccent, modifier = Modifier.size(px(30)))
            Gap(12)
            Txt("Add fill-up", 23, pal.onAccent, FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FillUpsPanel(trips: TripStore, now: Long, onDelete: (FillUp) -> Unit, modifier: Modifier) {
    val pal = LocalPal.current
    val segs = trips.segments().associateBy { it.endAt }
    val rate = trips.realPer100()
    val (spend, litres30) = trips.last30(now)
    Column(
        modifier.panel().padding(start = px(30), end = px(30), top = px(30), bottom = px(18)),
        verticalArrangement = Arrangement.spacedBy(px(14)),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Fill-ups")
            Txt("Last 30 days · SAR ${fmtMoney(spend)} · ${fmt1(litres30)} L", 17, pal.fg2, tabular = true, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(14))) {
            SummaryBox("Real consumption", null, rate?.let { fmt1(it) } ?: "—", "L/100 km", Modifier.weight(1f))
            SummaryBox("Cost per 100 km", "SAR", rate?.let { fmtMoney(it * trips.price) } ?: "—", null, Modifier.weight(1f))
        }
        if (trips.fillUps.isEmpty()) {
            Txt(
                "No fill-ups yet. Add one each time you fill up. Real consumption needs two full tanks.",
                18,
                pal.fg2,
                lineHeight = 26,
            )
            Spacer(Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                trips.fillUps.forEach { f ->
                    val seg = segs[f.at]
                    val detail = when {
                        !f.full -> "Top-up · counted in cost only"
                        seg != null -> String.format(Locale.US, "%,d km since the last full tank", seg.km.roundToInt())
                        else -> "First full tank · consumption starts from the next one"
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .combinedClickable(onClick = {}, onLongClick = { onDelete(f) })
                            .padding(vertical = px(11)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(px(150))) {
                            Txt(shortDate(f.at, now), 19, weight = FontWeight.SemiBold, maxLines = 1)
                            Txt(Fuel.name(f.fuel) + if (f.full) " · full" else " · top-up", 15, pal.fg2, maxLines = 1)
                        }
                        Gap(16)
                        Column(Modifier.weight(1f)) {
                            Txt("${fmt1(f.litres)} L · SAR ${fmtMoney(f.total)}", 19, tabular = true, maxLines = 1)
                            Txt(detail, 15, pal.fg2, maxLines = 1)
                        }
                        Gap(16)
                        Txt(seg?.let { fmt1(it.per100) + " L/100" } ?: "—", 19, weight = FontWeight.SemiBold, tabular = true, maxLines = 1)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
                }
                Gap(10)
                Txt("Hold a fill-up to delete it.", 14, pal.fg2)
            }
        }
    }
}

@Composable
private fun SummaryBox(label: String, prefix: String?, value: String, unit: String?, modifier: Modifier) {
    val pal = LocalPal.current
    Column(
        modifier.clip(RoundedCornerShape(px(18))).background(tileBg()).padding(horizontal = px(18), vertical = px(14)),
        verticalArrangement = Arrangement.spacedBy(px(2)),
    ) {
        Txt(label, 16, pal.fg2, maxLines = 1)
        Row {
            if (prefix != null) Txt("$prefix ", 18, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
            Txt(value, 34, tabular = true, maxLines = 1, modifier = Modifier.alignByBaseline())
            if (unit != null) Txt(" $unit", 18, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
        }
    }
}

// ---------- Add fill-up ----------

@Composable
fun AddFillUpDialog(trips: TripStore, odo: Double, odoFromCar: Boolean, onCancel: () -> Unit, onSave: (litres: Double, price: Double, full: Boolean) -> Unit) {
    val pal = LocalPal.current
    val focus = LocalFocusManager.current
    var litresText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf(fmtPrice(trips.price)) }
    var full by remember { mutableStateOf(true) }
    val litres = litresText.toDoubleOrNull()
    val price = priceText.toDoubleOrNull()
    val ok = litres != null && litres > 0 && litres < 200 && price != null && price > 0

    // Tapping outside only hides the keyboard, so a half-typed fill-up isn't lost.
    DialogFrame(920, onDismiss = { focus.clearFocus() }, top = true) {
        Txt("Add fill-up · ${Fuel.name(trips.fuel)}", 34, weight = FontWeight.SemiBold, maxLines = 1)
        Gap(22)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(18))) {
            Column(Modifier.weight(1f)) {
                Txt("Litres", 17, pal.fg2)
                Gap(8)
                NumField(litresText, { litresText = it }, 30, Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f)) {
                Txt("Price per litre (SAR)", 17, pal.fg2, maxLines = 1)
                Gap(8)
                NumField(priceText, { priceText = it }, 30, Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f)) {
                Txt("Total", 17, pal.fg2)
                Gap(8)
                Box(Modifier.height(px(68)), contentAlignment = Alignment.CenterStart) {
                    Txt("SAR " + if (litres != null && price != null) fmtMoney(litres * price) else "—", 30, weight = FontWeight.SemiBold, tabular = true, maxLines = 1)
                }
            }
        }
        Gap(22)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) {
                Txt("Odometer ", 18, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
                Txt(fmtKm(odo.roundToInt()), 24, weight = FontWeight.SemiBold, tabular = true, maxLines = 1, modifier = Modifier.alignByBaseline())
                Txt(if (odoFromCar) " · from the car" else " · counted by the app", 18, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
            Gap(18)
            val shape = RoundedCornerShape(px(16))
            Row(
                Modifier
                    .height(px(60))
                    .clip(shape)
                    .background(if (full) pal.accent.copy(alpha = 0.18f) else Color.Transparent)
                    .border(2.dp, if (full) pal.accent else pal.fg.copy(alpha = 0.18f), shape)
                    .clickable { full = !full }
                    .padding(horizontal = px(22)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(px(24)).clip(RoundedCornerShape(px(6))).border(2.dp, pal.fg, RoundedCornerShape(px(6))),
                    contentAlignment = Alignment.Center,
                ) {
                    if (full) Icon(Ic.check, contentDescription = null, tint = pal.fg, modifier = Modifier.size(px(18)))
                }
                Gap(10)
                Txt("Filled the tank to full", 19, weight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Gap(16)
        Txt(
            "Real consumption is worked out between two full fill-ups. Partial top-ups still count towards cost.",
            16,
            pal.fg2,
            lineHeight = 22,
        )
        Gap(26)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            PillButton("Cancel", tileBg(), pal.fg, onCancel)
            Gap(16)
            PillButton("Save", if (ok) pal.accent else tileBg(), if (ok) pal.onAccent else pal.fg2) {
                if (ok) onSave(litres!!, price!!, full)
            }
        }
    }
}

// ---------- Homes ----------

@Composable
private fun HomesDialog(trips: TripStore, speed: SpeedState, onClose: () -> Unit) {
    val pal = LocalPal.current
    val focus = LocalFocusManager.current
    var name by remember { mutableStateOf("") }
    var armed by remember { mutableStateOf<Long?>(null) }
    val here = speed.position
    val now = System.currentTimeMillis()
    val atHome = here?.let { trips.homeAt(it.latitude, it.longitude) }
    val canAdd = here != null && atHome == null

    // Tapping outside only hides the keyboard.
    DialogFrame(1000, onDismiss = { focus.clearFocus() }, top = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt("Homes", 34, weight = FontWeight.SemiBold)
            PillButton("Done", tileBg(), pal.fg, onClose)
        }
        Gap(12)
        Txt(
            "Turning the car off at one of your homes ends the drive. Anywhere else, stops of up to 3 hours stay part of the same drive.",
            19,
            pal.fg2,
            lineHeight = 27,
        )
        Gap(10)
        if (trips.homes.isEmpty()) {
            Txt("No homes yet.", 19, pal.fg2, modifier = Modifier.padding(vertical = px(14)))
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = px(214)).verticalScroll(rememberScrollState())) {
                trips.homes.forEach { h ->
                    val where = here?.let {
                        val m = h.metresTo(it.latitude, it.longitude)
                        if (m <= HOME_RADIUS_M) " · the car is here" else " · " + fmtDistance(m) + " from here"
                    } ?: ""
                    val on = armed == h.id
                    Row(Modifier.fillMaxWidth().padding(vertical = px(10)), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(px(48)).clip(CircleShape).background(pal.accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Ic.home, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(26)))
                        }
                        Gap(18)
                        Column(Modifier.weight(1f)) {
                            Txt(h.name, 22, weight = FontWeight.SemiBold, maxLines = 1)
                            Txt("Saved " + shortDate(h.savedAt, now) + where, 16, pal.fg2, tabular = true, maxLines = 1)
                        }
                        Gap(14)
                        val shape = RoundedCornerShape(px(16))
                        Box(
                            Modifier
                                .height(px(52))
                                .clip(shape)
                                .border(2.dp, if (on) ALERT else pal.fg.copy(alpha = 0.18f), shape)
                                .clickable {
                                    if (on) {
                                        trips.removeHome(h.id)
                                        armed = null
                                    } else {
                                        armed = h.id
                                    }
                                }
                                .padding(horizontal = px(22)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(if (on) "Remove?" else "Remove", 18, if (on) ALERT_TEXT else pal.fg, FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
                }
            }
        }
        Gap(16)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Txt("Name for where the car is parked now", 17, pal.fg2, maxLines = 1)
                Gap(8)
                Field(name, { name = it }, 26, Modifier.fillMaxWidth(), placeholder = "e.g. Parents' home")
            }
            Gap(14)
            Row(
                Modifier
                    .height(px(68))
                    .clip(RoundedCornerShape(px(18)))
                    .background(if (canAdd) pal.accent else tileBg())
                    .clickable(enabled = canAdd) {
                        val p = speed.position ?: return@clickable
                        trips.addHome(name, p.latitude, p.longitude)
                        name = ""
                        focus.clearFocus()
                    }
                    .padding(horizontal = px(30)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.plus, contentDescription = null, tint = if (canAdd) pal.onAccent else pal.fg2, modifier = Modifier.size(px(26)))
                Gap(10)
                Txt("Add this spot", 22, if (canAdd) pal.onAccent else pal.fg2, FontWeight.SemiBold, maxLines = 1)
            }
        }
        Gap(12)
        Txt(
            when {
                here == null -> "Waiting for a GPS fix to know where the car is…"
                atHome != null -> "The car is at ${atHome.name} already."
                else -> "Save a home while the car is parked there. Each home covers about 300 m around the spot, so a different parking space still counts."
            },
            16,
            pal.fg2,
            lineHeight = 22,
        )
    }
}
