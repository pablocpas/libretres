package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.domain.Visibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Muestras recortadas de respuestas reales de la API (19-09-2026). */
class AtresplayerJsonParserTest {
    private val parser = AtresplayerJsonParser()

    @Test
    fun `una pagina devuelve sus filas con presentacion y tamaño`() {
        val feed = parser.parseFeed(
            """
            {"id":"abc","title":"atresplayer","rows":[
              {"type":"HIGHLIGHT","title":"Destacado","href":"https://api.atresplayer.com/client/v1/row/a","rowSize":"XL"},
              {"type":"VERTICAL_FORMAT","title":"Originales","href":"https://api.atresplayer.com/client/v1/row/b","rowSize":"L"},
              {"type":"EPISODE","title":"Capítulos","href":"https://api.atresplayer.com/client/v1/row/c","rowSize":"M"},
              {"type":"SQUARE","title":"Pódcast","href":"https://api.atresplayer.com/client/v1/row/d"},
              {"type":"CHANNELS","title":"Canales","href":"https://api.atresplayer.com/client/v1/row/e"},
              {"type":"TAGS","title":"Categorías","href":"https://api.atresplayer.com/client/v1/row/f"},
              {"type":"MESSAGE","title":"Sin contenido","href":"https://api.atresplayer.com/client/v1/row/g"}
            ]}
            """.trimIndent(),
        )

        assertEquals("atresplayer", feed.title)
        // La fila MESSAGE no pinta nada: se descarta al parsear.
        assertEquals(6, feed.rows.size)
        assertEquals(RowLayout.HERO, feed.rows[0].layout)
        assertEquals(RowSize.XL, feed.rows[0].size)
        assertEquals(RowLayout.POSTER, feed.rows[1].layout)
        assertEquals(RowLayout.LANDSCAPE, feed.rows[2].layout)
        assertEquals(RowLayout.SQUARE, feed.rows[3].layout)
        assertEquals(RowLayout.CHANNEL, feed.rows[4].layout)
        assertEquals(RowLayout.CATEGORY, feed.rows[5].layout)
    }

    @Test
    fun `omite las filas sin href porque no hay nada que pedir`() {
        val feed = parser.parseFeed("""{"rows":[{"type":"EPISODE","title":"Sin fuente"}]}""")
        assertEquals(1, feed.rows.size)
        assertTrue(!feed.rows[0].isRenderable)
        assertNull(feed.rows[0].contentUrl)
    }

    @Test
    fun `un item de episodio toma tipo, enlace, imagenes y formato`() {
        val module = parser.parseModule(
            """
            {"type":"EPISODE","title":"Capítulos","itemRows":[{
              "title":"Julio Iglesias Jr.","subTitle":"El Hormiguero","type":"EPISODE",
              "contentId":"6aa28ffc1037b0e41d9d8e4a","mainChannel":"5a6a165a7ed1a834493ebf6a",
              "visibility":"FREE","numberOfEpisode":8,"duration":5132.0,
              "image":{"pathHorizontal":"https://imagenes.atresplayer.com/a/",
                       "pathVertical":"https://imagenes.atresplayer.com/b/",
                       "images":{"HORIZONTAL":{"path":"https://imagenes.atresplayer.com/a/"},
                                 "VERTICAL_CLEAN":{"path":"https://imagenes.atresplayer.com/c/"}}},
              "link":{"url":"/canal1/programas/el-hormiguero/temporada-16/julio-iglesias-jr_x/",
                      "href":"https://api.atresplayer.com/client/v1/page/episode/6aa28ffc1037b0e41d9d8e4a",
                      "pageType":"EPISODE"},
              "linkFormat":{"url":"/canal1/programas/el-hormiguero/",
                            "href":"https://api.atresplayer.com/client/v1/page/format/5a7875d5986b28066d9cdd9e",
                            "pageType":"FORMAT"},
              "ageRating":"PLUS_12","claim":"Nuevo"
            }]}
            """.trimIndent(),
        )

        val item = module.items.single()
        assertEquals("Capítulos", module.title)
        assertEquals("6aa28ffc1037b0e41d9d8e4a", item.id)
        assertEquals(ContentKind.EPISODE, item.kind)
        assertEquals("El Hormiguero", item.subtitle)
        assertEquals("5a7875d5986b28066d9cdd9e", item.formatId)
        assertEquals(8, item.episodeNumber)
        assertEquals(5_132_000L, item.durationMs)
        assertEquals(Visibility.FREE, item.visibility)
        assertEquals("PLUS_12", item.ageRating)
        assertEquals("/canal1/programas/el-hormiguero/temporada-16/julio-iglesias-jr_x/", item.webPath)
        assertEquals("https://api.atresplayer.com/client/v1/page/episode/6aa28ffc1037b0e41d9d8e4a", item.pageHref)
        assertTrue(item.imageUrl!!.endsWith("480x270.jpg"))
        assertTrue(item.posterUrl!!.endsWith("360x640.jpg"))
        assertTrue(item.imageUrl(ImageCrop.VERTICAL_CLEAN, "720x960")!!.endsWith("720x960.jpg"))
    }

