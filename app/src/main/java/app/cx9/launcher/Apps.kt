package app.cx9.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Browser
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(val label: String, val component: ComponentName)

object Apps {
    private val icons = HashMap<ComponentName, ImageBitmap?>()

    fun list(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { AppEntry(it.loadLabel(pm).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
            .sortedBy { it.label.lowercase() }
    }

    fun launch(ctx: Context, cn: ComponentName): Boolean = try {
        ctx.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        )
        true
    } catch (e: Exception) {
        false
    }

    fun icon(ctx: Context, cn: ComponentName): ImageBitmap? = icons.getOrPut(cn) {
        try {
            ctx.packageManager.getActivityIcon(cn).toBitmap(160, 160).asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }

    /** The home screen the car screen came with (any home app other than this one and Android's fallback). */
    fun originalHome(ctx: Context): AppEntry? {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != ctx.packageName && it.activityInfo.packageName != "com.android.settings" }
            .maxByOrNull { it.priority }
            ?.let { AppEntry(it.loadLabel(pm).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
    }

    /** Package names of every home screen except this one (and Android's own fallback). */
    fun otherHomePackages(ctx: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .filter { it != ctx.packageName && it != "com.android.settings" }
            .toSet()
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cx9", Context.MODE_PRIVATE)

    /** True for 10 minutes after the user opens the old home screen on purpose. */
    fun originalHomeAllowed(ctx: Context): Boolean = System.currentTimeMillis() < prefs(ctx).getLong("allowOriginalUntil", 0L)

    fun openHome(ctx: Context, cn: ComponentName): Boolean = try {
        prefs(ctx).edit().putLong("allowOriginalUntil", System.currentTimeMillis() + 10 * 60_000L).apply()
        ctx.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: Exception) {
        false
    }

    const val BRAVE = "com.brave.browser"

    /**
     * Opens YouTube in Brave. If Brave is already playing something, it just comes to the front,
     * so the video isn't interrupted; otherwise YouTube opens in one tab that later taps reuse.
     */
    fun openYoutubeInBrave(ctx: Context, pkg: String, alreadyPlaying: Boolean) {
        if (!alreadyPlaying) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com/"))
                        .setPackage(pkg)
                        .putExtra(Browser.EXTRA_APPLICATION_ID, ctx.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                return
            } catch (e: Exception) {
            }
        }
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            try {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
            }
        }
    }

    private fun AppEntry.has(vararg words: String) =
        words.any { label.contains(it, ignoreCase = true) || component.packageName.contains(it, ignoreCase = true) }

    /** The app a shortcut opens when the user hasn't chosen one. */
    fun findDefault(apps: List<AppEntry>, slot: Int): AppEntry? = when (slot) {
        0 -> apps.firstOrNull { it.has("tlink") } ?: apps.firstOrNull { it.has("carplay", "zlink", "carlink", "autokit") }
        1 -> apps.firstOrNull { it.component.packageName == "com.google.android.apps.maps" }
            ?: apps.firstOrNull { it.label.equals("Maps", ignoreCase = true) }
        2 -> apps.firstOrNull { it.component.packageName == BRAVE }
            ?: apps.firstOrNull { it.component.packageName.startsWith(BRAVE) }
            ?: apps.firstOrNull { it.component.packageName == "com.google.android.youtube" }
        else -> null
    }
}
