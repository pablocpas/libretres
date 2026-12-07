package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourcePolicyTest {
    private fun hls(src: String = "https://cdn/x/playlist.m3u8", drm: String? = null) =
        PlaybackSource("application/vnd.apple.mpegurl", src, drm)

    private fun dash(src: String = "https://cdn/x/manifest.mpd", drm: String? = null) =
        PlaybackSource("application/dash+xml", src, drm)

    @Test
    fun `prefiere HLS sobre DASH`() {
        val chosen = PlaybackSourcePolicy.choose(listOf(dash(), hls()))
        assertEquals("application/vnd.apple.mpegurl", chosen?.type)
    }

    @Test
    fun `descarta las fuentes con Widevine`() {
        val chosen = PlaybackSourcePolicy.choose(
            listOf(hls(drm = "https://license/widevine"), dash()),
        )
        assertEquals("application/dash+xml", chosen?.type)
    }

    @Test
    fun `descarta las variantes con anuncios insertados`() {
        val ssai = PlaybackSource("application/hls+ssai", "https://cdn/ssai/master.m3u8")
        val chosen = PlaybackSourcePolicy.choose(listOf(ssai, dash()))
        assertEquals("application/dash+xml", chosen?.type)
    }

    @Test
    fun `sin fuentes en claro devuelve null y lo detecta`() {
        val sources = listOf(hls(drm = "https://license/widevine"))
        assertNull(PlaybackSourcePolicy.choose(sources))
        assertTrue(PlaybackSourcePolicy.hasOnlyProtected(sources))
    }

    @Test
    fun `una lista vacía no es contenido protegido`() {
        assertFalse(PlaybackSourcePolicy.hasOnlyProtected(emptyList()))
        assertNull(PlaybackSourcePolicy.choose(emptyList()))
    }

    @Test
    fun `ignora fuentes sin src`() {
        val chosen = PlaybackSourcePolicy.choose(
            listOf(PlaybackSource("application/vnd.apple.mpegurl", "  "), dash()),
        )
        assertEquals("application/dash+xml", chosen?.type)
    }

    @Test
    fun `traduce los tipos de la API a los que entiende Media3`() {
        // Un tipo no reconocido hace que Media3 use un reproductor progresivo y el
        // manifiesto falle: esto es lo que dejaba sin reproducir todo el catálogo.
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType("application/vnd.apple.mpegurl"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType("application/hls+legacy"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType("application/hls+legacyv3"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType("application/hls+ssai"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType("application/x-mpegURL"))

        assertEquals(PlaybackSourcePolicy.MEDIA3_DASH, PlaybackSourcePolicy.media3MimeType("application/dash+xml"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_DASH, PlaybackSourcePolicy.media3MimeType("application/dashvo+xml"))
        assertEquals(PlaybackSourcePolicy.MEDIA3_DASH, PlaybackSourcePolicy.media3MimeType("application/dash+ssai"))
    }

    @Test
    fun `un tipo desconocido se deja a Media3 para que lo deduzca`() {
        assertNull(PlaybackSourcePolicy.media3MimeType("application/lo-que-sea"))
        assertNull(PlaybackSourcePolicy.media3MimeType(""))
    }

    @Test
    fun `el orden de la lista no cambia la elección`() {
        val a = PlaybackSourcePolicy.choose(listOf(dash(), hls()))?.src
        val b = PlaybackSourcePolicy.choose(listOf(hls(), dash()))?.src
        assertEquals(a, b)
    }
}