    @Test
    fun `las imagenes caen al recorte disponible`() {
        val module = parser.parseModule(
            """
            {"itemRows":[{"title":"Solo apaisada","type":"EPISODE","contentId":"1",
              "link":{"href":"https://api.atresplayer.com/client/v1/page/episode/1","pageType":"EPISODE"},
              "image":{"pathHorizontal":"https://imagenes.atresplayer.com/a/"}}]}
            """.trimIndent(),
        )
        val item = module.items.single()
        assertEquals("https://imagenes.atresplayer.com/a/480x270.jpg", item.imageUrl)
        // Sin recorte vertical, el póster usa el apaisado pero **con la medida del
        // póster**: así el servidor recorta desde el original a 9:16 y la tarjeta no
        // vuelve a cortar la imagen por los lados.
        assertEquals("https://imagenes.atresplayer.com/a/720x1280.jpg", item.imageFor(RowLayout.POSTER))
        assertNull(item.squareUrl)
    }

    @Test
    fun `las rutas de imagen que no son https se descartan`() {
        val module = parser.parseModule(
            """{"itemRows":[{"title":"x","contentId":"1",
                "link":{"href":"https://api.atresplayer.com/client/v1/page/episode/1","pageType":"EPISODE"},
                "image":{"pathHorizontal":"http://imagenes.atresplayer.com/a/"}}]}""",
        )
        assertNull(module.items.single().imageUrl)
    }

    @Test
    fun `un directo lleva su franja horaria y su canal`() {
        val module = parser.parseModule(
            """
            {"type":"LIVE","title":"En directo","itemRows":[{
              "title":"La Voz","type":"LIVE","contentId":"5a6a165a7ed1a834493ebf6a",
              "mainChannel":"5a6a165a7ed1a834493ebf6a","startTime":1789804200000,"endTime":1789815000000,
              "geoblocked":false,"logoURL":"https://imagenes.atresplayer.com/logo.png",
              "link":{"url":"/directos/canal1/","href":"https://api.atresplayer.com/client/v1/page/live/5a6a165a7ed1a834493ebf6a",
                      "pageType":"LIVE_CHANNEL"}
            }]}
            """.trimIndent(),
        )
        val item = module.items.single()
        assertEquals(ContentKind.LIVE, item.kind)
        assertEquals(1_789_804_200_000L, item.live?.startsAtMillis)
        assertEquals(10_800_000L, item.live?.durationMs)
        assertEquals(false, item.live?.geoblocked)
        val live = requireNotNull(item.live)
        assertTrue(live.isOnAirAt(1_789_805_000_000L))
        assertTrue(live.isUpcomingAt(1_700_000_000_000L))
        assertEquals(0.5f, requireNotNull(live.progressAt(1_789_804_200_000L + 5_400_000L)), 0.001f)
    }

