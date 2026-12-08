package app.cx9.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.util.Locale

/** What Google Maps is navigating right now, read from its navigation notification. */
data class NavInfo(
    val key: String,
    val icon: ImageBitmap?,
    /** True when the turn arrow has a see-through background, so it can be recoloured to match the card. */
    val iconTintable: Boolean,
    val toTurn: String?,
    val instruction: String?,
    val timeLeft: String?,
    val distLeft: String?,
    val eta: String?,
    val open: PendingIntent?,
    val end: (() -> Unit)?,
)

object Nav {
    const val MAPS = "com.google.android.apps.maps"

    var current by mutableStateOf<NavInfo?>(null)
        private set

    // Kept so a "Rerouting…" update (which has no times) doesn't blank the bottom line.
    private var lastTimes: Triple<String?, String?, String?> = Triple(null, null, null)

    fun posted(ctx: Context, sbn: StatusBarNotification) {
        if (sbn.packageName != MAPS) return
        val n = sbn.notification ?: return
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val info = try {
            parse(ctx, sbn)
        } catch (e: Exception) {
            null
        }
        if (info != null && (ongoing || n.category == "navigation")) {
            current = info
        } else if (current?.key == sbn.key) {
            current = null
        }
    }

    fun removed(sbn: StatusBarNotification) {
        if (current?.key == sbn.key) clear()
    }

    fun clear() {
        current = null
        lastTimes = Triple(null, null, null)
    }

