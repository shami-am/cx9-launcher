package app.cx9.launcher

import androidx.compose.foundation.layout.aspectRatio
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------- Sizing: everything is laid out on the 1920×720 grid of the mockup, then scaled to the real screen. ----------

val LocalU = compositionLocalOf { 1.dp }
val LocalPal = compositionLocalOf { Colors.palette(true, 358f) }

@Composable
@ReadOnlyComposable
fun px(v: Number): Dp = LocalU.current * v.toFloat()

@Composable
@ReadOnlyComposable
fun tx(v: Number): TextUnit = with(LocalDensity.current) { (LocalU.current * v.toFloat()).toSp() }

@Composable
fun Gap(v: Number) = Spacer(Modifier.size(px(v)))

@Composable
fun Txt(
    text: String,
    size: Number,
    color: Color = LocalPal.current.fg,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    tabular: Boolean = false,
    lineHeight: Number? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = tx(size),
        fontWeight = weight,
        textAlign = align,
        lineHeight = if (lineHeight != null) tx(lineHeight) else TextUnit.Unspecified,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = if (tabular) TextStyle(fontFeatureSettings = "tnum") else TextStyle.Default,
    )
}

@Composable
fun Modifier.panel(radius: Number = 28): Modifier {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(px(radius))
    return this.clip(shape).background(pal.panel).border(1.dp, pal.line, shape)
}

private val SLOT_TITLES = listOf("TLink", "Google Maps", "YouTube")
private val SLOT_SUBS = listOf("CarPlay · Android Auto", "Navigate", "In Brave")
private val SLOT_ICONS = listOf(Ic.cast, Ic.nav, Ic.video)

// ---------- The whole home screen ----------

@Composable
fun LauncherApp(
    store: Store,
    media: MediaState,
    speed: SpeedState,
    obd: ObdManager,
    service: ServiceStore,
    trips: TripStore,
    resumeTick: Int,
    homeTick: Int,
    hasLocation: Boolean,
    onPickPhoto: () -> Unit,
    onAskLocation: () -> Unit,
) {
    val ctx = LocalContext.current

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L - now % 1000L)
        }
    }

    LocationWatcher(store, hasLocation)

    var weather by remember { mutableStateOf(store.weather()) }
    val latKey = store.lat?.let { (it * 10).roundToInt() }
    val lonKey = store.lon?.let { (it * 10).roundToInt() }
    LaunchedEffect(latKey, lonKey, resumeTick) {
        while (true) {
            val la = store.lat
            val lo = store.lon
            val w = weather
            if (la != null && lo != null && (w == null || System.currentTimeMillis() - w.at > 30 * 60_000L)) {
                WeatherApi.fetch(la, lo)?.let {
                    weather = it
                    store.saveWeather(it)
                }
            }
            delay(5 * 60_000L)
        }
    }

    val dark = when (store.mode) {
        "light" -> false
        "dark" -> true
        else -> Sun.isNight(now, store.lat, store.lon)
    }
    val pal = remember(dark, store.hue) { Colors.palette(dark, store.hue) }
    val apps = remember(resumeTick) { Apps.list(ctx) }
    val photo = remember(store.photoVersion) { Photo.load(ctx) }
    val originalHome = remember(resumeTick) { Apps.originalHome(ctx) }

    var showCustom by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf<Int?>(null) }
    // Full pages opened from the bottom bar: "car" (Car health) or "trips" (Trips & fuel).
    var page by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(homeTick) {
        showCustom = false
        drawer = null
        page = null
    }
    BackHandler(enabled = showCustom || drawer != null || page != null) {
        if (showCustom || drawer != null) {
            showCustom = false
            drawer = null
        } else {
            page = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(pal.ground)) {
        val u = maxWidth / 1920f
        CompositionLocalProvider(LocalU provides u, LocalPal provides pal) {
            when {
                store.bg == "photo" && photo != null ->
                    Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                store.bg == "solid" -> Unit
                else -> Dunes(pal.dark, Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = store.dim / 100f)))

            if (page == "car") {
                CarHealthPage(obd, service, onBack = { page = null })
            } else if (page == "trips") {
                TripsPage(obd, service, trips, speed, onBack = { page = null })
            } else if (page == "direction") {
                DirectionPage(speed, onBack = { page = null })
            } else Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(start = px(40), end = px(40), top = px(20), bottom = px(28)),
            ) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(32))) {
                    ClockPanel(now, weather, speed, obd, hasLocation, onAskLocation, { page = "direction" }, Modifier.width(px(460)).fillMaxHeight())
                    Column(Modifier.width(px(600)).fillMaxHeight()) {
                        MediaPanel(media, Modifier.weight(1f).fillMaxWidth())
                        Gap(24)
                        NavPanel(trips, speed, Modifier.weight(1f).fillMaxWidth())
                    }
                    Shortcuts(store, apps, media, onPick = { drawer = it }, modifier = Modifier.weight(1f).fillMaxHeight())
                }
                Gap(24)
                BottomBar(
                    store = store,
                    media = media,
                    obd = obd,
                    service = service,
                    onCarHealth = { page = "car" },
                    onTrips = { page = "trips" },
                    apps = apps,
                    resumeTick = resumeTick,
                    customOpen = showCustom,
                    onCustomize = { showCustom = true },
                    modifier = Modifier.fillMaxWidth().height(px(104)),
                )
            }

            if (showCustom) {
                CustomizeSheet(store, media, resumeTick, hasLocation, photo, onPickPhoto, onAskLocation, onClose = { showCustom = false })
            }
            drawer?.let { slot ->
                AppDrawer(
                    apps = apps,
                    slot = slot,
                    originalHome = originalHome,
                    onChoose = { app ->
                        if (slot < 0) Apps.launch(ctx, app.component) else store.setTile(slot, app.component)
                        drawer = null
                    },
                    onClose = { drawer = null },
                )
            }
        }
    }
}

