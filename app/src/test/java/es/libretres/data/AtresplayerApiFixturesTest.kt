package es.libretres.data

import es.libretres.domain.PlaybackDecision
import es.libretres.domain.PlaybackSourcePolicy
import es.libretres.domain.RowLayout
import es.libretres.testing.FakeCatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresión contra respuestas reales de la API, guardadas en `src/test/resources/api`
 * (recogidas el 19-09-2026). Protegen de dos cosas a la vez: que el parser siga
 * entendiendo la forma real de la API y que el contenido gratuito siga llegando
 * con una fuente reproducible.
 *
 * Cuando la API cambie, se vuelven a capturar los ficheros y este test dirá qué
 * se ha roto. Ver docs/api-contracts.md.
 */
class AtresplayerApiFixturesTest {
    private val parser = AtresplayerJsonParser()

    private fun json(name: String): String = requireNotNull(
        javaClass.classLoader?.getResourceAsStream("api/$name"),
    ) { "falta la fixture api/$name" }.bufferedReader().use { it.readText() }

    @Test
    fun `las portadas reales se parsean y todas sus filas son pintables`() {
        listOf("feed_home.json", "feed_live_channel.json", "feed_u7d.json").forEach { name ->
            val feed = parser.parseFeed(json(name))
            assertTrue("$name sin filas", feed.rows.isNotEmpty())
            assertTrue("$name sin filas pintables", feed.rows.all { it.isRenderable })
            assertTrue("$name sin título", feed.title.isNotBlank())
        }
    }

    @Test
    fun `la portada principal trae las presentaciones esperadas`() {
        val layouts = parser.parseFeed(json("feed_home.json")).rows.map { it.layout }.toSet()
        assertTrue("falta el destacado", RowLayout.HERO in layouts)
        assertTrue("faltan pósters", RowLayout.POSTER in layouts)
        assertTrue("faltan apaisadas", RowLayout.LANDSCAPE in layouts)
        assertTrue("faltan canales", RowLayout.CHANNEL in layouts)
        assertTrue("faltan categorías", RowLayout.CATEGORY in layouts)
    }

    @Test
    fun `las filas reales se parsean con items identificables`() {
        listOf(
            "row_live.json", "row_episode.json", "row_top10.json",
            "row_tags.json", "row_channels.json", "row_search_format.json",
        ).forEach { name ->
            val items = parser.parseModule(json(name)).items
            assertTrue("$name sin items", items.isNotEmpty())
            assertTrue("$name con items sin id", items.all { it.id.isNotBlank() })
            assertTrue("$name con items sin título", items.all { it.title.isNotBlank() })
        }
    }

    @Test
    fun `las imágenes reales se construyen con tamaño y sobre https`() {
        val items = parser.parseModule(json("row_episode.json")).items
        val withImage = items.filter { it.imageUrl != null }
        assertTrue("ningún episodio con imagen", withImage.isNotEmpty())
        withImage.forEach {
            assertTrue(it.imageUrl!!.startsWith("https://imagenes.atresplayer.com/"))
            assertTrue(it.imageUrl!!.endsWith(".jpg"))
        }
        // Los pósters también salen, aunque sea cayendo al recorte apaisado.
        assertTrue(items.any { it.imageFor(RowLayout.POSTER) != null })
    }

    @Test
    fun `la parrilla real trae franjas horarias coherentes`() {
        val entries = parser.parseProgramming(json("row_programming.json"))
        assertTrue(entries.isNotEmpty())
        assertTrue(entries.all { it.endsAtMillis > it.startsAtMillis })
        assertTrue(entries.all { it.item.title.isNotBlank() })
    }

    @Test
    fun `las pestañas reales del buscador`() {
        val entities = parser.parseSearchEntities(json("page_search.json"))
        assertTrue(entities.isNotEmpty())
        assertTrue(entities.any { it.entityType == "ATPFormat" })
        assertTrue(entities.any { it.entityType == "ATPEpisode" })
    }

    @Test
    fun `la ficha real de formato trae temporadas, filas y su emisión`() {
        val format = parser.parsePageDetail(json("page_format.json"))
        assertTrue("sin temporadas", format.seasons.isNotEmpty())
        assertTrue("sin filas", format.rows.isNotEmpty())
        assertTrue("sin episodios", format.rows.any { it.type.uppercase() == "EPISODE" })
    }

    @Test
    fun `las fichas reales de vídeo publican su endpoint de reproducción`() {
        listOf("page_episode.json", "page_video.json", "page_recording.json").forEach { name ->
            val page = parser.parsePageDetail(json(name))
            assertNotNull("$name sin urlVideo", page.playerHref)
            assertTrue(page.playerHref!!.contains("/player/v1/"))
            assertTrue("$name sin filas relacionadas", page.rows.isNotEmpty())
        }
    }