    /** Starts Google Maps turn-by-turn navigation to a place. */
    fun navigateTo(ctx: Context, lat: Double, lon: Double) {
        val uri = Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f", lat, lon))
        val i = Intent(Intent.ACTION_VIEW, uri).setPackage(MAPS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f", lat, lon))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun openMaps(ctx: Context) {
        val pi = current?.open
        if (pi != null) {
            try {
                pi.send()
                return
            } catch (_: Exception) {
            }
        }
        ctx.packageManager.getLaunchIntentForPackage(MAPS)?.let {
            try {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    // ---------- Reading the notification ----------

    // "18 min · 12 km · 7:23 PM": the parts are separated by a dot or dash with spaces around it.
    private val SPLIT = Regex("""\s+[·••·–—\-|]\s+""")
    private val DISTANCE = Regex("""^[~≈]?\s*\d[\d.,]*\s*(km|m|mi|ft|yd|كم|م|ميل|قدم)\.?$""", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""\d{1,2}[:.]\d{2}(\s?[AaPp]\.?\s?[Mm]\.?|\s?[صم])?""")
    private val DURATION = Regex(
        """(\d+\s*(h|hr|hrs|hour|hours|ساعة|ساعات|س)\.?\s*)?\d+\s*(min|mins|minute|minutes|دقيقة|دقائق|د)\.?|\d+\s*(h|hr|hrs|hour|hours|ساعة|ساعات)\.?""",
        RegexOption.IGNORE_CASE,
    )
    private val END_WORDS = Regex("""exit|end|stop|إنهاء|خروج|إيقاف""", RegexOption.IGNORE_CASE)

    /** Arabic-Indic digits to 0-9, so the patterns above match either way. */
    private fun latin(s: String): String {
        val b = StringBuilder(s.length)
        for (c in s) {
            b.append(
                when (c) {
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    '٫' -> '.'
                    '٬' -> ','
                    else -> c
                },
            )
        }
        return b.toString().replace(' ', ' ').replace(' ', ' ').trim()
    }

    private fun isDistance(s: String) = DISTANCE.matches(s.trim())

    private class Found {
        val texts = mutableListOf<Pair<String?, String>>() // view name (or extra) → text
        var icon: Bitmap? = null
        var endButton: View? = null
    }

    private fun parse(ctx: Context, sbn: StatusBarNotification): NavInfo? {
        val n = sbn.notification
        val f = Found()
        val ex = n.extras
        fun extra(name: String, key: String) {
            ex?.getCharSequence(key)?.toString()?.let { latin(it) }?.takeIf { it.isNotEmpty() }?.let { f.texts += name to it }
        }
        extra("x_title", Notification.EXTRA_TITLE)
        extra("x_text", Notification.EXTRA_TEXT)
        extra("x_sub", Notification.EXTRA_SUB_TEXT)
        extra("x_big", Notification.EXTRA_BIG_TEXT)
        extra("x_info", Notification.EXTRA_INFO_TEXT)

        // Google Maps draws its own layout; inflate it in Maps' context and read the text and arrow from it.
        try {
            val mctx = ctx.createPackageContext(MAPS, Context.CONTEXT_IGNORE_SECURITY)
            @Suppress("DEPRECATION")
            val views = listOfNotNull(n.contentView, n.bigContentView).ifEmpty {
                val b = Notification.Builder.recoverBuilder(ctx, n)
                listOfNotNull(b.createContentView(), b.createBigContentView())
            }
            for (rv in views) {
                try {
                    walk(mctx, rv.apply(mctx, FrameLayout(mctx)), f)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }

        val icon = f.icon ?: (ex?.get(Notification.EXTRA_LARGE_ICON) as? Bitmap)
            ?: try {
                n.getLargeIcon()?.loadDrawable(ctx)?.toBitmap()
            } catch (e: Exception) {
                null
            }

        fun named(vararg names: String) = f.texts.firstOrNull { it.first in names }?.second

        // Bottom line: time left · distance left · arrival time.
        var timeLeft: String? = null
        var distLeft: String? = null
        var eta: String? = null
        var timeLine: String? = null
        val ordered = f.texts.sortedBy { if (it.first in setOf("nav_time", "header_text", "x_sub")) 0 else 1 }
        for ((_, t) in ordered) {
            val parts = t.split(SPLIT)
            if (parts.size >= 3 && DURATION.containsMatchIn(parts[0]) && CLOCK.containsMatchIn(parts.last())) {
                timeLine = t
                timeLeft = parts[0].trim()
                distLeft = parts.drop(1).dropLast(1).firstOrNull { isDistance(it) }?.trim()
                eta = CLOCK.find(parts.last())?.value
                break
            }
        }
        if (timeLine == null) {
            for ((_, t) in f.texts) {
                if (eta == null && Regex("""ETA|arriv|وصول""", RegexOption.IGNORE_CASE).containsMatchIn(t)) eta = CLOCK.find(t)?.value
                if (timeLeft == null) {
                    val d = DURATION.find(t)?.value
                    if (d != null && !CLOCK.containsMatchIn(t)) timeLeft = d.trim()
                }
            }
        }

        // Next turn: "300 m · Turn right onto King Fahd Rd", or a distance and a description on separate lines.
        var toTurn: String? = null
        var instruction: String? = null
        val navTitle = named("nav_title")
        val navDesc = named("nav_description")
        if (navTitle != null) {
            if (isDistance(navTitle)) {
                toTurn = navTitle
                instruction = navDesc
            } else {
                val p = navTitle.split(SPLIT)
                if (p.size >= 2 && isDistance(p[0])) {
                    toTurn = p[0]
                    instruction = p.drop(1).joinToString(" · ")
                } else {
                    instruction = listOfNotNull(navTitle, navDesc).joinToString(" ")
                }
            }
        }
        if (instruction == null && toTurn == null) {
            val title = named("lockscreen_directions", "x_title", "title")
            if (title != null && title != timeLine) {
                val p = title.split(SPLIT)
                if (p.size >= 2 && isDistance(p[0])) {
                    toTurn = p[0]
                    instruction = p.drop(1).joinToString(" · ")
                } else if (isDistance(title)) {
                    toTurn = title
                } else {
                    instruction = title
                }
            }
        }
        if (instruction == null) {
            // The second line, unless it's the time line or an arrival line.
            instruction = named("lockscreen_oneliner", "x_text", "text")
                ?.takeIf { it != timeLine && !CLOCK.containsMatchIn(it) }
        }
        if (toTurn == null && instruction == null) return null
        // Maps has other lasting notifications (location sharing and so on): only a turn or arrival times count,
        // except for an update to the navigation already showing (such as "Rerouting…").
        val sure = n.category == "navigation" || toTurn != null || timeLine != null || eta != null
        if (!sure && sbn.key != current?.key) return null

        if (timeLeft == null && distLeft == null && eta == null && sbn.key == current?.key) {
            // Rerouting and similar: keep the last known times.
            timeLeft = lastTimes.first
            distLeft = lastTimes.second
            eta = lastTimes.third
        } else {
            lastTimes = Triple(timeLeft, distLeft, eta)
        }

        val end: (() -> Unit)? = n.actions?.firstOrNull { it.title != null && END_WORDS.containsMatchIn(it.title) }?.actionIntent?.let { pi ->
            {
                try {
                    pi.send()
                } catch (_: Exception) {
                }
                Unit
            }
        } ?: f.endButton?.let { b -> { b.performClick(); Unit } }

        val bmp = icon?.let { it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) }
        val tintable = bmp != null && bmp.width > 2 && bmp.height > 2 &&
            android.graphics.Color.alpha(bmp.getPixel(0, 0)) < 32 &&
            android.graphics.Color.alpha(bmp.getPixel(bmp.width - 1, bmp.height - 1)) < 32
        return NavInfo(
            key = sbn.key,
            icon = bmp?.asImageBitmap(),
            iconTintable = tintable,
            toTurn = toTurn,
            instruction = instruction,
            timeLeft = timeLeft,
            distLeft = distLeft,
            eta = eta,
            open = n.contentIntent,
            end = end,
        )
    }

    private fun walk(mctx: Context, v: View, f: Found) {
        val name = try {
            if (v.id > 0) mctx.resources.getResourceEntryName(v.id) else null
        } catch (e: Exception) {
            null
        }
        when (v) {
            is Button -> if (name == "dismiss_nav" || name == "action0") f.endButton = v
            is TextView -> v.text?.toString()?.let { latin(it) }?.takeIf { it.isNotEmpty() && v.visibility == View.VISIBLE }?.let { f.texts += name to it }
            is ImageView -> if (name == "nav_notification_icon" || (name == "right_icon" && f.icon == null)) {
                (v.drawable as? BitmapDrawable)?.bitmap?.let { f.icon = it }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(mctx, v.getChildAt(i), f)
    }
}

// ---------- The card on the home screen ----------

@Composable
fun NavPanel(trips: TripStore, speed: SpeedState, modifier: Modifier) {
    val nav = Nav.current
    if (nav != null) NavigatingCard(nav, modifier) else NavigateCard(trips, speed, modifier)
}

@Composable
private fun NavigatingCard(nav: NavInfo, modifier: Modifier) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    Column(
        modifier.panel().clickable { Nav.openMaps(ctx) }.padding(start = px(28), end = px(28), top = px(24), bottom = px(20)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(px(112)).clip(RoundedCornerShape(px(22))).background(pal.accent),
                contentAlignment = Alignment.Center,
            ) {
                val icon = nav.icon
                if (icon != null) {
                    Image(
                        icon,
                        contentDescription = null,
                        colorFilter = if (nav.iconTintable) ColorFilter.tint(pal.onAccent) else null,
                        modifier = Modifier.size(px(84)),
                    )
                } else {
                    Icon(Ic.nav, contentDescription = null, tint = pal.onAccent, modifier = Modifier.size(px(60)))
                }
            }
            Gap(24)
            Column(Modifier.weight(1f)) {
                val t = nav.toTurn
                if (t != null) {
                    val m = Regex("""^([~≈]?\s*[\d.,]+)\s*(.*)$""").find(t)
                    Row {
                        Txt(m?.groupValues?.get(1) ?: t, 56, weight = FontWeight.Light, tabular = true, maxLines = 1, lineHeight = 60, modifier = Modifier.alignByBaseline())
                        if (m != null) Txt(" " + m.groupValues[2], 26, pal.fg2, FontWeight.Medium, maxLines = 1, modifier = Modifier.alignByBaseline())
                    }
                    Gap(4)
                }
                nav.instruction?.let {
                    Txt(it, if (t == null) 30 else 24, weight = FontWeight.Medium, maxLines = 2, lineHeight = if (t == null) 38 else 30)
                }
            }
            nav.end?.let { end ->
                Gap(14)
                Box(
                    Modifier
                        .align(Alignment.Top)
                        .height(px(48))
                        .clip(RoundedCornerShape(px(14)))
                        .background(pal.line)
                        .clickable(onClick = end)
                        .padding(horizontal = px(18)),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("End", 18, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val green = if (pal.dark) Color(0xFF6FD08C) else Color(0xFF1E7A3C)
            Txt(nav.timeLeft ?: "—", 28, green, FontWeight.SemiBold, tabular = true, maxLines = 1)
            nav.distLeft?.let {
                Gap(22)
                Txt(it, 24, pal.fg2, tabular = true, maxLines = 1)
            }
            Spacer1()
            nav.eta?.let {
                Txt("Arrive ", 24, pal.fg2, maxLines = 1)
                Txt(it, 28, weight = FontWeight.SemiBold, tabular = true, maxLines = 1)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Spacer1() = Box(Modifier.weight(1f))

/** Not navigating: start Google Maps navigation to one of your homes in one tap, or open Maps to search. */
@Composable
private fun NavigateCard(trips: TripStore, speed: SpeedState, modifier: Modifier) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val here = speed.freshPosition()
    val lat = here?.latitude ?: speed.lastLat
    val lon = here?.longitude ?: speed.lastLon
    val homes = trips.homes.take(2)
    Column(
        modifier.panel().padding(start = px(28), end = px(28), top = px(22), bottom = px(24)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt("NAVIGATE", 18, pal.fg2, FontWeight.SemiBold, maxLines = 1)
        Row(Modifier.fillMaxWidth().height(px(120)), horizontalArrangement = Arrangement.spacedBy(px(16))) {
            if (homes.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(px(20))).background(pal.line).padding(horizontal = px(20)),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Txt("Your homes show here", 22, weight = FontWeight.SemiBold, maxLines = 1)
                    Gap(4)
                    Txt("Add them in Trips & fuel → Homes", 18, pal.fg2, maxLines = 1)
                }
            }
            homes.forEach { h ->
                val d = if (lat != null && lon != null) h.metresTo(lat, lon) else null
                val sub = when {
                    d == null -> "Start navigation"
                    d <= HOME_RADIUS_M -> "You're here"
                    d < 1_000 -> "${d.toInt()} m away"
                    else -> String.format(Locale.US, "%.1f km away", d / 1_000)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(px(20)))
                        .background(pal.line)
                        .clickable { Nav.navigateTo(ctx, h.lat, h.lon) }
                        .padding(horizontal = px(20)),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ic.home, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(28)))
                        Gap(10)
                        Txt(h.name, 24, weight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Gap(6)
                    Txt(sub, 19, pal.fg2, tabular = true, maxLines = 1)
                }
            }
            Column(
                Modifier
                    .width(px(120))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(px(20)))
                    .background(pal.line)
                    .clickable { Nav.openMaps(ctx) },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Ic.search, contentDescription = null, tint = pal.accent, modifier = Modifier.size(px(32)))
                Gap(8)
                Txt("Search", 19, weight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
