package es.libretres.testing

import es.libretres.data.CatalogRepository
import es.libretres.data.NotCachedException
import es.libretres.data.PageDetail
import es.libretres.data.ResolvedLink
import es.libretres.domain.CatalogItem
import es.libretres.domain.CatalogLoad
import es.libretres.domain.CatalogModule
import es.libretres.domain.CatalogPage
import es.libretres.domain.Channel
import es.libretres.domain.ContentKind
import es.libretres.domain.ExploreEntry
import es.libretres.domain.ExploreSection
import es.libretres.domain.FormatSeason
import es.libretres.domain.HomeFeed
import es.libretres.domain.HomeRow
import es.libretres.domain.ProgrammingEntry
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.domain.SearchEntity
import java.io.IOException

/**
 * Repositorio en memoria para los tests: sirve fixtures fijas por URL y permite
 * provocar fallos y latencia sin red.
 */
class FakeCatalogRepository : CatalogRepository {
    var feeds: Map<String, HomeFeed> = emptyMap()
    var modules: Map<String, CatalogModule> = emptyMap()
    var pages: Map<String, PageDetail> = emptyMap()
    var pageItems: Map<String, List<CatalogItem>> = emptyMap()
    var searchEntities: List<SearchEntity> = emptyList()
    var searchResults: Map<String, List<CatalogItem>> = emptyMap()
    var searchTotalPages: Int? = null
    var exploreSections: List<ExploreSection> = emptyList()
    var channels: Map<String, Channel> = emptyMap()
    var programming: List<ProgrammingEntry> = emptyList()
    var resolvedLinks: Map<String, ResolvedLink> = emptyMap()
    var playback: String = "{}"
    var failWith: Exception? = null
    /** URLs cuyo acceso debe fallar, para probar secciones parcialmente caídas. */
    var failingUrls: Set<String> = emptySet()
    var requests: MutableList<String> = mutableListOf()

    /**
     * Registra la petición y responde. [url] es la clave real con la que se declaran
     * fallos y fixtures; [requestKey] sólo cambia lo que se apunta en [requests]
     * (por ejemplo la página pedida), para no confundir las dos.
     */
    private fun <T> respond(url: String, value: T, isStale: Boolean = false, requestKey: String = url): CatalogLoad<T> {
        requests += requestKey
        failWith?.let { throw it }
        if (url in failingUrls) throw IOException("fallo simulado")
        return CatalogLoad(value, isStale)
    }

    override suspend fun loadPortada(url: String, forceRefresh: Boolean, cachedOnly: Boolean): CatalogLoad<HomeFeed> {
        val feed = feeds[url] ?: throw NotCachedException()
        return respond(url, feed)
    }

    override suspend fun loadModule(
        url: String,
        title: String,
        forceRefresh: Boolean,
        cachedOnly: Boolean,
    ): CatalogLoad<CatalogModule> {
        val module = modules[url] ?: throw NotCachedException()
        return respond(url, module)
    }

    /** Se ejecuta antes de responder una página: permite retener una respuesta y probar carreras. */
    var beforePage: (suspend (url: String) -> Unit)? = null

    override suspend fun loadModulePage(url: String, page: Int, forceRefresh: Boolean): CatalogLoad<CatalogPage> {
        beforePage?.invoke(url)
        val items = pageItems[url] ?: emptyList()
        val totalPages = if (items.isEmpty()) 0 else 2
        return respond(url, CatalogPage(items, page, totalPages), requestKey = "$url#page=$page")
    }

    override suspend fun loadPage(href: String, forceRefresh: Boolean, cachedOnly: Boolean): CatalogLoad<PageDetail> {
        val page = pages[href] ?: throw NotCachedException()
        return respond(href, page)
    }

    override suspend fun loadFormatPage(
        formatId: String,
        seasonId: String?,
        forceRefresh: Boolean,
    ): CatalogLoad<PageDetail> {
        val key = if (seasonId == null) formatId else "$formatId?$seasonId"
        val page = pages[key] ?: throw NotCachedException()
        return respond(key, page)
    }

    /** Siguiente episodio servido por la fake, por id de episodio. */
    var nextEpisodes: Map<String, CatalogItem> = emptyMap()

