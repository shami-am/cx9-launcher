package app.cx9.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Android only shares other apps' music sessions with apps that have notification access.
 * The same access lets the home screen read Google Maps' navigation notification (next turn, time left, arrival).
 */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        try {
            activeNotifications?.forEach { Nav.posted(this, it) }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) Nav.posted(this, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) Nav.removed(sbn)
    }

    override fun onListenerDisconnected() = Nav.clear()
}

/** Whatever is playing right now, from any app (TLink included, if it shares its music with Android). */
class MediaState(private val ctx: Context) {
    var hasAccess by mutableStateOf(false)
        private set
    var title by mutableStateOf<String?>(null)
        private set
    var artist by mutableStateOf<String?>(null)
        private set
    var source by mutableStateOf<String?>(null)
        private set
    var packageName by mutableStateOf<String?>(null)
        private set
    var art by mutableStateOf<ImageBitmap?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var canSeek by mutableStateOf(false)
        private set

    private var position0 = 0L
    private var updatedAt = 0L
    private var speed = 1f

    private val manager = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listener = ComponentName(ctx, MediaListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = readMeta(metadata)
        override fun onPlaybackStateChanged(state: PlaybackState?) = readState(state)
        override fun onSessionDestroyed() = refresh()
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    fun start() {
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
            hasAccess = true
            pick(manager.getActiveSessions(listener))
        } catch (e: SecurityException) {
            hasAccess = false
        }
    }

    fun stop() {
        try {
            manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        } catch (e: Exception) {
        }
        controller?.unregisterCallback(callback)
        controller = null
    }

    fun refresh() {
        try {
            pick(manager.getActiveSessions(listener))
        } catch (e: SecurityException) {
            hasAccess = false
        }
    }

    private fun pick(list: List<MediaController>?) {
        val chosen = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (chosen?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = chosen
            chosen?.registerCallback(callback, handler)
        }
        packageName = chosen?.packageName
        source = chosen?.packageName?.let { pkg ->
            try {
                val pm = ctx.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                null
            }
        }
        readMeta(chosen?.metadata)
        readState(chosen?.playbackState)
    }

    private fun readMeta(m: MediaMetadata?) {
        title = m?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        artist = (m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
            ?.takeIf { it.isNotBlank() }
        duration = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val bmp: Bitmap? = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        art = bmp?.asImageBitmap()
    }

    private fun readState(s: PlaybackState?) {
        playing = s?.state == PlaybackState.STATE_PLAYING
        canSeek = s != null && (s.actions and PlaybackState.ACTION_SEEK_TO) != 0L
        position0 = s?.position ?: 0L
        updatedAt = s?.lastPositionUpdateTime ?: 0L
        speed = s?.playbackSpeed ?: 1f
    }

    /** Playback position now, counting forward from the last update while it plays. */
    fun position(elapsedRealtime: Long): Long {
        val p = if (playing && updatedAt > 0) position0 + ((elapsedRealtime - updatedAt) * speed).toLong() else position0
        return if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    /** Jumps back or forward by [ms] (videos in Brave, podcasts, and so on). */
    fun seekBy(ms: Long) {
        val c = controller ?: return
        var target = (position(android.os.SystemClock.elapsedRealtime()) + ms).coerceAtLeast(0L)
        if (duration > 0) target = target.coerceAtMost(duration)
        c.transportControls.seekTo(target)
    }

    /** Brings up whichever app is playing. */
    fun openPlayer(ctx: Context) {
        try {
            val pi = controller?.sessionActivity
            if (pi != null) {
                pi.send()
                return
            }
        } catch (e: Exception) {
        }
        packageName?.let { pkg ->
            ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
                try {
                    ctx.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                }
            }
        }
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun playPause() {
        val c = controller ?: return
        if (playing) c.transportControls.pause() else c.transportControls.play()
    }
}
