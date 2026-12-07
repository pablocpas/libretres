package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.domain.RowLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que la API omite o publica raro no puede tumbar una pantalla. */
class AtresplayerJsonParserEdgeCasesTest {
    private val parser = AtresplayerJsonParser()

    /** Enlace interno; sin él, el ítem se descarta (ver `un ítem sin destino no se muestra`). */
    private fun link(id: String = "1", pageType: String = "EPISODE") =
        """"link":{"url":"/x/","href":"https://api.atresplayer.com/client/v1/page/episode/$id","pageType":"$pageType"}"""

    @Test
    fun `un item sin destino no se muestra`() {
        // Noticias y promociones sólo publican una URL web: abrir un navegador desde
        // una tarjeta del catálogo no es lo que espera nadie, así que se filtran.
        val module = parser.parseModule(
            """{"itemRows":[
                 {"title":"Noticia","type":"NEWS","contentId":"n1","url":"https://www.atresplayer.com/a.html"},
                 {"title":"Con ficha","type":"EPISODE","contentId":"e1","link":{"href":"https://api.atresplayer.com/client/v1/page/episode/e1","pageType":"EPISODE"}}
               ]}""",
        )
        assertEquals(listOf("Con ficha"), module.items.map { it.title })
    }

    @Test
    fun `una fila que solo tiene items sin destino queda vacia y la portada la oculta`() {
        val module = parser.parseModule(
            """{"itemRows":[{"title":"Noticia","type":"NEWS","contentId":"n1","url":"https://x/a.html"}]}""",
        )
        assertTrue(module.items.isEmpty())
    }

    @Test
    fun `una pagina sin filas no falla`() {
        val feed = parser.parseFeed("""{"id":"x","title":"Vacía"}""")
        assertEquals("Vacía", feed.title)
        assertTrue(feed.rows.isEmpty())
    }

    @Test
    fun `los arrays vacios y los nulos se ignoran`() {
        val module = parser.parseModule("""{"title":"x","itemRows":[],"rows":null}""")
        assertTrue(module.items.isEmpty())
        assertEquals("x", module.title)
    }

    @Test
    fun `un item sin contentId conserva el titulo pero sin id`() {
        val module = parser.parseModule("""{"itemRows":[{"title":"Huérfano","type":"EPISODE","link":{"href":"https://api.atresplayer.com/client/v1/page/episode/x","pageType":"EPISODE"}}]}""")
        assertEquals("", module.items.single().id)
        assertEquals("Huérfano", module.items.single().title)
    }

    @Test
    fun `un tipo desconocido queda como UNKNOWN y no rompe`() {
        val module = parser.parseModule(
            """{"itemRows":[{"title":"x","type":"LO_QUE_SEA","contentId":"1",${link(pageType = "LO_QUE_SEA")}}]}""",
        )
        assertEquals(ContentKind.UNKNOWN, module.items.single().kind)
    }

    @Test
    fun `el pageType del enlace manda sobre el type del item`() {
        // Una fila U7D trae items con type RECORDING pero enlace a una grabación.
        val module = parser.parseModule(
            """
            {"itemRows":[{"title":"x","type":"LIVE","contentId":"1",
              "link":{"href":"https://api.atresplayer.com/client/v1/page/format/f","pageType":"FORMAT"}}]}
            """.trimIndent(),
        )
        assertEquals(ContentKind.FORMAT, module.items.single().kind)
    }

    @Test
    fun `un item sin imagen no inventa urls`() {
        val module = parser.parseModule("""{"itemRows":[{"title":"x","contentId":"1",${link()}}]}""")
        val item = module.items.single()
        assertNull(item.imageUrl)
        assertNull(item.posterUrl)
        assertNull(item.squareUrl)
    }

    @Test
    fun `una duracion negativa o cero no se convierte en milisegundos validos`() {
        val module = parser.parseModule("""{"itemRows":[{"title":"x","contentId":"1","duration":0.0,${link()}}]}""")
        assertEquals(0L, module.items.single().durationMs)
    }

