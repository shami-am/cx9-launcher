package app.cx9.launcher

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
internal fun NumField(value: String, onChange: (String) -> Unit, size: Number, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    val focus = LocalFocusManager.current
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val shape = RoundedCornerShape(px(16))
    BasicTextField(
        value = value,
        onValueChange = { onChange(cleanNumber(it)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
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
                inner()
            }
        },
    )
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

// ---------- The tab ----------

@Composable
fun TripsBody(
    trips: TripStore,
    now: Long,
    onReset: () -> Unit,
    onAdd: () -> Unit,
    onDelete: (FillUp) -> Unit,
    modifier: Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(px(32))) {
        TripPanel(trips, now, onReset, Modifier.width(px(600)).fillMaxHeight())
        FuelPanel(trips, onAdd, Modifier.width(px(540)).fillMaxHeight())
        FillUpsPanel(trips, now, onDelete, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun TripPanel(trips: TripStore, now: Long, onReset: () -> Unit, modifier: Modifier) {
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
    val note = (if (seg == 0) "Started " + startedText(t.startedAt, now) + "." else "Since " + fmtDate(t.startedAt) + ".") + fuelNote(trips, t)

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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(note, 16, pal.fg2, lineHeight = 22, maxLines = 3, modifier = Modifier.weight(1f))
            if (seg == 1) {
                Gap(16)
                SmallButton("Reset…", onReset)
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
fun AddFillUpDialog(trips: TripStore, odo: Double, onCancel: () -> Unit, onSave: (litres: Double, price: Double, full: Boolean) -> Unit) {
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
                Txt(" · taken from the app", 18, pal.fg2, maxLines = 1, modifier = Modifier.alignByBaseline())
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
