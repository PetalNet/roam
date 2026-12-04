package dev.petalnet.roam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.petalnet.roam.data.Store
import dev.petalnet.roam.geo.Coordinates
import dev.petalnet.roam.geo.LatLon
import dev.petalnet.roam.sim.MockEngine
import dev.petalnet.roam.ui.MainScreen
import dev.petalnet.roam.ui.Onboarding
import dev.petalnet.roam.ui.RoamTheme
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    /** A point handed to Roam by a geo: link or shared text. */
    private var incoming by mutableStateOf<LatLon?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Configuration.getInstance().apply {
            // The OSM tile policy requires an identifying User-Agent; keep tiles in app storage.
            userAgentValue = dev.petalnet.roam.search.Nominatim.USER_AGENT
            osmdroidBasePath = File(filesDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid-tiles")
        }
        val store = Store.get(this)
        incoming = parse(intent)
        var setup by mutableStateOf(!store.onboarded || !MockEngine.isMockApp(this) || intent?.action == ACTION_SETUP)
        setContent {
            RoamTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (setup) Onboarding(onDone = { store.onboarded = true; setup = false })
                    else MainScreen(incoming = incoming, onIncomingHandled = { incoming = null }, onSetup = { setup = true })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        parse(intent)?.let { incoming = it }
    }

    private fun parse(intent: Intent?): LatLon? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.dataString?.let(Coordinates::parse)
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(Coordinates::parse)
        else -> null
    }

    companion object {
        const val ACTION_SETUP = "dev.petalnet.roam.SETUP"
    }
}
