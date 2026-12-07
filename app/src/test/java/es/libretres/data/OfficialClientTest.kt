package es.libretres.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Las cabeceras que manda la app oficial (5.32.2 descompilada, versión vigente 5.33.1), copiadas tal cual de su APK: una
 * diferencia de un carácter ya distingue a LibreTres de ella.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfficialClientTest {
    @Test
    fun `la api se pide como la app oficial`() {
        // `user_agent_constant` + versionName, no el respaldo «atresplayer-native-».
        assertEquals("atresplayer-native-android-5.33.1", SafeHttpsClient.USER_AGENT)
    }

    @Test
    fun `el video se pide como su reproductor`() {
        assertEquals(
            "PlayerTransversalA3Media/5.33.1 (Linux;Android 15) AndroidXMedia3/1.8.0",
            OfficialClient.playerUserAgent,
        )
    }

    @Test
    fun `las imagenes se piden con el agente del sistema, como Glide`() {
        assertEquals(System.getProperty("http.agent"), OfficialClient.imageUserAgent)
    }
}
