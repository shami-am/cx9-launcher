package app.cx9.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Everything that keeps running while another app (TLink, Maps, Brave) is in front:
 * GPS speed and distance, the OBD adapter, the service odometer and the trip computer.
 */
object Car {
    lateinit var service: ServiceStore
        private set
    lateinit var trips: TripStore
        private set
    lateinit var obd: ObdManager
        private set
    lateinit var speed: SpeedState
        private set

    private var ready = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val app = ctx.applicationContext
        service = ServiceStore(app)
        trips = TripStore(app)
        obd = ObdManager(app, service, trips)
        speed = SpeedState(app) { km ->
            trips.addGpsKm(km)
            if (obd.status != ObdStatus.Connected) service.addGpsDistance(km)
        }
        service.addToBackup = { it.put("trips", trips.toJson()) }
        service.onRestore = { j -> j.optJSONObject("trips")?.let { trips.restore(it) } }
        trips.onChanged = { service.backup() }

        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        scope.launch {
            while (true) {
                val gps = if (speed.fresh()) speed.kmh else null
                val moving = (gps ?: obd.carSpeed() ?: 0) >= 5
                val pos = speed.freshPosition()
                trips.tick(power.isInteractive, obd.engineRunning(), moving, pos?.latitude, pos?.longitude)
                delay(1_000L)
            }
        }
    }

    fun start(ctx: Context) {
        init(ctx)
        speed.start()
        obd.resume()
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DriveService::class.java))
        } catch (e: Exception) {
            // Without the service, recording continues only while the home screen is showing.
        }
    }

    fun saveAll() {
        if (!ready) return
        service.save()
        trips.save()
        service.backup()
    }
}

/** Keeps the app counted as "in use" so GPS and the adapter keep reporting while other apps are on screen. */
class DriveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Car.init(this)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Trip computer", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_trip)
            .setContentTitle("CX-9 Home")
            .setContentText("Recording trips and car data")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            startForeground(1, n)
        } catch (e: Exception) {
        }
        Car.speed.start()
        Car.obd.resume()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        Car.saveAll()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "trip"
    }
}
