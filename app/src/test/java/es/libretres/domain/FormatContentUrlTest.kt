package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Qué fila es "el contenido del formato".
 *
 * La regla vivía en el ViewModel; ahora es una función pura del catálogo porque es
 * una regla del catálogo: mirar la fila por su tipo dejaba sin capítulos a las
 * películas, que publican filas `EPISODE` de otros formatos.
 */
class FormatContentUrlTest {
    private fun row(type: String, url: String) = HomeRow(
        id = url.hashCode(),
        title = "Fila",
        type = type,
        layout = RowLayout.LANDSCAPE,
        contentUrl = url,
    )

    @Test
    fun `prefiere la fila propia de capitulos de la ficha`() {
        val propia = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=f1"
        val url = AtresplayerUrls.formatContentUrl(
            formatId = "f1",
            rows = listOf(row("EPISODE", "https://api.atresplayer.com/client/v1/row/recommended?contentType=ATPEpisode&formatId=f2"), row("EPISODE", propia)),
        )
        assertEquals(propia, url)
    }

    @Test
    fun `una fila de otro formato no cuenta como propia`() {
        val ajena = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=f2"
        val url = AtresplayerUrls.formatContentUrl(formatId = "f1", rows = listOf(row("EPISODE", ajena)))
        assertTrue("tiene que caer en la búsqueda: $url", url.contains("formatId=f1") && url.contains("row/search"))
    }

    @Test
    fun `sin fila propia se pide la busqueda, con la temporada si la hay`() {
        val url = AtresplayerUrls.formatContentUrl(formatId = "f1", seasonId = "s9")
        assertTrue(url.startsWith(AtresplayerUrls.API))
        assertTrue(url.contains("entityType=ATPEpisode&formatId=f1"))
        assertTrue("la temporada acota la petición", url.endsWith("&seasonId=s9"))
    }

    @Test
    fun `los clips no son los capitulos de un formato`() {
        val clips = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPVideo&formatId=f1"
        val url = AtresplayerUrls.formatContentUrl(formatId = "f1", rows = listOf(row("VIDEO", clips)))
        assertTrue("un clip (ATPVideo) no es el contenido del formato: $url", url.contains("entityType=ATPEpisode"))
    }
}