/** Keeps the saved location fresh for weather and sunset times. */
@Composable
private fun LocationWatcher(store: Store, hasLocation: Boolean) {
    val ctx = LocalContext.current
    DisposableEffect(hasLocation) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                store.updateLocation(location.latitude, location.longitude)
            }

            @Deprecated("Deprecated in Android")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            }

            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        if (hasLocation) {
            try {
                val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                    .mapNotNull { p ->
                        try {
                            lm.getLastKnownLocation(p)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    .maxByOrNull { it.time }
                if (last != null) store.updateLocation(last.latitude, last.longitude)
            } catch (e: Exception) {
            }
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 15 * 60_000L, 1000f, listener, Looper.getMainLooper())
                } catch (e: Exception) {
                }
            }
        }
        onDispose {
            try {
                lm.removeUpdates(listener)
            } catch (e: Exception) {
            }
        }
    }
}

// ---------- Clock and weather ----------

@Composable
private fun ClockPanel(
    now: Long,
    weather: Weather?,
    speed: SpeedState,
    obd: ObdManager,
    hasLocation: Boolean,
    onAskLocation: () -> Unit,
    onDirection: () -> Unit,
    modifier: Modifier,
) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val is24 = DateFormat.is24HourFormat(ctx)
    val date = Date(now)
    val time = SimpleDateFormat(if (is24) "H:mm" else "h:mm", Locale.ENGLISH).format(date)
    val ampm = SimpleDateFormat("a", Locale.ENGLISH).format(date)
    val day = SimpleDateFormat("EEEE, MMMM d", Locale.ENGLISH).format(date)

    Column(
        modifier.panel().padding(horizontal = px(38), vertical = px(34)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Row {
                Txt(time, 140, weight = FontWeight.Light, tabular = true, lineHeight = 150, maxLines = 1, modifier = Modifier.alignByBaseline())
                if (!is24) {
                    Gap(12)
                    Txt(ampm, 36, pal.fg2, FontWeight.Medium, modifier = Modifier.alignByBaseline())
                }
            }
            Gap(10)
            Txt(day, 30, pal.fg2, maxLines = 1)
            Gap(22)
            // Heading, elevation and the Qibla arrow; tap for the Direction & Qibla page.
            DirectionLine(speed, Modifier.clip(RoundedCornerShape(px(12))).clickable(onClick = onDirection).padding(vertical = px(4)))
        }
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
            Gap(26)
            // GPS speed first: it's the true road speed, while the car's own reading is thrown off by tyre size.
            // The adapter's speed only fills in when GPS has no fix (tunnels, car parks).
            // `now` changes every second, so this re-checks whether the car is moving each second.
            val gpsOk = speed.showing()
            val kmh = if (gpsOk) speed.kmh else obd.carSpeed()
            val moving = gpsOk || obd.carMoving()
            if (now > 0 && kmh != null && moving) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.gauge, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(64)))
                    Gap(22)
                    Row {
                        Txt("$kmh", 96, weight = FontWeight.Light, tabular = true, lineHeight = 100, maxLines = 1, modifier = Modifier.alignByBaseline())
                        Gap(12)
                        Txt("km/h", 28, pal.fg2, FontWeight.Medium, modifier = Modifier.alignByBaseline())
                    }
                }
            } else if (weather != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.weather, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(64)))
                    Gap(22)
                    Txt("${weather.temp}°", 64, weight = FontWeight.Light, maxLines = 1)
                    Gap(22)
                    Column {
                        Txt(WeatherApi.describe(weather.code), 24, weight = FontWeight.Medium, maxLines = 1)
                        Gap(4)
                        Txt("H ${weather.hi}°  ·  L ${weather.lo}°", 20, pal.fg2, maxLines = 1)
                    }
                }
            } else if (!hasLocation) {
                Txt(
                    "Tap to allow location for weather",
                    22, pal.fg2,
                    modifier = Modifier.clip(RoundedCornerShape(px(12))).clickable(onClick = onAskLocation).padding(vertical = px(18)),
                )
            } else {
                Txt("Weather appears when the screen is online", 22, pal.fg2, modifier = Modifier.padding(vertical = px(18)))
            }
        }
    }
}

