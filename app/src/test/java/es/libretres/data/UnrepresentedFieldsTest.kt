package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.domain.RowLayout
import es.libretres.testing.ApiFixtures
import es.libretres.ui.FichaFacts
import es.libretres.ui.languageLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Datos que la API publica y que la app perdía: el calendario de adviento, el tráiler
 * y los primeros minutos, el capítulo de un clip, los idiomas, los descriptores de
 * contenido y las colecciones. Sobre respuestas reales guardadas.
 */
class UnrepresentedFieldsTest {
    private val parser = AtresplayerJsonParser()

    @Test
    fun `el calendario de adviento se ve apaisado y con candado en las casillas cerradas`() {
        val feed = parser.parseFeed(
            """{"rows":[{"type":"HORIZONTAL_ADVENT","title":"Calendario de adviento","hideTitle":true,""" +
                """"href":"https://api.atresplayer.com/client/v1/row/advent"}]}""",
        )
        val row = feed.rows.single()
        assertEquals(RowLayout.LANDSCAPE, row.layout)
        assertTrue("se respeta lo que pide la API", row.hideTitle)
        assertTrue("HORIZONTAL_ADVENT" in parser.KNOWN_ROW_TYPES)

        val items = parser.parseModule(ApiFixtures.text("row_advent.json")).items
        assertTrue(items.isNotEmpty())
        assertTrue("todas las casillas saben su día", items.all { it.calendarDay != null })
        // `block` es la marca de cerrada, no un título.
        assertTrue(items.filter { it.locked }.all { it.title.isEmpty() })
        assertTrue("la captura tiene casillas abiertas y cerradas", items.any { it.locked } && items.any { !it.locked })
    }

    @Test
    fun `la ficha de un formato trae su trailer y sus idiomas`() {
        val page = parser.parsePageDetail(ApiFixtures.text("page_format_trailer.json"))
        val trailer = requireNotNull(page.trailer) { "la ficha publica linkTrailer" }
        assertEquals(ContentKind.VIDEO, trailer.kind)
        assertTrue(trailer.resourceId.isNotBlank())
        assertEquals(listOf("VE", "SUBTITLES"), page.languages)
    }

    @Test
    fun `un clip lleva a su capitulo completo`() {
        val page = parser.parsePageDetail(ApiFixtures.text("page_clip_episode.json"))
        val episode = requireNotNull(page.fullEpisode) { "el clip publica linkEpisode" }
        assertTrue(episode.pageHref!!.contains("/episode/"))
        assertEquals(ContentKind.EPISODE, episode.kind)
    }

    @Test
    fun `primeros minutos y descriptores de contenido`() {
        val page = parser.parsePageDetail(
            """{"id":"f1","title":"Serie","pageType":"FORMAT",""" +
                """"linkFirstMinutes":{"url":"/x/","href":"https://api.atresplayer.com/client/v1/page/video/v1","pageType":"VIDEO"},""" +
                """"codConduct":["Violencia","Lenguaje"],"languages":["VO","SUBTITLES"]}""",
        )
        assertEquals("v1", page.firstMinutes?.resourceId)
        assertNull(page.trailer)
        assertEquals(listOf("Violencia", "Lenguaje"), page.contentWarnings)
    }

    @Test
    fun `los idiomas y los descriptores salen en detalles, en palabras`() {
        assertEquals("Versión española · Subtítulos", languageLabel(listOf("VE", "SUBTITLES")))
        assertEquals("XX", languageLabel(listOf("XX")))
        val facts = FichaFacts(languages = listOf("VO"), contentWarnings = listOf("Violencia", "Miedo o angustia"))
        assertFalse(facts.isEmpty)
        val values = facts.rows.map { it.second }
        assertTrue(values.contains("Versión original"))
        assertTrue(values.contains("Violencia, Miedo o angustia"))
    }

    @Test
    fun `explorar no ofrece la categoria vertical`() {
        // La captura puede ser anterior a la categoría «Vertical»: se le añade.
        val raw = ApiFixtures.text("info_categories.json").trimEnd().removeSuffix("]") +
            """,{"title":"Vertical","link":{"href":"https://api.atresplayer.com/client/v1/page/channel/x?categoryId=v"}}]"""
        val titles = parser.parseCategories(raw).map { it.title }
        assertTrue(titles.isNotEmpty())
        assertFalse(titles.any { it.equals("Vertical", ignoreCase = true) })
    }

    @Test
    fun `fuera los shorts y el contenido en vertical`() {
        val row = """{"itemRows":[""" +
            """{"title":"Capítulo normal","contentId":"a","link":{"href":"https://api.atresplayer.com/client/v1/page/episode/a","pageType":"EPISODE"}},""" +
            """{"title":"Un short","contentId":"b","isShort":true,"link":{"href":"https://api.atresplayer.com/client/v1/page/video/b","pageType":"VIDEO"}},""" +
            """{"title":"Microserie","contentId":"c","vertical":true,"link":{"href":"https://api.atresplayer.com/client/v1/page/format/c","pageType":"FORMAT"}}""" +
            """]}"""
        assertEquals(listOf("a"), parser.parseModule(row).items.map { it.id })
        val feed = parser.parseFeed(
            """{"rows":[{"type":"SHORTS","title":"Shorts","href":"https://api.atresplayer.com/client/v1/row/s"}]}""",
        )
        assertTrue("una fila de shorts no se pinta", feed.rows.isEmpty())
    }

    @Test
    fun `una coleccion se abre como pagina`() {
        assertEquals(ContentKind.CATEGORY, ContentKind.fromPageType("EDITORIALAGGREGATOR"))
    }
}
