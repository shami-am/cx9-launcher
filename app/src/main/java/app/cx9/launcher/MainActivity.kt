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
    private lateinit var speed: SpeedState
    private lateinit var service: ServiceStore
    private lateinit var obd: ObdManager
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
        speed.start()
        if (has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) service.tryRestore()
        resumeTick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = Store(this)
        media = MediaState(this)
        service = ServiceStore(this)
        obd = ObdManager(this, service)
        speed = SpeedState(this) { km -> if (obd.status != ObdStatus.Connected) service.addGpsDistance(km) }
        if (has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) service.tryRestore()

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
                speed = speed,
                obd = obd,
                service = service,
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
        speed.start()
        obd.resume()
        resumeTick.intValue++
    }

    override fun onPause() {
        super.onPause()
        media.stop()
        speed.stop()
        obd.pause()
        service.save()
        service.backup()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The OBD adapter was plugged in: just (re)connect, keep whatever page is open.
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            obd.resume()
            return
        }
        // Pressing Home while already home closes any open panel.
        homeTick.intValue++
    }
}
