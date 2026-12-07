package es.libretres.data

import es.libretres.domain.AtresplayerUrls
import es.libretres.domain.CatalogItem
import es.libretres.domain.CatalogLoad
import es.libretres.domain.CatalogModule
import es.libretres.domain.CatalogPage
import es.libretres.domain.Channel
import es.libretres.domain.ExploreSection
import es.libretres.domain.HomeFeed
import es.libretres.domain.ProgrammingEntry
import es.libretres.domain.SearchEntity
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Ausencia de copia local cuando se pidió solo caché. */
class NotCachedException : NoSuchElementException("Sin copia local")

/** La API pide sesión con 401 o 403 en las filas que dependen de la cuenta. */
private fun Int.requiresSession(): Boolean = this == 401 || this == 403

/** Enlace de la web ya resuelto por la API a su recurso. */
data class ResolvedLink(val href: String, val pageType: String?)

interface CatalogRepository {
    /** Con [cachedOnly], devuelve la copia local sin tocar la red, o lanza [NotCachedException]. */
    suspend fun loadPortada(url: String, forceRefresh: Boolean = false, cachedOnly: Boolean = false): CatalogLoad<HomeFeed>

    suspend fun loadModule(url: String, title: String = "", forceRefresh: Boolean = false, cachedOnly: Boolean = false): CatalogLoad<CatalogModule>

    /** Fila paginada ("Ver todo"). */
    suspend fun loadModulePage(url: String, page: Int, forceRefresh: Boolean = false): CatalogLoad<CatalogPage>

    /** Ficha genérica: formato, episodio, vídeo, grabación o directo. */
    suspend fun loadPage(href: String, forceRefresh: Boolean = false, cachedOnly: Boolean = false): CatalogLoad<PageDetail>

    /** Ficha de un formato, opcionalmente acotada a una temporada. */
    suspend fun loadFormatPage(formatId: String, seasonId: String? = null, forceRefresh: Boolean = false): CatalogLoad<PageDetail>

    /**
     * Siguiente episodio de una emisión, según la propia API
     * (`page/episode/next/{id}`), o `null` si no hay.
     */
    suspend fun loadNextEpisode(episodeId: String): CatalogItem?

    /** Pestañas del buscador. */
    suspend fun loadSearchEntities(forceRefresh: Boolean = false): CatalogLoad<List<SearchEntity>>

    /** Resultados de una pestaña del buscador. */
    suspend fun search(contentUrl: String, text: String, page: Int = 0, size: Int = 20): CatalogLoad<CatalogPage>

    /** Menú de Explorar: canales, categorías y últimos 7 días. */
    suspend fun loadExplore(forceRefresh: Boolean = false): CatalogLoad<List<ExploreSection>>

    /** Colores y logos de los canales, indexados por id. */
    suspend fun loadChannels(forceRefresh: Boolean = false): CatalogLoad<Map<String, Channel>>

    /** Parrilla de un canal para un día (`dd-MM-yyyy`). */
    suspend fun loadProgramming(channelId: String, date: String?, forceRefresh: Boolean = false): CatalogLoad<List<ProgrammingEntry>>

    /** Fila de directos en emisión. */
    suspend fun loadLiveRow(forceRefresh: Boolean = false): CatalogLoad<CatalogModule>

    /**
     * Resuelve una ruta de la web a su recurso de API (`client/v1/url?href=`).
     * Devuelve `null` si la ruta no existe.
     */
    suspend fun resolveWebPath(path: String): ResolvedLink?

    /**
     * Respuesta del reproductor. **Nunca se cachea**: las URLs de manifiesto
     * llevan firma (`pulse`) o ventana temporal y caducan en minutos.
     */
    suspend fun loadPlayback(playerHref: String): String = fetchRaw(playerHref)

    /** Una propiedad remota en bruto (texto o JSON, según la clave). */
    suspend fun loadProperty(key: String): String = fetchRaw(AtresplayerUrls.property(key))

    suspend fun fetchRaw(url: String): String
}