// ---------- Now playing ----------

private fun clock(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun MediaPanel(media: MediaState, modifier: Modifier) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.playing) {
        tick = SystemClock.elapsedRealtime()
        while (media.playing) {
            delay(500)
            tick = SystemClock.elapsedRealtime()
        }
    }

    if (!media.hasAccess) {
        Row(modifier.panel().padding(horizontal = px(28)), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.music, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(56)))
            Gap(22)
            Column(Modifier.weight(1f)) {
                Txt("Show what's playing", 28, weight = FontWeight.SemiBold, maxLines = 1)
                Gap(6)
                Txt("Allow notification access once, for music and Google Maps directions.", 19, pal.fg2, maxLines = 2, lineHeight = 25)
            }
            Gap(16)
            PillButton("Allow", pal.accent, pal.onAccent) { Sys.openMediaAccess(ctx) }
        }
        return
    }

    Row(modifier.panel().padding(horizontal = px(28), vertical = px(24)), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(px(18)))
                .background(pal.accentSoft)
                .clickable(enabled = media.packageName != null) { media.openPlayer(ctx) },
            contentAlignment = Alignment.Center,
        ) {
            val art = media.art
            if (art != null) {
                Image(art, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Ic.music, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(64)))
            }
        }
        Gap(24)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(px(12))).clickable(enabled = media.packageName != null) { media.openPlayer(ctx) },
            ) {
                Txt(media.title ?: "Nothing playing", 30, weight = FontWeight.SemiBold, maxLines = 1)
                Gap(4)
                Txt(
                    media.artist?.takeIf { it.isNotBlank() } ?: media.source ?: if (media.title == null) "Start music in CarPlay or any app" else "",
                    22,
                    pal.fg2,
                    maxLines = 1,
                )
            }
            if (media.duration > 0) {
                val pos = media.position(tick)
                val frac = (pos.toFloat() / media.duration).coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(clock(pos), 16, pal.fg2, tabular = true, maxLines = 1)
                    Gap(12)
                    Box(Modifier.weight(1f).height(px(6)).clip(RoundedCornerShape(px(3))).background(pal.line)) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(px(3))).background(pal.accent))
                    }
                    Gap(12)
                    Txt(clock(media.duration), 16, pal.fg2, tabular = true, maxLines = 1)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(px(10)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (media.canSeek) SeekButton("−10") { media.seekBy(-10_000) }
                RoundButton(Ic.prev, 62, Color.Transparent, pal.fg, 34) { media.previous() }
                RoundButton(if (media.playing) Ic.pause else Ic.play, 76, pal.accent, pal.onAccent, 34) { media.playPause() }
                RoundButton(Ic.next, 62, Color.Transparent, pal.fg, 34) { media.next() }
                if (media.canSeek) SeekButton("+10") { media.seekBy(10_000) }
            }
        }
    }
}

