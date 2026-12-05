package app.cx9.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
    private val resumeTick = mutableIntStateOf(0)
    private val homeTick = mutableIntStateOf(0)

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                if (Photo.save(this@MainActivity, uri)) store.photoSaved()
            }
        }
    }

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        speed.start()
        resumeTick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = Store(this)
        media = MediaState(this)
        speed = SpeedState(this)
        if (!hasLocation() && !store.askedLocation) {
            store.askedLocation = true
            requestLocation()
        }
        setContent {
            LauncherApp(
                store = store,
                media = media,
                speed = speed,
                resumeTick = resumeTick.intValue,
                homeTick = homeTick.intValue,
                hasLocation = hasLocation(),
                onPickPhoto = { pickPhoto.launch("image/*") },
                onAskLocation = { requestLocation() },
            )
        }
    }

    private fun hasLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun requestLocation() {
        askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    override fun onResume() {
        super.onResume()
        media.start()
        speed.start()
        resumeTick.intValue++
    }

    override fun onPause() {
        super.onPause()
        media.stop()
        speed.stop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home while already home closes any open panel.
        homeTick.intValue++
    }
}
