package app.cx9.launcher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings

/** Quick controls: Wi-Fi, hotspot, Bluetooth, brightness, closing apps, and settings pages. */
object Sys {
    private fun wifi(ctx: Context) = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    fun wifiOn(ctx: Context): Boolean = try {
        wifi(ctx).isWifiEnabled
    } catch (e: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    fun setWifi(ctx: Context, on: Boolean): Boolean = try {
        wifi(ctx).setWifiEnabled(on)
    } catch (e: Exception) {
        false
    }

    /** Hotspot state through a hidden Android call; null when the system won't say. */
    fun hotspotOn(ctx: Context): Boolean? = try {
        WifiManager::class.java.getMethod("isWifiApEnabled").invoke(wifi(ctx)) as Boolean
    } catch (e: Exception) {
        null
    }

    @Suppress("DEPRECATION")
    fun btOn(): Boolean = try {
        BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
    } catch (e: Exception) {
        false
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun setBt(on: Boolean): Boolean = try {
        val a = BluetoothAdapter.getDefaultAdapter()
        if (a == null) false else if (on) a.enable() else a.disable()
    } catch (e: Exception) {
        false
    }

    /**
     * The TS10 drives its backlight itself, so Android's brightness setting doesn't control it.
     * This pulls down the screen's own quick panel (where its brightness slider is); if the
     * system won't allow that, it opens the display settings instead.
     */
    fun openBrightness(ctx: Context) {
        val bar = ctx.getSystemService("statusbar")
        if (bar != null) {
            for (name in listOf("expandSettingsPanel", "expandNotificationsPanel")) {
                try {
                    bar.javaClass.getMethod(name).invoke(bar)
                    return
                } catch (e: Exception) {
                }
            }
        }
        openDisplaySettings(ctx)
    }

    fun openDisplaySettings(ctx: Context) {
        if (!open(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    /** Stops apps running in the background, except the ones in [keep]. Returns how many it asked to stop. */
    fun closeApps(ctx: Context, keep: Set<String>): Int {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        var n = 0
        ctx.packageManager.getInstalledApplications(0).forEach { ai ->
            val user = ai.flags and ApplicationInfo.FLAG_SYSTEM == 0
            if (user && ai.packageName != ctx.packageName && ai.packageName !in keep) {
                try {
                    am.killBackgroundProcesses(ai.packageName)
                    n++
                } catch (e: Exception) {
                }
            }
        }
        return n
    }

    fun open(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }

    fun openWifiSettings(ctx: Context) {
        open(ctx, Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    fun openBluetoothSettings(ctx: Context) {
        open(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    fun openHotspotSettings(ctx: Context) {
        val tries = listOf(
            Intent("android.settings.TETHER_SETTINGS"),
            Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
            Intent().setClassName("com.android.settings", "com.android.settings.Settings\$TetherSettingsActivity"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
        for (i in tries) if (open(ctx, i)) return
    }

    fun openMediaAccess(ctx: Context) {
        if (!open(ctx, Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    fun openAccessibility(ctx: Context) {
        if (!open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    fun openHomeSettings(ctx: Context) {
        if (!open(ctx, Intent(Settings.ACTION_HOME_SETTINGS))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }
}