    override suspend fun loadNextEpisode(episodeId: String): CatalogItem? {
        requests += "next:$episodeId"
        failWith?.let { throw it }
        return nextEpisodes[episodeId]
    }

    override suspend fun loadSearchEntities(forceRefresh: Boolean): CatalogLoad<List<SearchEntity>> =
        respond("search-entities", searchEntities)

    override suspend fun search(
        contentUrl: String,
        text: String,
        page: Int,
        size: Int,
    ): CatalogLoad<CatalogPage> {
        val items = searchResults[text].orEmpty()
        return respond(
            contentUrl,
            CatalogPage(items, page, searchTotalPages ?: if (items.isEmpty()) 0 else 1),
            requestKey = "$contentUrl&text=$text&size=$size&page=$page",
        )
    }

    override suspend fun loadExplore(forceRefresh: Boolean): CatalogLoad<List<ExploreSection>> =
        respond("explore", exploreSections)

    override suspend fun loadChannels(forceRefresh: Boolean): CatalogLoad<Map<String, Channel>> =
        respond("channels", channels)

    override suspend fun loadProgramming(
        channelId: String,
        date: String?,
        forceRefresh: Boolean,
    ): CatalogLoad<List<ProgrammingEntry>> = respond("$channelId#$date", programming)

    override suspend fun loadLiveRow(forceRefresh: Boolean): CatalogLoad<CatalogModule> =
        respond("live", CatalogModule("En directo", modules["live"]?.items.orEmpty()))

    override suspend fun resolveWebPath(path: String): ResolvedLink? {
        requests += path
        failWith?.let { throw it }
        return resolvedLinks[path]
    }

    override suspend fun loadPlayback(playerHref: String): String {
        requests += playerHref
        failWith?.let { throw it }
        return playback
    }

    override suspend fun fetchRaw(url: String): String = respond(url, playback).value
}

// ---------------------------------------------------------------- fixtures

fun sampleItem(
    id: String = "item-1",
    title: String = "Episodio 1",
    kind: ContentKind = ContentKind.EPISODE,
    formatId: String? = "format-1",
): CatalogItem = CatalogItem(
    id = id,
    title = title,
    kind = kind,
    formatId = formatId,
    images = mapOf(
        es.libretres.domain.ImageCrop.HORIZONTAL to "https://imagenes.atresplayer.com/atp/x/",
        es.libretres.domain.ImageCrop.VERTICAL to "https://imagenes.atresplayer.com/atp/y/",
    ),
)

fun sampleRow(
    id: Int = 0,
    title: String = "Capítulos",
    layout: RowLayout = RowLayout.LANDSCAPE,
    url: String = "https://api.atresplayer.com/client/v1/row/row-$id",
): HomeRow = HomeRow(
    id = id,
    title = title,
    type = "EPISODE",
    layout = layout,
    size = RowSize.L,
    contentUrl = url,
)

fun sampleFeed(rows: List<HomeRow> = listOf(sampleRow())): HomeFeed = HomeFeed(id = "home", title = "atresplayer", rows = rows)

fun sampleModule(
    items: List<CatalogItem> = listOf(sampleItem()),
    title: String = "Capítulos",
    totalPages: Int = 0,
): CatalogModule = CatalogModule(title, items, totalPages)

fun samplePage(
    item: CatalogItem = sampleItem(),
    rows: List<HomeRow> = listOf(sampleRow()),
    seasons: List<FormatSeason> = emptyList(),
    playerHref: String? = "https://api.atresplayer.com/player/v1/episode/" + item.id,
): PageDetail = PageDetail(
    item = item,
    rows = rows,
    seasons = seasons,
    playerHref = playerHref,
    startOverHref = null,
    nextHref = null,
    previousHref = null,
)

fun sampleExploreEntry(
    id: String = "channel-1",
    title: String = "Canal 1",
    kind: ContentKind = ContentKind.CHANNEL,
    url: String = "https://api.atresplayer.com/client/v1/page/channel/channel-1",
): ExploreEntry = ExploreEntry(id = id, title = title, imageUrl = null, contentUrl = url, kind = kind)
