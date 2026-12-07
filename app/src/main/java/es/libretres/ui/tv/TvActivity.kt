package es.libretres.ui.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import es.libretres.LibreTresApplication
import es.libretres.ui.LinkInbox
import es.libretres.ui.theme.LibreTresTvTheme

/**
 * Actividad de Android TV. `MainActivity` le reenvía el intent cuando detecta que
 * el dispositivo es una TV, así que aquí solo vive la interfaz de diez pies.
 */
class TvActivity : ComponentActivity() {
    private val links = LinkInbox()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        links.offer(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val container = (application as LibreTresApplication).container
        if (savedInstanceState == null) links.offer(intent)
        setContent {
            LibreTresTvTheme {
                TvApp(container = container, incomingLinks = links.links)
            }
        }
    }
}