    @Test
    fun `la parrilla devuelve franjas horarias con su item`() {
        val entries = parser.parseProgramming(
            """
            {"type":"PROGRAMMING","itemRows":[
              {"title":"JUWELO","type":"LIVE","contentId":"x","startTime":1789800000000,"endTime":1789803600000,"link":null},
              {"title":"Pelo Pico Pata","type":"LIVE","contentId":"y","startTime":1789803600000,"endTime":1789807200000,
               "link":{"href":"https://api.atresplayer.com/client/v1/page/format/f","pageType":"FORMAT"}}
            ]}
            """.trimIndent(),
        )
        assertEquals(2, entries.size)
        assertEquals(1_789_800_000_000L, entries[0].startsAtMillis)
        assertEquals("Pelo Pico Pata", entries[1].item.title)
        assertEquals(ContentKind.FORMAT, entries[1].item.kind)
    }

    @Test
    fun `las temporadas guardan el seasonId de la query`() {
        val detail = parser.parsePageDetail(
            """
            {"id":"5a7875d5986b28066d9cdd9e","title":"El Hormiguero","pageType":"FORMAT",
             "description":"Programa de entrevistas",
             "rows":[{"type":"EPISODE","title":"Capítulos",
                      "href":"https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=5a7875d5986b28066d9cdd9e"}],
             "seasons":[
               {"title":"Temporada 16","seasonNumber":17,
                "link":{"href":"https://api.atresplayer.com/client/v1/page/format/5a7875d5986b28066d9cdd9e?seasonId=6a9964a8e0dc150007838a9d"}}
             ]}
            """.trimIndent(),
        )
        val season = detail.seasons.single()
        assertEquals("6a9964a8e0dc150007838a9d", season.id)
        assertEquals("Temporada 16", season.title)
        assertEquals(17, season.number)
        assertEquals(1, detail.rows.size)
        assertEquals(ContentKind.FORMAT, detail.item.kind)
    }

    @Test
    fun `el reproductor separa fuentes normales, en vivo y start over`() {
        val payload = parser.parsePlayer(
            """
            {"id":"6aa28ffc1037b0e41d9d8e4a","titulo":"Julio Iglesias Jr.","live":false,
             "duration":5132.0,"ageRating":"PLUS_12","maxQuality":"HD","playMaxQuality":720,
             "imgPoster":"https://imagenes.atresplayer.com/p/",
             "sources":[
               {"type":"application/vnd.apple.mpegurl","src":"https://nogeovod-fy.atresplayer.com/hls/playlist.m3u8?pulse=x","alt":""},
               {"type":"application/dash+xml","src":"https://voddash-fy.atresplayer.com/manifest.mpd","alt":""},
               {"type":"application/hls+ssai","src":"https://atres-live-ssai.atresplayer.com/master.m3u8","alt":""}
             ]}
            """.trimIndent(),
        )
        assertEquals("Julio Iglesias Jr.", payload.title)
        assertEquals(5_132_000L, payload.durationMs)
        assertEquals(3, payload.sources.size)
        assertNull(payload.sources[0].drmWidevine)
        assertTrue(payload.liveSources.isEmpty())
    }

    @Test
    fun `el directo publica fuentes en vivo, start over y su ventana`() {
        val payload = parser.parsePlayer(
            """
            {"id":"5a6a165a7ed1a834493ebf6a","titulo":"Canal 1","live":true,
             "startTime":1789804200000,"endTime":1789815000000,"timeVideoStartOver":123.0,
             "sourcesLive":[{"type":"application/vnd.apple.mpegurl","src":"https://atres-live.atresplayer.com/live.m3u8"}],
             "sourcesStartOver":[{"type":"application/vnd.apple.mpegurl","src":"https://atres-live.atresplayer.com/startover.m3u8"}]}
            """.trimIndent(),
        )
        assertTrue(payload.isLive)
        assertEquals(1, payload.liveSources.size)
        assertEquals(1, payload.startOverSources.size)
        assertEquals(123_000L, payload.startOverOffsetMs)
        assertEquals(1_789_804_200_000L, payload.startsAtMillis)
    }

