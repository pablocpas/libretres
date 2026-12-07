package es.libretres.playback

import androidx.media3.common.MimeTypes
import es.libretres.domain.PlaybackSourcePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Contrato entre lo que publica la API y lo que entiende Media3.
 *
 * Media3 decide el reproductor con `Util.inferContentTypeForUriAndMimeType`, que
 * sólo reconoce `application/x-mpegURL` (HLS) y `application/dash+xml` (DASH):
 * cualquier otro MIME cae en `CONTENT_TYPE_OTHER` y el manifiesto se intenta leer
 * como un archivo progresivo. Los tipos que publica atresplayer
 * (`application/vnd.apple.mpegurl`, `application/hls+legacy`, `application/dashvo+xml`…)
 * no están en esa lista, así que hay que traducirlos.
 *
 * Si Media3 cambiase sus constantes, este test lo dice.
 */
class Media3MimeTypeCompatibilityTest {
    @Test
    fun `nuestro MIME de HLS es el que declara Media3`() {
        assertEquals(MimeTypes.APPLICATION_M3U8, PlaybackSourcePolicy.MEDIA3_HLS)
    }

    @Test
    fun `nuestro MIME de DASH es el que declara Media3`() {
        assertEquals(MimeTypes.APPLICATION_MPD, PlaybackSourcePolicy.MEDIA3_DASH)
    }

    @Test
    fun `todos los tipos que publica la API se traducen a algo que Media3 reconoce`() {
        // Los que la API ha publicado hasta hoy (ver docs/api-contracts.md).
        val tipos = listOf(
            "application/vnd.apple.mpegurl",
            "application/hls+legacy",
            "application/hls+legacyv3",
            "application/hls+ssai",
            "application/dash+xml",
            "application/dashvo+xml",
            "application/dash+ssai",
        )
        tipos.forEach { tipo ->
            val traducido = PlaybackSourcePolicy.media3MimeType(tipo)
            assertEquals(
                "$tipo debería traducirse al MIME de HLS o de DASH de Media3",
                true,
                traducido == MimeTypes.APPLICATION_M3U8 || traducido == MimeTypes.APPLICATION_MPD,
            )
        }
    }

    @Test
    fun `un tipo que Media3 no conoce no se le impone`() {
        // Devolver null es a propósito: así Media3 lo deduce de la extensión de la
        // URL en lugar de recibir un MIME que lo llevaría a un reproductor erróneo.
        assertNull(PlaybackSourcePolicy.media3MimeType("application/x-desconocido"))
    }
}