    @Test
    fun `la paginacion ausente deja una sola pagina`() {
        val page = parser.parseItemPage("""{"itemRows":[{"title":"x","contentId":"1"}]}""")
        assertEquals(0, page.page)
        assertEquals(0, page.totalPages)
        assertTrue(!page.hasMore)
    }

    @Test
    fun `la paginacion presente se lee tal cual`() {
        val page = parser.parseItemPage(
            """{"pageInfo":{"pageNumber":1,"totalPages":5,"hasNext":true},
                "itemRows":[{"title":"x","contentId":"1"}]}""",
        )
        assertEquals(1, page.page)
        assertEquals(5, page.totalPages)
        assertTrue(page.hasMore)
    }

    @Test
    fun `un reproductor sin fuentes no revienta`() {
        val payload = parser.parsePlayer("""{"id":"x","live":false}""")
        assertTrue(payload.sources.isEmpty())
        assertNull(payload.title)
        assertEquals(false, payload.isLive)
    }

    @Test
    fun `las fuentes sin src se descartan`() {
        val payload = parser.parsePlayer(
            """{"sources":[{"type":"application/dash+xml"},{"type":"application/dash+xml","src":"https://voddash-fy.atresplayer.com/m.mpd"}]}""",
        )
        assertEquals(1, payload.sources.size)
    }

    @Test
    fun `una seccion con itemRows que no son objetos se ignora`() {
        val module = parser.parseModule("""{"itemRows":[1,"dos",null,{"title":"tres","contentId":"3",${link("3")}}]}""")
        assertEquals(1, module.items.size)
        assertEquals("tres", module.items.single().title)
    }

    @Test
    fun `la parrilla ignora las entradas sin franja horaria`() {
        val entries = parser.parseProgramming(
            """{"itemRows":[{"title":"sin horas","contentId":"1"},{"title":"con horas","contentId":"2","startTime":1,"endTime":2}]}""",
        )
        assertEquals(1, entries.size)
        assertEquals("con horas", entries.single().item.title)
    }

    @Test
    fun `el layout de cada tipo sigue el mapa de la app oficial`() {
        assertEquals(RowLayout.HERO, parser.layoutFor("HIGHLIGHT"))
        assertEquals(RowLayout.MOSAIC, parser.layoutFor("MOSAIC_INFO"))
        assertEquals(RowLayout.RANKED, parser.layoutFor("TOP_10"))
        assertEquals(RowLayout.PROMOTION, parser.layoutFor("PROMOTION"))
        assertEquals(RowLayout.CHANNEL, parser.layoutFor("CHANNELS"))
        assertEquals(RowLayout.CATEGORY, parser.layoutFor("TAGS"))
        assertEquals(RowLayout.SQUARE, parser.layoutFor("FACES"))
        assertEquals(RowLayout.LANDSCAPE, parser.layoutFor("CONTINUEWATCHING"))
        assertEquals(RowLayout.POSTER, parser.layoutFor("VERTICAL_U7D"))
        assertEquals(RowLayout.NONE, parser.layoutFor("MESSAGE"))
        assertEquals(RowLayout.POSTER, parser.layoutFor("TIPO_INESPERADO"))
    }

    @Test
    fun `el tamaño de fila por defecto es L`() {
        val feed = parser.parseFeed("""{"rows":[{"type":"EPISODE","href":"https://api.atresplayer.com/client/v1/row/a"}]}""")
        assertEquals(es.libretres.domain.RowSize.L, feed.rows.single().size)
    }

    @Test
    fun `un subtitulo que repite el titulo se descarta y los espacios dobles se juntan`() {
        val item = parser.parseModule(
            """{"itemRows":[
                 {"title":"Sidosa","subTitle":"Sidosa","claim":"Ya disponible","type":"EPISODE","contentId":"e1",${link("e1")}},
                 {"title":"El Hormiguero  - Hombres G","episodeTitle":"Hombres G","type":"LIVE","contentId":"l1",${link("l1", "LIVE")}}
               ]}""",
        ).items
        assertNull(item[0].subtitle)
        assertEquals("Ya disponible", item[0].claim)
        assertEquals("El Hormiguero - Hombres G", item[1].title)
        assertEquals("El Hormiguero", item[1].liveFormatTitle)
    }
}
