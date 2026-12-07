package es.libretres.data

import es.libretres.domain.AtresplayerUrls
import es.libretres.domain.CatalogModule
import es.libretres.domain.HomeFeed
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Repositorio contra un cliente HTTP de mentira: caché, ETag y caídas de red. */
class CatalogRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val hits = mutableListOf<String>()
    private val responses = mutableMapOf<String, (Request) -> Response>()
    private var now = 1_000_000L
    private var offline = false

    private val client = SafeHttpsClient(
        OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    hits += request.url.toString()
                    if (offline) throw IOException("sin red")
                    responses[request.url.toString()]?.invoke(request)
                        ?: reply(request, 404, "{}")
                },
            )
            .build(),
    )

    // `lazy`: `folder.root` solo existe una vez aplicada la regla.
    private val repository by lazy {
        DefaultCatalogRepository(
            httpClient = client,
            parser = AtresplayerJsonParser(),
            cache = RawDocumentCache(File(folder.root, "cache")),
            nowMillis = { now },
        )
    }

    @Test
    fun `la primera peticion descarga y la segunda sale de la copia local`() = runTest {
        responses[FEED_URL] = { reply(it, 200, FEED_JSON, "ETag" to "v1") }

        val first = repository.loadPortada(FEED_URL)
        val second = repository.loadPortada(FEED_URL)

        assertEquals(1, hits.size)
        assertEquals("atresplayer", first.value.title)
        assertEquals("atresplayer", second.value.title)
        assertFalse(second.isStale)
    }

    @Test
    fun `pasada la frescura se revalida con ETag y un 304 no descarga nada`() = runTest {
        responses[FEED_URL] = { reply(it, 200, FEED_JSON, "ETag" to "v1") }
        repository.loadPortada(FEED_URL)

        now += 5 * 60 * 1_000
        responses[FEED_URL] = { reply(it, 304, "") }
        val revalidated = repository.loadPortada(FEED_URL)

        assertEquals(2, hits.size)
        assertEquals("atresplayer", revalidated.value.title)
        assertFalse(revalidated.isStale)
    }

    @Test
    fun `forceRefresh ignora la copia fresca`() = runTest {
        responses[FEED_URL] = { reply(it, 200, FEED_JSON) }
        repository.loadPortada(FEED_URL)
        repository.loadPortada(FEED_URL, forceRefresh = true)
        assertEquals(2, hits.size)
    }

    @Test
    fun `cachedOnly no toca la red y falla si no hay copia`() = runTest {
        responses[FEED_URL] = { reply(it, 200, FEED_JSON) }
        repository.loadPortada(FEED_URL)
        val cached = repository.loadPortada(FEED_URL, cachedOnly = true)
        assertEquals("atresplayer", cached.value.title)
        assertEquals(1, hits.size)

        val missing = runCatching {
            repository.loadPortada("https://api.atresplayer.com/client/v1/page/channel/otro", cachedOnly = true)
        }
        assertTrue(missing.exceptionOrNull() is NotCachedException)
    }

    @Test
    fun `sin red se devuelve la copia antigua marcada como tal`() = runTest {
        responses[FEED_URL] = { reply(it, 200, FEED_JSON) }
        repository.loadPortada(FEED_URL)

        now += 6 * 60 * 60 * 1_000
        offline = true
        val stale = repository.loadPortada(FEED_URL, forceRefresh = true)

        assertTrue(stale.isStale)
        assertEquals("atresplayer", stale.value.title)
    }

    @Test
    fun `sin red y sin copia se propaga el error`() = runTest {
        offline = true
        val error = runCatching { repository.loadPortada(FEED_URL) }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    @Test
    fun `una fila que necesita sesion se devuelve vacia, no como error`() = runTest {
        // "Seguir viendo" y "Mi lista" responden 401 sin cuenta: la portada debe
        // ocultarlas, no pintar un error con botón de reintentar.
        responses[ROW_URL] = { reply(it, 401, """{"error":"unauthorized"}""") }

        val module = repository.loadModule(ROW_URL, "Seguir viendo")

        assertTrue("la fila debe quedar vacía", module.value.items.isEmpty())
        assertEquals("Seguir viendo", module.value.title)
    }

    @Test
    fun `un error que no es de sesion si se propaga`() = runTest {
        responses[ROW_URL] = { reply(it, 500, "{}") }
        val error = runCatching { repository.loadModule(ROW_URL, "Rota") }.exceptionOrNull()
        assertTrue(error is HttpStatusException)
        assertEquals(500, (error as HttpStatusException).statusCode)
    }

    @Test
    fun `una respuesta corrupta no se cachea`() = runTest {
        responses[FEED_URL] = { reply(it, 200, "no es json") }
        runCatching { repository.loadPortada(FEED_URL) }
        responses[FEED_URL] = { reply(it, 200, FEED_JSON) }
        val retry = repository.loadPortada(FEED_URL, forceRefresh = true)
        assertEquals("atresplayer", retry.value.title)
    }

    @Test
    fun `las filas paginan añadiendo page a la url`() = runTest {
        val url = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=f"
        responses["$url&page=1"] = { reply(it, 200, PAGE_JSON) }
        val page = repository.loadModulePage(url, 1)
        assertEquals(1, page.value.page)
        assertEquals(1, page.value.items.size)
    }

    @Test
    fun `la url de la fila con page existente se reemplaza`() = runTest {
        val url = "https://api.atresplayer.com/client/v1/row/x?page=0&size=20"
        responses["https://api.atresplayer.com/client/v1/row/x?page=2&size=20"] = { reply(it, 200, PAGE_JSON) }
        repository.loadModulePage(url, 2)
        assertTrue(hits.single().contains("page=2"))
    }

    @Test
    fun `la ficha de formato acota por temporada`() = runTest {
        val base = "${AtresplayerUrls.API}client/v1/page/format/f1"
        responses["$base?seasonId=s1"] = { reply(it, 200, FORMAT_JSON) }
        val page = repository.loadFormatPage("f1", "s1")
        assertEquals("El Hormiguero", page.value.item.title)
        assertTrue(hits.single().contains("seasonId=s1"))
    }

    @Test
    fun `el buscador añade texto y tamaño`() = runTest {
        val url = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat"
        responses["$url&page=0&text=hormiguero&size=20"] = { reply(it, 200, PAGE_JSON) }
        repository.search(url, "hormiguero")
        assertTrue(hits.single().contains("text=hormiguero"))
        assertTrue(hits.single().contains("size=20"))
    }

    @Test
    fun `la parrilla pide el dia en el formato de la api`() = runTest {
        val url = "${AtresplayerUrls.API}client/v1/row/programming/ch1"
        responses["$url?date=19-09-2026"] = { reply(it, 200, PROGRAMMING_JSON) }
        val entries = repository.loadProgramming("ch1", "19-09-2026")
        assertEquals(1, entries.value.size)
    }

    @Test
    fun `explorar une canales, categorias y ultimos siete dias`() = runTest {
        responses[AtresplayerUrls.CHANNELS] = { reply(it, 200, CHANNELS_JSON) }
        responses[AtresplayerUrls.CATEGORIES] = { reply(it, 200, CATEGORIES_JSON) }
        responses[AtresplayerUrls.U7D] = { reply(it, 200, U7D_JSON) }
        val sections = repository.loadExplore().value
        assertEquals(listOf("Canales", "Categorías", "Últimos 7 días"), sections.map { it.title })
    }

    @Test
    fun `la fila de directos trae los que están en el aire`() = runTest {
        responses["${AtresplayerUrls.API}client/v1/row/live"] = { reply(it, 200, PAGE_JSON) }
        val module = repository.loadLiveRow().value
        assertEquals(1, module.items.size)
    }

    @Test
    fun `el resolver de rutas devuelve el href de la api`() = runTest {
        responses["${AtresplayerUrls.URL_RESOLVER}?href=%2Fcanal1%2Fprogramas%2Fel-hormiguero%2F"] = {
            reply(it, 200, RESOLVED_JSON)
        }
        val resolved = repository.resolveWebPath("/canal1/programas/el-hormiguero/")
        assertNotNull(resolved)
        assertEquals("FORMAT", resolved!!.pageType)
        assertTrue(resolved.href.contains("/page/format/"))
    }

    @Test
    fun `una ruta desconocida devuelve null`() = runTest {
        responses["${AtresplayerUrls.URL_RESOLVER}?href=%2Fno-existe%2F"] = { reply(it, 404, "") }
        assertNull(repository.resolveWebPath("/no-existe/"))
    }

    @Test
    fun `el reproductor no se cachea nunca`() = runTest {
        val href = "${AtresplayerUrls.API}player/v1/episode/ep-1"
        responses[href] = { reply(it, 200, PLAYER_JSON) }
        repository.loadPlayback(href)
        repository.loadPlayback(href)
        assertEquals(2, hits.count { it == href })
    }

    private fun reply(request: Request, code: Int, body: String, vararg headers: Pair<String, String>): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(code)
            .message("test")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private companion object {
        const val ROW_URL = "https://api.atresplayer.com/client/v1/row/continuar"

        const val FEED_URL = "https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b"

        const val FEED_JSON = """{"id":"h","title":"atresplayer","rows":[
            {"type":"EPISODE","title":"Capítulos","href":"https://api.atresplayer.com/client/v1/row/row-1","rowSize":"L"}]}"""

        const val PAGE_JSON = """{"type":"EPISODE","title":"Capítulos","pageInfo":{"pageNumber":1,"totalPages":3},
            "itemRows":[{"title":"Julio Iglesias Jr.","type":"EPISODE","contentId":"ep-1",
            "link":{"href":"https://api.atresplayer.com/client/v1/page/episode/ep-1","pageType":"EPISODE"}}]}"""

        const val FORMAT_JSON = """{"id":"f1","title":"El Hormiguero","pageType":"FORMAT",
            "rows":[{"type":"EPISODE","title":"Capítulos","href":"https://api.atresplayer.com/client/v1/row/row-1"}]}"""

        const val PROGRAMMING_JSON = """{"type":"PROGRAMMING","itemRows":[
            {"title":"JUWELO","type":"LIVE","contentId":"x","startTime":1789800000000,"endTime":1789803600000}]}"""

        const val CHANNELS_JSON = """[{"id":"c1","title":"Canal 1","link":{"url":"/canal1/",
            "href":"https://api.atresplayer.com/client/v1/page/channel/c1","pageType":"CHANNEL"}}]"""

        const val CATEGORIES_JSON = """[{"title":"Series","link":{"url":"/series/",
            "href":"https://api.atresplayer.com/client/v1/page/channel/home?categoryId=cat1","pageType":"CATEGORY"}}]"""

        const val U7D_JSON = """[{"title":"Canal 1","link":{"url":"/canal1/u7d/",
            "href":"https://api.atresplayer.com/client/v1/page/u7d/c1","pageType":"U7D"}}]"""

        const val RESOLVED_JSON = """{"url":"/canal1/programas/el-hormiguero/","redirect":false,
            "href":"https://api.atresplayer.com/client/v1/page/format/f1","pageType":"FORMAT"}"""

        const val PLAYER_JSON = """{"id":"ep-1","titulo":"Julio Iglesias Jr.","live":false,
            "sources":[{"type":"application/vnd.apple.mpegurl","src":"https://nogeovod-fy.atresplayer.com/x/playlist.m3u8"}]}"""
    }
}
