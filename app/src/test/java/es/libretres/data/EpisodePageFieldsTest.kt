package es.libretres.data

import es.libretres.testing.ApiFixtures
import es.libretres.testing.string
import es.libretres.testing.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La página de un episodio publica el programa en `format`, la temporada en
 * `currentSeason` y los géneros en `genres`. Son los datos que encabezan su ficha:
 * sin ellos, la ficha de un episodio no decía de qué programa era.
 *
 * El test compara lo que devuelve el modelo con lo que trae la propia captura, así
 * que vale para cualquier episodio y no se rompe al refrescar las respuestas.
 */
class EpisodePageFieldsTest {
    private val parser = AtresplayerJsonParser()

    @Test
    fun `traduce el programa, la temporada, los generos y la categoria de cada pagina`() {
        var conPrograma = 0
        var conGeneros = 0
        for (nombre in ApiFixtures.pages()) {
            val crudo = ApiFixtures.json(nombre) ?: continue
            val item = parser.parsePageDetail(ApiFixtures.text(nombre)).item

            (crudo["format"] as? JsonObject)?.let { format ->
                conPrograma++
                assertEquals("$nombre: programa", format.string("title")?.trim(), item.formatTitle)
            }
            (crudo["currentSeason"] as? JsonObject)?.let { season ->
                assertEquals("$nombre: temporada", season.string("title")?.trim(), item.seasonTitle)
            }
            (crudo["genres"] as? JsonArray)?.let { generos ->
                conGeneros++
                assertEquals("$nombre: géneros", generos.strings().joinToString(" · "), item.genre)
            }
            (crudo["category"] as? JsonObject)?.let { categoria ->
                assertEquals("$nombre: categoría", categoria.string("title")?.trim(), item.category)
            }
        }
        assertTrue("ninguna página guardada trae `format`", conPrograma > 0)
        assertTrue("ninguna página guardada trae `genres`", conGeneros > 0)
    }

    @Test
    fun `el titulo del formato tambien se lee si viene como texto suelto`() {
        // En las páginas de formato, `format` es un texto; en las de episodio, un objeto.
        val item = parser.parsePageDetail(
            """{"pageType":"EPISODE","title":"Un episodio","format":"Una serie",
                "image":{"images":{"HORIZONTAL":{"path":"https://imagenes.atresplayer.com/atp/x/"}}}}""",
        ).item
        assertEquals("Una serie", item.formatTitle)
    }

    @Test
    fun `la fecha de publicacion se lee en numero o en texto`() {
        val numerica = parser.parsePageDetail(
            """{"pageType":"VIDEO","title":"x","publicationDate":1516974694183}""",
        ).item
        assertEquals(1516974694183L, numerica.publicationDateMs)

        val textual = parser.parsePageDetail(
            """{"pageType":"VIDEO","title":"x","publicationDate":"2026-09-17"}""",
        ).item
        assertTrue("la fecha en texto no se leyó", textual.publicationDateMs != null)
    }
}