    @Test
    fun `las fuentes con widevine se marcan`() {
        val payload = parser.parsePlayer(
            """
            {"sources":[{"type":"application/dash+xml","src":"https://voddash-fy.atresplayer.com/m.mpd",
             "drm":{"widevine":"https://license/widevine"}}]}
            """.trimIndent(),
        )
        assertEquals("https://license/widevine", payload.sources.single().drmWidevine)
    }

    @Test
    fun `las pestanas del buscador salen de sus filas`() {
        val entities = parser.parseSearchEntities(
            """
            {"rows":[
              {"type":"FORMAT","title":"Formatos","href":"https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat"},
              {"type":"EPISODE","title":"Capítulos","href":"https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode"},
              {"type":"FACE","title":"Caras del buscador","href":"https://api.atresplayer.com/client/v1/row/search"}
            ]}
            """.trimIndent(),
        )
        assertEquals(2, entities.size)
        assertEquals("ATPFormat", entities[0].entityType)
        assertEquals("Formatos", entities[0].title)
        assertEquals("ATPEpisode", entities[1].entityType)
    }

    @Test
    fun `los canales y las categorias del menu`() {
        val channels = parser.parseChannels(
            """
            [{"id":"5a6b32667ed1a834493ec03b","title":"atresplayer",
              "link":{"url":"/","href":"https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b","pageType":"CHANNEL"}},
             {"id":"5a6a165a7ed1a834493ebf6a","title":"Canal 1",
              "link":{"url":"/canal1/","href":"https://api.atresplayer.com/client/v1/page/channel/5a6a165a7ed1a834493ebf6a","pageType":"CHANNEL"}}]
            """.trimIndent(),
        )
        // El canal raíz ("atresplayer") no emite y se filtra.
        assertEquals(listOf("Canal 1"), channels.map { it.title })
        assertEquals(ContentKind.CHANNEL, channels.single().kind)

        val categories = parser.parseCategories(
            """
            [{"title":"Series","link":{"url":"/series/","href":"https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b?categoryId=5a6a1b22986b281d18a512b8","pageType":"CATEGORY"}}]
            """.trimIndent(),
        )
        assertEquals("5a6a1b22986b281d18a512b8", categories.single().id)
        assertEquals(ContentKind.CATEGORY, categories.single().kind)
    }

    @Test
    fun `los logos de canal traen color y nombre`() {
        val channels = parser.parseChannelProperties(
            """
            [{"id":"5a6b32667ed1a834493ec03b","title":"atresplayer","color":"#ff104f",
              "imageURL":"https://statics.atresplayer.com/logo.png",
              "whiteImageURL":"https://statics.atresplayer.com/logo-white.png",
              "bgLive":"https://statics.atresplayer.com/bg.png","main":true}]
            """.trimIndent(),
        )
        val channel = channels.single()
        assertEquals("#ff104f", channel.color)
        assertEquals("https://statics.atresplayer.com/logo.png", channel.logoUrl)
        assertEquals("https://statics.atresplayer.com/bg.png", channel.liveBackgroundUrl)
    }

    @Test
    fun `una pagina de formato conserva la url del video`() {
        val detail = parser.parsePageDetail(
            """{"id":"x","title":"A la deriva","pageType":"VIDEO","urlVideo":"https://api.atresplayer.com/player/v1/video/x",
                "urlNextVideo":"https://api.atresplayer.com/client/v1/page/episode/next/x"}""",
        )
        assertEquals("https://api.atresplayer.com/player/v1/video/x", detail.playerHref)
        assertEquals("https://api.atresplayer.com/client/v1/page/episode/next/x", detail.nextHref)
    }
}