@Composable
private fun SeekButton(label: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.size(px(54)).clip(CircleShape).background(pal.line).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, 17, weight = FontWeight.SemiBold, tabular = true, maxLines = 1)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, size: Number, bg: Color, tint: Color, iconSize: Number, onClick: () -> Unit) {
    Box(
        Modifier.size(px(size)).clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(px(iconSize)))
    }
}

@Composable
internal fun PillButton(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        Modifier.height(px(64)).clip(RoundedCornerShape(px(18))).background(bg).clickable(onClick = onClick).padding(horizontal = px(32)),
        contentAlignment = Alignment.Center,
    ) {
        Txt(text, 22, fg, FontWeight.SemiBold, maxLines = 1)
    }
}

// ---------- Shortcuts ----------

@Composable
private fun Shortcuts(store: Store, apps: List<AppEntry>, media: MediaState, onPick: (Int) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(px(20))) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(20))) {
            SlotTile(0, store, apps, media, onPick, Modifier.weight(1f))
            SlotTile(1, store, apps, media, onPick, Modifier.weight(1f))
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(20))) {
            SlotTile(2, store, apps, media, onPick, Modifier.weight(1f))
            TileCard("All apps", "Everything else", Ic.grid, null, onClick = { onPick(-1) }, onLong = null, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SlotTile(slot: Int, store: Store, apps: List<AppEntry>, media: MediaState, onPick: (Int) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val saved = store.tile(slot)
    val chosen = saved?.let { c -> apps.firstOrNull { it.component == c } }
    val auto = if (chosen == null) Apps.findDefault(apps, slot) else null
    val target = chosen ?: auto
    val autoBrave = slot == 2 && auto != null && auto.component.packageName.startsWith(Apps.BRAVE)
    val sub = when {
        chosen != null -> "Hold to change"
        slot == 2 && auto != null && !autoBrave -> "YouTube app"
        auto != null -> SLOT_SUBS[slot]
        else -> "Hold to choose an app"
    }
    TileCard(
        title = chosen?.label ?: SLOT_TITLES[slot],
        sub = sub,
        icon = SLOT_ICONS[slot],
        appIcon = chosen?.let { Apps.icon(ctx, it.component) },
        onClick = {
            if (autoBrave && auto != null) {
                Apps.openYoutubeInBrave(ctx, auto.component.packageName, alreadyPlaying = media.packageName == auto.component.packageName)
            } else if (target == null || !Apps.launch(ctx, target.component)) {
                onPick(slot)
            }
        },
        onLong = { onPick(slot) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TileCard(
    title: String,
    sub: String,
    icon: ImageVector,
    appIcon: ImageBitmap?,
    onClick: () -> Unit,
    onLong: (() -> Unit)?,
    modifier: Modifier,
) {
    val pal = LocalPal.current
    Column(
        modifier
            .fillMaxHeight()
            .panel()
            .combinedClickable(onLongClick = onLong, onClick = onClick)
            .padding(px(28)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (appIcon != null) {
            Image(appIcon, contentDescription = null, modifier = Modifier.size(px(64)))
        } else {
            Icon(icon, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(60)))
        }
        Column {
            Txt(title, 28, weight = FontWeight.SemiBold, maxLines = 1)
            Gap(4)
            Txt(sub, 18, pal.fg2, maxLines = 1)
        }
    }
}

// ---------- Bottom bar ----------

@Composable
private fun BottomBar(
    store: Store,
    media: MediaState,
    obd: ObdManager,
    service: ServiceStore,
    onCarHealth: () -> Unit,
    onTrips: () -> Unit,
    apps: List<AppEntry>,
    resumeTick: Int,
    customOpen: Boolean,
    onCustomize: () -> Unit,
    modifier: Modifier,
) {
    val ctx = LocalContext.current
    val pal = LocalPal.current

    var wifi by remember { mutableStateOf(Sys.wifiOn(ctx)) }
    var bt by remember { mutableStateOf(Sys.btOn()) }
    var hotspot by remember { mutableStateOf(Sys.hotspotOn(ctx)) }
    LaunchedEffect(resumeTick) {
        while (true) {
            wifi = Sys.wifiOn(ctx)
            bt = Sys.btOn()
            hotspot = Sys.hotspotOn(ctx)
            delay(2000)
        }
    }

    Row(
        modifier.panel().padding(horizontal = px(28)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeSwitch(store, itemWidth = 112)

        Row(horizontalArrangement = Arrangement.spacedBy(px(12))) {
            val codeCount = obd.codes?.size ?: 0
            val serviceSoon = service.dueSoon(System.currentTimeMillis())
            val tyres = obd.worstTyre()
            Quick(
                Ic.pulse,
                "Car health",
                false,
                badge = when {
                    codeCount > 0 -> "$codeCount"
                    tyres > 0 || serviceSoon -> "!"
                    else -> null
                },
                badgeColor = if (codeCount > 0 || tyres == 2) Color(0xFFE5484D) else Color(0xFFF5A524),
                onClick = onCarHealth,
            )
            Quick(Ic.fuel, "Trips & fuel", false, onClick = onTrips)
            // The screen sets its own backlight, so this opens the screen's own brightness control.
            Quick(Ic.sun, "Brightness", false, onLong = { Sys.openDisplaySettings(ctx) }) {
                Sys.openBrightness(ctx)
            }
            Quick(Ic.wifi, "Wi-Fi", wifi, onLong = { Sys.openWifiSettings(ctx) }) {
                val target = !wifi
                if (Sys.setWifi(ctx, target)) wifi = target else Sys.openWifiSettings(ctx)
            }
            Quick(Ic.hotspot, "Hotspot", hotspot == true, onLong = { Sys.openHotspotSettings(ctx) }) {
                Sys.openHotspotSettings(ctx)
            }
            Quick(Ic.bluetooth, "Bluetooth", bt, onLong = { Sys.openBluetoothSettings(ctx) }) {
                val target = !bt
                if (Sys.setBt(target)) bt = target else Sys.openBluetoothSettings(ctx)
            }
            Quick(Ic.screenOff, "Screen off", false) {
                Sys.open(ctx, Intent(ctx, ScreenOffActivity::class.java))
            }
            Quick(Ic.closeApps, "Close apps", false) {
                val keep = setOfNotNull(
                    (store.tile(0) ?: Apps.findDefault(apps, 0)?.component)?.packageName,
                    media.packageName,
                )
                Sys.closeApps(ctx, keep)
                Toast.makeText(ctx, "Closed apps running in the background", Toast.LENGTH_SHORT).show()
            }
            Quick(Ic.tune, "Customize", customOpen, onClick = onCustomize)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Quick(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onLong: (() -> Unit)? = null,
    badge: String? = null,
    badgeColor: Color = Color(0xFFE5484D),
    onClick: () -> Unit,
) {
    val pal = LocalPal.current
    Box {
    Column(
        Modifier
            .size(px(118), px(84))
            .clip(RoundedCornerShape(px(18)))
            .background(if (on) pal.accentSoft else Color.Transparent)
            .combinedClickable(onLongClick = onLong, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (on) pal.accent else pal.fg2, modifier = Modifier.size(px(30)))
        Gap(6)
        Txt(label, 17, weight = FontWeight.Medium, maxLines = 1)
    }
    if (badge != null) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = px(6), end = px(24))
                .size(px(26))
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            Txt(badge, 15, Color.White, FontWeight.Bold, maxLines = 1)
        }
    }
    }
}

@Composable
private fun ModeSwitch(store: Store, itemWidth: Number) {
    val pal = LocalPal.current
    Row(
        Modifier.clip(RoundedCornerShape(px(20))).background(pal.line).padding(px(6)),
        horizontalArrangement = Arrangement.spacedBy(px(4)),
    ) {
        listOf("auto" to "Auto", "light" to "Light", "dark" to "Dark").forEach { (id, label) ->
            val selected = store.mode == id
            Box(
                Modifier
                    .size(px(itemWidth), px(64))
                    .clip(RoundedCornerShape(px(16)))
                    .background(if (selected) pal.accent else Color.Transparent)
                    .clickable { store.updateMode(id) },
                contentAlignment = Alignment.Center,
            ) {
                Txt(label, 20, if (selected) pal.onAccent else pal.fg, FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

// ---------- Customize ----------

private val PRESETS = listOf(358f, 24f, 42f, 140f, 174f, 214f, 266f, 326f)

@Composable
private fun CustomizeSheet(
    store: Store,
    media: MediaState,
    resumeTick: Int,
    hasLocation: Boolean,
    photo: ImageBitmap?,
    onPickPhoto: () -> Unit,
    onAskLocation: () -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val originalHome = remember(resumeTick) { Apps.originalHome(ctx) }
    var tyrePositions by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(px(32))

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(px(1240))
                .fillMaxHeight(0.88f)
                .shadow(24.dp, shape)
                .clip(shape)
                .background(pal.sheet)
                .border(1.dp, pal.line, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = px(44), vertical = px(36)),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt("Customize", 34, weight = FontWeight.SemiBold)
                PillButton("Done", pal.accent, pal.onAccent, onClose)
            }
            Gap(28)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(px(56))) {
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Txt("Accent color", 22, weight = FontWeight.SemiBold)
                            Box(Modifier.size(px(40)).clip(RoundedCornerShape(px(12))).background(pal.accent))
                        }
                        Gap(14)
                        HueSlider(store.hue, onChange = { store.updateHue(it) }, modifier = Modifier.fillMaxWidth())
                        Gap(20)
                        Row(horizontalArrangement = Arrangement.spacedBy(px(14))) {
                            PRESETS.forEach { h ->
                                Box(
                                    Modifier
                                        .size(px(56))
                                        .clip(CircleShape)
                                        .background(Colors.accentFor(h, pal.dark))
                                        .border(px(3), if (abs(store.hue - h) < 3f) pal.fg else Color.Transparent, CircleShape)
                                        .clickable { store.updateHue(h) },
                                )
                            }
                        }
                        Gap(40)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Txt("Background darkness", 22, weight = FontWeight.SemiBold)
                            Txt("${store.dim.roundToInt()}%", 22, weight = FontWeight.Medium, tabular = true)
                        }
                        Gap(10)
                        Slider(
                            value = store.dim,
                            onValueChange = { store.updateDim(it) },
                            valueRange = 0f..80f,
                            modifier = Modifier.fillMaxWidth(),
                            colors = SliderDefaults.colors(thumbColor = pal.accent, activeTrackColor = pal.accent, inactiveTrackColor = pal.line),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Txt("Background", 22, weight = FontWeight.SemiBold)
                        Gap(14)
                        Row(horizontalArrangement = Arrangement.spacedBy(px(16))) {
                            Thumb(store.bg == "dunes", onClick = { store.updateBg("dunes") }) {
                                Dunes(pal.dark, Modifier.fillMaxSize())
                                Txt("Dunes", 16, Color.White, FontWeight.SemiBold, Modifier.align(Alignment.BottomStart).padding(start = px(12), bottom = px(8)))
                            }
                            Thumb(
                                store.bg == "photo",
                                onClick = { if (photo != null && store.bg != "photo") store.updateBg("photo") else onPickPhoto() },
                            ) {
                                if (photo != null) {
                                    Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    Txt(
                                        if (store.bg == "photo") "Tap to change" else "Your photo",
                                        16, Color.White, FontWeight.SemiBold,
                                        Modifier.align(Alignment.BottomStart).padding(start = px(12), bottom = px(8)),
                                    )
                                } else {
                                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Ic.image, contentDescription = null, tint = pal.fg2, modifier = Modifier.size(px(30)))
                                        Gap(6)
                                        Txt("Your photo…", 16, weight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Thumb(store.bg == "solid", onClick = { store.updateBg("solid") }, bg = pal.ground) {
                                Txt("Solid", 16, pal.fg, FontWeight.SemiBold, Modifier.align(Alignment.BottomStart).padding(start = px(12), bottom = px(8)))
                            }
                        }
                        Gap(40)
                        Txt("Light / dark", 22, weight = FontWeight.SemiBold)
                        Gap(14)
                        ModeSwitch(store, itemWidth = 150)
                        Gap(12)
                        Txt("Auto turns dark at sunset and light at sunrise. Light or Dark stays fixed until you switch back.", 18, pal.fg2)
                    }
                }

                Gap(40)
                Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
                Gap(28)
                Txt("Setup", 22, weight = FontWeight.SemiBold)
                Gap(8)
                SetupRow("Use as home screen", "Choose which home screen opens when you press Home.", "Choose") { Sys.openHomeSettings(ctx) }
                if (originalHome != null) {
                    SetupRow(
                        "Original home screen",
                        "Open the screen's old home screen. Pressing Home brings you back here.",
                        "Open",
                    ) { Apps.openHome(ctx, originalHome.component) }
                }
                SetupRow("What's playing", "Lets the home screen show and control music.", if (media.hasAccess) null else "Allow") { Sys.openMediaAccess(ctx) }
                SetupRow("Weather", "Uses the screen's location for local weather and sunset times.", if (hasLocation) null else "Allow", onAskLocation)
                SetupRow("Shortcuts", "Put the shortcuts back to the apps they started with.", "Reset") { store.resetTiles() }
                SetupRow("Tyre positions", "After a tyre rotation, tell the app which sensor is on which wheel.", "Change") { tyrePositions = true }
            }
        }
        if (tyrePositions) TyrePositionsDialog(Car.obd, onClose = { tyrePositions = false })
    }
}

@Composable
private fun Thumb(selected: Boolean, onClick: () -> Unit, bg: Color = Color.Transparent, content: @Composable BoxScope.() -> Unit) {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(px(18))
    Box(
        Modifier
            .size(px(168), px(104))
            .clip(shape)
            .background(bg)
            .border(px(3), if (selected) pal.accent else pal.line, shape)
            .clickable(onClick = onClick),
        content = content,
    )
}

@Composable
private fun SetupRow(title: String, desc: String, action: String?, onAction: () -> Unit) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = px(12)), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(title, 20, weight = FontWeight.Medium)
            Gap(2)
            Txt(desc, 17, pal.fg2)
        }
        if (action != null) {
            PillButton(action, pal.accentSoft, pal.accent, onAction)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.check, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(26)))
                Gap(8)
                Txt("On", 20, pal.fg2, FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun HueSlider(hue: Float, onChange: (Float) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(onChange)
    val thumb = px(44)
    val thumbPx = with(LocalDensity.current) { thumb.toPx() }
    BoxWithConstraints(modifier.height(px(48))) {
        val w = constraints.maxWidth.toFloat()
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(px(28))
                .clip(RoundedCornerShape(px(14)))
                .background(Brush.horizontalGradient((0..6).map { Colors.hsl(it * 60f, 0.75f, 0.55f) })),
        )
        val x = (hue / 360f) * (w - thumbPx)
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(x.roundToInt(), 0) }
                .size(thumb)
                .shadow(4.dp, CircleShape)
                .background(Color.White, CircleShape)
                .border(px(3), Color(0xFF11151B), CircleShape),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(w, thumbPx) {
                    fun set(xPos: Float) {
                        current(((xPos - thumbPx / 2f) / (w - thumbPx)).coerceIn(0f, 1f) * 360f)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        set(down.position.x)
                        down.consume()
                        drag(down.id) { change ->
                            set(change.position.x)
                            change.consume()
                        }
                    }
                },
        )
    }
}

// ---------- App list ----------

@Composable
private fun AppDrawer(apps: List<AppEntry>, slot: Int, originalHome: AppEntry?, onChoose: (AppEntry) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val shape = RoundedCornerShape(px(32))
    val title = if (slot < 0) "All apps" else "Choose an app for “${SLOT_TITLES[slot]}”"

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(px(40))
                .clip(shape)
                .background(pal.sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(px(32)),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt(title, 34, weight = FontWeight.SemiBold, maxLines = 1)
                PillButton("Close", pal.line, pal.fg, onClose)
            }
            Gap(20)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(px(180)),
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(px(12)),
                horizontalArrangement = Arrangement.spacedBy(px(12)),
            ) {
                if (slot < 0 && originalHome != null) {
                    item(key = "original-home") {
                        AppCell(originalHome, "Original home screen") {
                            Apps.openHome(ctx, originalHome.component)
                            onClose()
                        }
                    }
                }
                items(apps, key = { it.component.flattenToString() }) { app ->
                    AppCell(app, app.label) { onChoose(app) }
                }
            }
        }
    }
}

@Composable
private fun AppCell(app: AppEntry, label: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    Column(
        Modifier.clip(RoundedCornerShape(px(20))).clickable(onClick = onClick).padding(px(12)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val icon = remember(app.component) { Apps.icon(ctx, app.component) }
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(px(88)))
        } else {
            Box(Modifier.size(px(88)).clip(RoundedCornerShape(px(20))).background(pal.line))
        }
        Gap(10)
        Txt(label, 18, align = TextAlign.Center, maxLines = 2)
    }
}
