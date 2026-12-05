package app.cx9.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

    fun openHome(ctx: Context, cn: ComponentName): Boolean = try {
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

    private fun AppEntry.has(vararg words: String) =
        words.any { label.contains(it, ignoreCase = true) || component.packageName.contains(it, ignoreCase = true) }

    /** The app a shortcut opens when the user hasn't chosen one. */
    fun findDefault(apps: List<AppEntry>, slot: Int): AppEntry? = when (slot) {
        0 -> apps.firstOrNull { it.has("tlink") } ?: apps.firstOrNull { it.has("carplay", "zlink", "carlink", "autokit") }
        1 -> apps.firstOrNull { it.component.packageName == "com.google.android.apps.maps" }
            ?: apps.firstOrNull { it.label.equals("Maps", ignoreCase = true) }
        2 -> apps.firstOrNull { a -> listOf("camera", "avin", "reverse", "rear", "backup").any { a.label.contains(it, ignoreCase = true) } }
        else -> null
    }
}
