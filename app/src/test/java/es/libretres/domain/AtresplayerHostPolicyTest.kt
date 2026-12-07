package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val UNAPPROVED = AtresplayerHostPolicy(setOf("atresplayer.com", "atresmedia.com", "antena3.com"))

private val FORBIDDEN = listOf(
    "http://api.atresplayer.com/client/v1/page/channel/x",
    "https://api.atresplayer.com:8443/client/v1/page/channel/x",
    "https://user:pass@api.atresplayer.com/client/v1/page/channel/x",
    "https://atresplayer.com.evil.example/client/v1/page/channel/x",
    "https://example.com/x",
    "ftp://api.atresplayer.com/x",
    "no-es-una-url",
)

class AtresplayerHostPolicyTest {
    @Test
    fun `acepta los hosts de la API y de las imágenes`() {
        assertTrue(UNAPPROVED.isAllowed("https://api.atresplayer.com/client/v1/page/channel/5a"))
        assertTrue(UNAPPROVED.isAllowed("https://imagenes.atresplayer.com/atp/clipping/x/720x540.jpg"))
        assertTrue(UNAPPROVED.isAllowed("https://properties.atresplayer.com/properties/v1/find/properties?key=channels"))
        assertTrue(UNAPPROVED.isAllowed("https://nogeovod-fy.atresmedia.com/vsg/_definst_/x/playlist.m3u8"))
        assertTrue(UNAPPROVED.isAllowed("https://atresplayer.com/"))
    }

    @Test
    fun `rechaza esquemas, puertos, credenciales y dominios ajenos`() {
        FORBIDDEN.forEach { url ->
            assertFalse("debería rechazar $url", UNAPPROVED.isAllowed(url))
        }
    }

    @Test
    fun `eleva http a https al sanear`() {
        assertEquals(
            "https://imagenes.atresplayer.com/a/",
            UNAPPROVED.sanitize("http://imagenes.atresplayer.com/a/"),
        )
    }

    @Test
    fun `sanitize devuelve null para un host no permitido`() {
        assertNull(UNAPPROVED.sanitize("https://example.com/a.jpg"))
        assertNull(UNAPPROVED.sanitize("http://"))
    }

    @Test
    fun `requireAllowed explica el motivo`() {
        val error = runCatching {
            UNAPPROVED.requireAllowed(java.net.URI("https://example.com/x"))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals("Host no permitido", error?.message)
    }
}
