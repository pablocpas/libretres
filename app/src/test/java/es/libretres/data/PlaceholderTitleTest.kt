package es.libretres.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * El servicio deja en su CMS nombres internos de fila que acaban siendo el título de
 * la tarjeta ("Row mosaico - Cara al show - Marc Giró"). Enseñarlos parece un error
 * de la app, así que se limpian.
 */
class PlaceholderTitleTest {
    private val parser = AtresplayerJsonParser()

    private fun title(raw: String, type: String = "FORMAT"): String = parser.parseModule(
        """
        {"itemRows":[{"title":"$raw","type":"$type","contentId":"1",
          "link":{"href":"https://api.atresplayer.com/client/v1/page/format/1","pageType":"$type"}}]}
        """.trimIndent(),
    ).items.single().title

    @Test
    fun `el prefijo interno de fila se quita`() {
        assertEquals("Cara al show - Marc Giró", title("Row mosaico - Cara al show - Marc Giró"))
        assertEquals("Àlex Marteen", title("Row mosaico - Àlex Marteen"))
    }

    @Test
    fun `en un genero tambien se quita el prefijo redundante`() {
        assertEquals("Comedia", title("Row mosaico - Género - Comedia", type = "GENRE"))
        assertEquals("Thriller", title("Row mosaico - Género - Thriller", type = "GENRE"))
    }

    @Test
    fun `un titulo normal no se toca`() {
        assertEquals("El Hormiguero", title("El Hormiguero"))
        assertEquals("Rowan y el dragón", title("Rowan y el dragón"))
        assertEquals("La Voz 2026", title("La Voz 2026"))
        assertEquals("Género prohibido", title("Género prohibido"))
    }

    @Test
    fun `si al limpiar no queda nada se deja el original`() {
        assertEquals("Row mosaico - ", title("Row mosaico - "))
    }
}