class DefaultCatalogRepository(
    private val httpClient: TextHttpClient,
    private val parser: AtresplayerJsonParser,
    private val cache: RawDocumentCache,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : CatalogRepository {
    override suspend fun loadPortada(
        url: String,
        forceRefresh: Boolean,
        cachedOnly: Boolean,
    ): CatalogLoad<HomeFeed> = loadDocument(url, forceRefresh, HOME_FRESH_MS, HOME_STALE_MS, parser::parseFeed, cachedOnly)

    override suspend fun loadModule(
        url: String,
        title: String,
        forceRefresh: Boolean,
        cachedOnly: Boolean,
    ): CatalogLoad<CatalogModule> {
        val loaded = try {
            loadDocument(
                url = url,
                forceRefresh = forceRefresh,
                freshForMillis = MODULE_FRESH_MS,
                staleForMillis = MODULE_STALE_MS,
                parse = { parser.parseModule(it, title) },
                cachedOnly = cachedOnly,
            )
        } catch (denied: HttpStatusException) {
            // Sin sesión, "Seguir viendo", "Mi lista" y las grabaciones responden 401.
            // No es un fallo: es una fila que no existe para quien no ha entrado, así
            // que se devuelve vacía y la portada la oculta en vez de pintar un error.
            if (!denied.statusCode.requiresSession()) throw denied
            return CatalogLoad(CatalogModule(title = title, items = emptyList()), isStale = false)
        }
        return loaded
    }

    override suspend fun loadModulePage(url: String, page: Int, forceRefresh: Boolean): CatalogLoad<CatalogPage> {
        val paged = withPage(url, page)
        return loadDocument(paged, forceRefresh, MODULE_FRESH_MS, MODULE_STALE_MS, parser::parseItemPage)
    }

    override suspend fun loadPage(
        href: String,
        forceRefresh: Boolean,
        cachedOnly: Boolean,
    ): CatalogLoad<PageDetail> = loadDocument(href, forceRefresh, PAGE_FRESH_MS, PAGE_STALE_MS, parser::parsePageDetail, cachedOnly)

    override suspend fun loadFormatPage(
        formatId: String,
        seasonId: String?,
        forceRefresh: Boolean,
    ): CatalogLoad<PageDetail> {
        val url = buildString {
            append(AtresplayerUrls.API).append("client/v1/page/format/").append(encode(formatId))
            if (!seasonId.isNullOrBlank()) append("?seasonId=").append(encode(seasonId))
        }
        return loadDocument(url, forceRefresh, PAGE_FRESH_MS, PAGE_STALE_MS, parser::parsePageDetail)
    }

    override suspend fun loadNextEpisode(episodeId: String): CatalogItem? {
        val href = "${AtresplayerUrls.API}client/v1/page/episode/next/${encode(episodeId)}"
        return try {
            val page = loadPage(href).value
            page.item.copy(playerHref = page.playerHref).takeIf { page.playerHref != null }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Sin siguiente, la API responde vacío o con error: no hay nada que ofrecer.
            null
        }
    }

    override suspend fun loadSearchEntities(forceRefresh: Boolean): CatalogLoad<List<SearchEntity>> = loadDocument(
        AtresplayerUrls.SEARCH_PAGE, forceRefresh, CONFIG_FRESH_MS, CONFIG_STALE_MS, parser::parseSearchEntities,
    )

    override suspend fun search(
        contentUrl: String,
        text: String,
        page: Int,
        size: Int,
    ): CatalogLoad<CatalogPage> {
        val url = "${withPage(contentUrl, page)}&text=${encode(text)}&size=$size"
        // Las búsquedas no se persisten en disco: llenan la caché de consultas sueltas.
        return CatalogLoad(fetchParsed(url, parser::parseItemPage), isStale = false)
    }

    override suspend fun loadExplore(forceRefresh: Boolean): CatalogLoad<List<ExploreSection>> = coroutineScope {
        val channels = async { loadList(AtresplayerUrls.CHANNELS, forceRefresh, parser::parseChannels) }
        val categories = async { loadList(AtresplayerUrls.CATEGORIES, forceRefresh, parser::parseCategories) }
        val u7d = async { loadList(AtresplayerUrls.U7D, forceRefresh, parser::parseU7d) }
        val channelsResult = channels.await()
        val categoriesResult = categories.await()
        val u7dResult = u7d.await()
        CatalogLoad(
            value = parser.exploreSections(channelsResult.value, categoriesResult.value, u7dResult.value),
            isStale = channelsResult.isStale || categoriesResult.isStale || u7dResult.isStale,
        )
    }

    override suspend fun loadChannels(forceRefresh: Boolean): CatalogLoad<Map<String, Channel>> {
        val loaded = loadDocument(
            AtresplayerUrls.CHANNEL_PROPERTIES, forceRefresh, CONFIG_FRESH_MS, CONFIG_STALE_MS, parser::parseChannelProperties,
        )
        return CatalogLoad(loaded.value.associateBy(Channel::id), loaded.isStale)
    }

    override suspend fun loadProgramming(
        channelId: String,
        date: String?,
        forceRefresh: Boolean,
    ): CatalogLoad<List<ProgrammingEntry>> {
        val url = "${AtresplayerUrls.API}client/v1/row/programming/${encode(channelId)}" + (date?.let { "?date=${encode(it)}" } ?: "")
        return loadDocument(url, forceRefresh, LIVE_FRESH_MS, LIVE_STALE_MS, parser::parseProgramming)
    }

    override suspend fun loadLiveRow(forceRefresh: Boolean): CatalogLoad<CatalogModule> = loadDocument(
        url = "${AtresplayerUrls.API}client/v1/row/live",
        forceRefresh = forceRefresh,
        freshForMillis = LIVE_FRESH_MS,
        staleForMillis = LIVE_STALE_MS,
        parse = { parser.parseModule(it, "En directo") },
    )

    override suspend fun resolveWebPath(path: String): ResolvedLink? {
        val url = "${AtresplayerUrls.URL_RESOLVER}?href=${encode(path)}"
        return try {
            val root = fetchParsed(url) { json.parseToJsonElement(it) } as? JsonObject ?: return null
            val href = (root["href"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
            val pageType = (root["pageType"] as? JsonPrimitive)?.contentOrNull
            ResolvedLink(href, pageType)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (missing: HttpStatusException) {
            if (missing.statusCode == 404) null else throw missing
        }
    }

    override suspend fun fetchRaw(url: String): String = runInterruptible(Dispatchers.IO) { httpClient.get(url) }

    /** Las propiedades se sirven con diez minutos de validez; la copia sirve de respaldo sin red. */
    override suspend fun loadProperty(key: String): String =
        loadDocument(AtresplayerUrls.property(key), false, PROPERTY_FRESH_MS, CONFIG_STALE_MS, { it }).value

    /** Descarga en IO y parseo en Default: ningún endpoint devuelve el trabajo de JSON a Main. */
    private suspend fun <T> fetchParsed(url: String, parse: (String) -> T): T =
        withContext(Dispatchers.Default) { parse(fetchRaw(url)) }

    private suspend fun fetchRaw(url: String, etag: String?): TextResponse =
        runInterruptible(Dispatchers.IO) { httpClient.fetch(url, etag) }

    private suspend fun <T> loadList(
        url: String,
        forceRefresh: Boolean,
        parse: (String) -> List<T>,
    ): CatalogLoad<List<T>> = loadDocument(url, forceRefresh, CONFIG_FRESH_MS, CONFIG_STALE_MS, parse)

    /** Añade o sustituye `page` en una URL de fila. */
    private fun withPage(url: String, page: Int): String = when {
        url.contains("page=") -> url.replace(Regex("page=\\d+"), "page=$page")
        url.contains('?') -> "$url&page=$page"
        else -> "$url?page=$page"
    }

    private fun encode(segment: String): String = URLEncoder.encode(segment, "UTF-8")

    /**
     * Petición bloqueante de OkHttp en IO e interrumpible: al cancelar la corrutina
     * (un refresh, salir de la pantalla) la conexión se corta en vez de seguir
     * descargando y ocupando un hueco del pool.
     */
    private suspend fun <T> loadDocument(
        url: String,
        forceRefresh: Boolean,
        freshForMillis: Long,
        staleForMillis: Long,
        parse: (String) -> T,
        cachedOnly: Boolean = false,
    ): CatalogLoad<T> = withContext(Dispatchers.IO) {
        val now = nowMillis()
        val cached = cache.read(url)
        val age = cached?.let { now - it.savedAtMillis } ?: Long.MAX_VALUE
        // Solo se parsea la copia local cuando hace falta: está fresca o la red falla.
        val cachedValue: T? by lazy { cached?.let { runCatching { parse(it.raw) }.getOrNull() } }

        if (cachedOnly) {
            return@withContext cachedValue?.let { CatalogLoad(it, isStale = age > freshForMillis) } ?: throw NotCachedException()
        }
        if (!forceRefresh && age <= freshForMillis) {
            cachedValue?.let { return@withContext CatalogLoad(it, isStale = false) }
        }

        try {
            // Con copia local se revalida por ETag: un 304 no descarga nada.
            val response = fetchRaw(url, cached?.etag)
            if (response.notModified && cached != null) {
                cache.touch(url, now)
                CatalogLoad(cachedValue ?: parse(cached.raw), isStale = false)
            } else {
                val raw = response.body ?: throw IOException("Respuesta vacía")
                val value = parse(raw)
                try {
                    cache.write(url, raw, now, response.etag)
                } catch (_: IOException) {
                    // La persistencia es opcional: una descarga válida se muestra aunque no haya espacio.
                }
                CatalogLoad(value, isStale = false)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (networkError: Exception) {
            val fallback = if (age <= staleForMillis) cachedValue else null
            fallback?.let { CatalogLoad(it, isStale = true) } ?: throw networkError
        }
    }

    private companion object {
        const val HOME_FRESH_MS = 2 * 60 * 1_000L
        const val HOME_STALE_MS = 24 * 60 * 60 * 1_000L
        const val MODULE_FRESH_MS = 5 * 60 * 1_000L
        const val MODULE_STALE_MS = 24 * 60 * 60 * 1_000L
        const val PAGE_FRESH_MS = 15 * 60 * 1_000L
        const val PAGE_STALE_MS = 7 * 24 * 60 * 60 * 1_000L
        const val CONFIG_FRESH_MS = 60 * 60 * 1_000L
        const val PROPERTY_FRESH_MS = 10 * 60 * 1_000L
        const val CONFIG_STALE_MS = 7 * 24 * 60 * 60 * 1_000L
        const val LIVE_FRESH_MS = 60 * 1_000L
        const val LIVE_STALE_MS = 60 * 60 * 1_000L
    }
}
