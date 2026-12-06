package app.cx9.launcher

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * The car screen's firmware opens its own home screen at power-up, ignoring Android's
 * default-home setting. For 90 seconds after the screen starts or wakes, this watches for
 * the old home screen and presses Home, which goes to the default (CX-9 Home).
 * It stays out of the way when you open the old home screen on purpose.
 */
class StartupGuard : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var armedUntil = 0L
    private var fired = 0
    private var others: Set<String> = emptySet()

    private val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = arm()
    }

    private fun arm() {
        armedUntil = SystemClock.elapsedRealtime() + 90_000L
        fired = 0
        others = Apps.otherHomePackages(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        arm()
        try {
            registerReceiver(wake, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_USER_PRESENT) })
        } catch (e: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (SystemClock.elapsedRealtime() > armedUntil || fired >= 3) return
        if (pkg !in others) return
        if (Apps.originalHomeAllowed(this)) return
        fired++
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 400L)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            unregisterReceiver(wake)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    companion object {
        fun isOn(ctx: Context): Boolean {
            val me = ComponentName(ctx, StartupGuard::class.java)
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
