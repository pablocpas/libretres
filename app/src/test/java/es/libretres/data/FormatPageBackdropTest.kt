package es.libretres.data

import es.libretres.testing.ApiFixtures
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La cabecera de la ficha vive de los recortes de `image.images`. Si no se
 * encuentran, la pantalla de una serie enseña un hueco enorme en vez del fondo.
 *
 * Se comprueba sobre todas las capturas de página: cualquier página con imágenes
 * tiene que dar un fondo, sin fijar qué recortes publica hoy la API.
 */
class FormatPageBackdropTest {
    private val parser = AtresplayerJsonParser()

    @Test
    fun `toda pagina guardada con imagenes encuentra fondo`() {
        var conImagenes = 0
        for (nombre in ApiFixtures.pages()) {
            val item = parser.parsePageDetail(ApiFixtures.text(nombre)).item
            if (item.images.isEmpty()) continue
            conImagenes++
            assertTrue(
                "$nombre se queda sin fondo teniendo estos recortes: ${item.images.keys}",
                item.backdropUrl() != null,
            )
        }
        assertTrue("ninguna página guardada trae imágenes", conImagenes > 0)
    }
}
