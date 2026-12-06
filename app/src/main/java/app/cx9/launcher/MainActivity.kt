package app.cx9.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private lateinit var media: MediaState
    private val resumeTick = mutableIntStateOf(0)
    private val homeTick = mutableIntStateOf(0)

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                if (Photo.save(this@MainActivity, uri)) store.photoSaved()
            }
        }
    }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Car.speed.start()
        if (has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) Car.service.tryRestore()
        resumeTick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = Store(this)
        media = MediaState(this)
        // GPS, the adapter, the odometer and the trip computer live outside this screen and keep running.
        Car.start(this)
        if (has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) Car.service.tryRestore()

        // Ask once for location (weather, sunset, speed) and once for storage (the service backup file).
        val wanted = mutableListOf<String>()
        if (!store.askedLocation) {
            store.askedLocation = true
            wanted += listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (!store.askedStorage) {
            store.askedStorage = true
            wanted += listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = wanted.filter { !has(it) }
        if (missing.isNotEmpty()) askPermissions.launch(missing.toTypedArray())

        setContent {
            LauncherApp(
                store = store,
                media = media,
                speed = Car.speed,
                obd = Car.obd,
                service = Car.service,
                trips = Car.trips,
                resumeTick = resumeTick.intValue,
                homeTick = homeTick.intValue,
                hasLocation = hasLocation(),
                onPickPhoto = { pickPhoto.launch("image/*") },
                onAskLocation = { requestLocation() },
            )
        }
    }

    private fun has(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasLocation(): Boolean =
        has(Manifest.permission.ACCESS_COARSE_LOCATION) || has(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun requestLocation() {
        askPermissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    override fun onResume() {
        super.onResume()
        media.start()
        Car.start(this)
        resumeTick.intValue++
    }

    override fun onPause() {
        super.onPause()
        media.stop()
        // GPS and the adapter keep going for the trip computer; only the detailed polling slows down.
        Car.obd.pause()
        Car.saveAll()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The OBD adapter was plugged in: just (re)connect, keep whatever page is open.
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            Car.obd.resume()
            return
        }
        // Pressing Home while already home closes any open panel.
        homeTick.intValue++
    }
}