    @Test
    fun `los menús reales de explorar`() {
        assertTrue(parser.parseChannels(json("info_channels.json")).size > 5)
        assertTrue(parser.parseCategories(json("info_categories.json")).isNotEmpty())
        assertTrue(parser.parseU7d(json("info_u7d.json")).isNotEmpty())
        assertTrue(parser.parseChannelProperties(json("props_channels.json")).isNotEmpty())
    }

    @Test
    fun `el episodio gratuito real sigue siendo reproducible en claro`() {
        val payload = parser.parsePlayer(json("player_episode.json"))
        assertTrue(payload.sources.isNotEmpty())
        val source = PlaybackSourcePolicy.choose(payload.sources)
        assertNotNull("el episodio de El Hormiguero debería tener fuente en claro", source)
        assertTrue(source!!.src.startsWith("https://"))
        assertTrue("debe preferirse HLS", source.type == "application/vnd.apple.mpegurl")
    }

    @Test
    fun `el directo real tiene señal en vivo y start over en claro`() {
        val payload = parser.parsePlayer(json("player_live.json"))
        assertNotNull("sin señal en vivo", PlaybackSourcePolicy.choose(payload.liveSources))
        assertNotNull("sin start over", PlaybackSourcePolicy.choose(payload.startOverSources))
    }

    @Test
    fun `el tipo HLS real se traduce al que entiende Media3`() {
        // La API publica `application/vnd.apple.mpegurl`; Media3 sólo reconoce
        // `application/x-mpegURL`. Sin traducirlo se intentaba reproducir el
        // manifiesto como archivo progresivo y no se veía nada.
        val payload = parser.parsePlayer(json("player_episode.json"))
        val source = PlaybackSourcePolicy.choose(payload.sources)!!
        assertEquals("application/vnd.apple.mpegurl", source.type)
        assertEquals(PlaybackSourcePolicy.MEDIA3_HLS, PlaybackSourcePolicy.media3MimeType(source.type))
    }

    @Test
    fun `la ficha de contenido gratuito con cuenta se marca como tal`() {
        val item = parser.parsePageDetail(json("page_episode_account.json")).item
        assertEquals(es.libretres.domain.FlowState.REGISTER, item.flowState)
        assertTrue("gratuito: no debe marcarse como premium", !item.requiresSubscription)
        assertTrue("pero sí pide cuenta", item.requiresAccount)
    }

    @Test
    fun `la ficha de contenido de pago se marca como premium`() {
        val item = parser.parsePageDetail(json("page_episode_premium.json")).item
        assertEquals(es.libretres.domain.FlowState.PREMIUM, item.flowState)
        assertTrue(item.requiresSubscription)
        assertTrue("lo premium no es además 'pide cuenta'", !item.requiresAccount)
    }

    @Test
    fun `una fila de mosaico distingue el id del item del recurso al que apunta`() {
        // Fila real "Cara al show": cinco tarjetas del MISMO formato con imágenes
        // distintas. Su `contentId` no es el del formato: navegar con él daba 404.
        val items = parser.parseModule(json("row_mosaic_same_format.json")).items
        assertTrue(items.isNotEmpty())
        items.forEach { item ->
            assertEquals("FORMAT", item.kind.name)
            assertEquals("el recurso es el del href", "699c46891b4db0e484b3f610", item.resourceId)
            assertTrue("cada tarjeta tiene su propio id", item.id != item.resourceId)
            assertTrue("el título del CMS se limpia", !item.title.startsWith("Row "))
        }
        assertTrue("las cinco apuntan al mismo formato", items.map { it.resourceId }.distinct().size == 1)
        assertTrue("pero cada una tiene su id", items.map { it.id }.distinct().size == items.size)
    }

    @Test
    fun `en una fila normal el recurso y el item coinciden`() {
        val items = parser.parseModule(json("row_episode.json")).items
        items.forEach { assertEquals(it.id, it.resourceId) }
    }

    @Test
    fun `el clip real se reproduce`() {
        assertNotNull(PlaybackSourcePolicy.choose(parser.parsePlayer(json("player_video.json")).sources))
    }

    @Test
    fun `de una fixture real sale una decisión reproducible`() = kotlinx.coroutines.test.runTest {
        val page = parser.parsePageDetail(json("page_episode.json"))
        val catalog = FakeCatalogRepository().apply { playback = json("player_episode.json") }
        val decision = DefaultPlaybackRepository(catalog, parser).resolve(page.item)
        assertTrue("debería ser reproducible", decision is PlaybackDecision.Ready)
        assertEquals("el episodio guarda progreso", page.item.id, (decision as PlaybackDecision.Ready).historyKey)
    }
}
