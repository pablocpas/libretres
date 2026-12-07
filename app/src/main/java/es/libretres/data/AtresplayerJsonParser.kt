package es.libretres.data

import es.libretres.domain.SortOrder
import es.libretres.domain.AtresplayerUrls
import es.libretres.domain.CatalogItem
import es.libretres.domain.CatalogModule
import es.libretres.domain.Channel
import es.libretres.domain.ContentKind
import es.libretres.domain.ExploreEntry
import es.libretres.domain.CatalogPage
import es.libretres.domain.ExploreSection
import es.libretres.domain.ExploreSectionKind
import es.libretres.domain.FlowState
import es.libretres.domain.SearchEntity
import es.libretres.domain.FormatSeason
import es.libretres.domain.HomeFeed
import es.libretres.domain.HomeRow
import es.libretres.domain.ImageCrop
import es.libretres.domain.LiveInfo
import es.libretres.domain.PlaybackSource
import es.libretres.domain.ProgrammingEntry
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.domain.Visibility
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Página de la API convertida a modelos: lo que necesitan la portada y las fichas. */
data class PageDetail(
    val item: CatalogItem,
    val rows: List<HomeRow>,
    val seasons: List<FormatSeason>,
    /** En formatos de un solo capítulo (películas), enlace directo a la página del vídeo. */
    val episodeHref: String? = null,
    val playerHref: String?,
    val startOverHref: String?,
    val nextHref: String?,
    val previousHref: String?,
    /** Categorías y géneros con enlace: las etiquetas clicables de la ficha. */
    val tags: List<ExploreEntry> = emptyList(),
    /** Tráiler del formato o del capítulo (`linkTrailer`). */
    val trailer: CatalogItem? = null,
    /** Avance gratuito de un formato de pago (`linkFirstMinutes`). */
    val firstMinutes: CatalogItem? = null,
    /** En un clip, el capítulo del que sale (`linkEpisode`). */
    val fullEpisode: CatalogItem? = null,
    /** Versiones disponibles (`languages`). */
    val languages: List<String> = emptyList(),
    /** Descriptores de contenido (`codConduct`). */
    val contentWarnings: List<String> = emptyList(),
)

/** Respuesta de los endpoints de reproducción: manifiestos en claro y datos de la emisión. */
data class PlayerPayload(
    val id: String?,
    val title: String?,
    val durationMs: Long?,
    val maxQuality: String?,
    val ageRating: String?,
    val posterUrl: String?,
    val isLive: Boolean,
    val sources: List<PlaybackSource>,
    val liveSources: List<PlaybackSource>,
    val startOverSources: List<PlaybackSource>,
    /** `timeVideoStartOver`: segundos ya emitidos del programa en curso. */
    val startOverOffsetMs: Long?,
    val startsAtMillis: Long?,
    val endsAtMillis: Long?,
    val geoblocked: Boolean?,
)

/**
 * Parser tolerante de la API de atresplayer. El nombre de los campos cambia
 * entre endpoints y muchos son opcionales, así que se lee el árbol JSON
 * directamente en lugar de mapear a clases rígidas: lo que no se entiende se
 * ignora y nunca tumba la pantalla.
 */
class AtresplayerJsonParser(
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {
    // ---------------------------------------------------------------- portadas

    /** Página con `rows` (`page/channel`, `page/live`, `page/programming`, `page/u7d`…). */
    fun parseFeed(raw: String): HomeFeed {
        val root = json.parseToJsonElement(raw).jsonObject
        return HomeFeed(
            id = root.str("id"),
            title = root.str("title").orEmpty(),
            rows = rows(root),
        )
    }

    private fun rows(root: JsonObject): List<HomeRow> = root.arr("rows").orEmpty().mapIndexedNotNull { index, element ->
        val row = element as? JsonObject ?: return@mapIndexedNotNull null
        val type = row.str("type").orEmpty()
        val layout = layoutFor(type)
        if (layout == RowLayout.NONE) return@mapIndexedNotNull null
        HomeRow(
            id = index,
            title = row.str("title").orEmpty(),
            type = type,
            layout = layout,
            size = RowSize.from(row.str("rowSize")),
            contentUrl = row.str("href")?.takeIf { it.isNotBlank() },
            hideTitle = row.bool("hideTitle") ?: false,
            subtitle = row.str("subtitle") ?: row.str("description"),
            sortable = row.bool("sectionCategory") == true,
            defaultSort = SortOrder.fromQuery(row.str("defaultSortType")),
            recommendedUrl = row.str("hrefRecommended")?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Presentación de cada tipo de fila. Sigue el mapa de la app oficial
     * (`ItemRowRenderTypeResolver`): las `VERTICAL_*` y `FORMAT` son pósters, las
     * `EPISODE`/`VIDEO`/`HORIZONTAL_*` apaisadas, `SQUARE` cuadradas, etc.
     */
    fun layoutFor(type: String): RowLayout = when (type.uppercase()) {
        "HIGHLIGHT", "HIGHLIGHT_PREMIUM" -> RowLayout.HERO
        "MOSAIC", "VERTICAL_MOSAIC", "MOSAIC_INFO", "IMAGE", "IMAGE_CLEAR", "VERTICAL_IMAGE", "VERTICAL_INFO" ->
            RowLayout.MOSAIC
        "TOP_10" -> RowLayout.RANKED
        "PROMOTION", "OFFERS" -> RowLayout.PROMOTION
        "CHANNELS" -> RowLayout.CHANNEL
        "TAGS", "CATEGORY", "GENRE", "KEYWORD" -> RowLayout.CATEGORY
        "SQUARE", "FACES", "VERTICAL_SECTION", "HORIZONTAL_SECTION" -> RowLayout.SQUARE
        // `SHORTS`: vídeos cortos en vertical, al estilo de las redes. No se ofrecen.
        "MESSAGE", "ADV", "LOADING", "SHORTS" -> RowLayout.NONE
        "LIVE", "LIVE_CHANNEL", "PROGRAMMING", "U7D", "CONTINUEWATCHING", "WATCHING",
        "EPISODE", "VIDEO", "NEWS", "RECORDING", "RECORDED", "DOWNLOAD",
        "EPISODES_AND_CLIPS", "EPISODES_AND_CLIPS_AND_IMAGE", "EPISODES_AND_CLIPS_HEADER",
        "EPISODES_AND_CLIPS_FORMAT_HEADER", "EPISODES_AND_CLIPS_FORMAT",
        "HORIZONTAL_MIXED", "HORIZONTAL_INFO",
        // Un estreno destacado se enseña apaisado; el vertical tiene su propio tipo.
        "PREMIERE", "NEW_PREMIERE",
        // Calendario de adviento: casillas apaisadas; las cerradas, con candado.
        "HORIZONTAL_ADVENT",
        -> RowLayout.LANDSCAPE
        // Pósters: se enumeran aunque coincidan con el valor por defecto, para que
        // `KNOWN_TYPES` pueda comprobarse y un tipo nuevo salte en un test en vez de
        // convertirse en un póster por casualidad.
        "VERTICAL_FORMAT", "VERTICAL_FORMAT_EDITORIALAGGREGATOR", "VERTICAL_MIXED", "VERTICALS",
        "VERTICAL_U7D", "VERTICAL_PREMIERE", "VERTICAL_IMAGE", "VERTICAL_INFO", "VERTICAL_VIDEO",
        "FORMAT", "SEASON", "EDITORIALAGGREGATOR", "EDITORIALAGGREGATOR_VERTICAL",
        "RECORDING", "RECORDED", "DOWNLOAD",
        -> RowLayout.POSTER
        else -> RowLayout.POSTER
    }

    /** Tipos de fila que la app sabe pintar; el test lo comprueba contra la API real. */
    val KNOWN_ROW_TYPES: Set<String> get() = KNOWN_TYPES

    /** Una fila (`client/v1/row/…`): sus items y, si la hay, la paginación. */
    fun parseModule(raw: String, fallbackTitle: String = ""): CatalogModule {
        val root = json.parseToJsonElement(raw).jsonObject
        return CatalogModule(
            title = root.str("title").orEmpty().ifBlank { fallbackTitle },
            items = items(root),
            totalPages = root.obj("pageInfo")?.int("totalPages") ?: 0,
        )
    }

    fun parseItemPage(raw: String, fallbackTitle: String = ""): CatalogPage {
        val root = json.parseToJsonElement(raw).jsonObject
        val pageInfo = root.obj("pageInfo")
        return CatalogPage(
            items = items(root),
            page = pageInfo?.int("pageNumber") ?: 0,
            totalPages = pageInfo?.int("totalPages") ?: 0,
        )
    }

    /**
     * Items de una fila. Se descarta lo que no lleva a ninguna parte dentro de la
     * app: las noticias y las promociones sólo publican una URL web, y abrir un
     * navegador desde una tarjeta del catálogo no es lo que espera nadie. La regla
     * es general: si el ítem no tiene ni página ni vídeo, no se muestra.
     *
     * No se aplica a la parrilla (EPG), donde las emisiones en curso suelen venir
     * sin enlace y aun así hay que listarlas.
     */
    private fun items(root: JsonObject): List<CatalogItem> {
        // El texto de una tarjeta se oculta sólo si lo piden **la fila y el ítem**:
        // `ItemRowMapperImpl` hace `row.hasUseHideTextItemRow && item.hideTextRow`.
        // Mirando sólo el ítem se quedaban sin título dos tarjetas sueltas en
        // "Capítulos destacados", porque esa fila dice `useHideTextRow: false`.
        val hideTextInRow = root.bool("useHideTextRow") == true
        return root.arr("itemRows").orEmpty()
        // Fuera los formatos de móvil en vertical: shorts (`isShort`) y microseries
        // e historias en vertical (`vertical`). Una fila que se queda sin nada
        // desaparece; las mixtas conservan su contenido normal.
        .filterNot { element -> (element as? JsonObject)?.isVerticalSnack() == true }
        .mapNotNull { element -> (element as? JsonObject)?.let(::item) }
        .map { if (hideTextInRow) it.copy(hideText = it.hideTextRow) else it }
        .filter { it.pageHref != null || it.playerHref != null }
        // "atresplayer" es el canal raíz del catálogo, no un canal que emita: aparece
        // en las listas de canales pero no tiene directo que reproducir.
        .filterNot { it.kind == ContentKind.CHANNEL && it.id == AtresplayerUrls.HOME_CHANNEL_ID }
    }

    /** Parrilla de un canal: cada item trae su franja horaria. */
    fun parseProgramming(raw: String): List<ProgrammingEntry> {
        val root = json.parseToJsonElement(raw).jsonObject
        return root.arr("itemRows").orEmpty().mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val start = entry.long("startTime") ?: return@mapNotNull null
            val end = entry.long("endTime") ?: return@mapNotNull null
            ProgrammingEntry(item(entry), start, end)
        }
    }

    // ------------------------------------------------------------------ fichas

    /** Ficha de formato, episodio, vídeo, grabación o directo. */
    fun parsePageDetail(raw: String): PageDetail {
        val root = json.parseToJsonElement(raw).jsonObject
        val format = root.obj("format")
        val season = root.obj("currentSeason")
        // La página publica `genres` como lista; `genre` suelto sólo lo traen los
        // formatos. Leyendo únicamente `genre`, las fichas de episodio se quedaban
        // sin género.
        val genres = root.arr("genres").orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { text -> text.isNotBlank() } }
        val base = item(root)
        val monoChapter = base.monoChapter || format?.bool("monoChapter") == true
        return PageDetail(
            item = base.copy(
                formatId = format?.str("id") ?: base.formatId,
                formatTitle = (format?.str("title") ?: root.str("format"))?.trim() ?: base.formatTitle,
                seasonTitle = season?.str("title")?.trim() ?: base.seasonTitle,
                genre = genres.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: base.genre,
                description = base.description ?: root.str("shortDescription"),
                monoChapter = monoChapter,
            ),
            tags = root.arr("tags").orEmpty().mapNotNull { element ->
                    val tag = element as? JsonObject ?: return@mapNotNull null
                    val link = tag.obj("link") ?: return@mapNotNull null
                    val href = link.str("href").orEmpty()
                    if (href.isBlank()) return@mapNotNull null
                    ExploreEntry(
                        id = lastSegment(href).orEmpty(),
                        title = tag.str("title").orEmpty(),
                        imageUrl = null,
                        contentUrl = href,
                        kind = ContentKind.fromPageType(link.str("pageType").orEmpty()),
                    )
                },
            rows = rows(root),
            seasons = seasons(root),
            episodeHref = root.str("episode"),
            playerHref = root.str("urlVideo"),
            startOverHref = root.str("urlVideoStartOver"),
            nextHref = root.str("urlNextVideo"),
            previousHref = root.str("urlPreviousVideo"),
            trailer = linkedItem(root.obj("linkTrailer")),
            firstMinutes = linkedItem(root.obj("linkFirstMinutes")),
            fullEpisode = linkedItem(root.obj("linkEpisode"))
                // Un capítulo puede apuntarse a sí mismo: no es «otro» capítulo.
                ?.takeIf { it.resourceId != base.resourceId },
            languages = strings(root.arr("languages")),
            contentWarnings = strings(root.arr("codConduct")),
        )
    }

    /** Un `{url, href, pageType}` suelto de la ficha como ítem que se puede abrir o reproducir. */
    private fun linkedItem(link: JsonObject?, title: String = ""): CatalogItem? {
        val href = link?.str("href")?.takeIf { it.isNotBlank() } ?: return null
        val id = lastSegment(href)?.takeIf { it.isNotBlank() } ?: return null
        return CatalogItem(
            id = id,
            title = title,
            kind = ContentKind.fromPageType(link.str("pageType").orEmpty()),
            pageHref = href,
            webPath = link.str("url"),
        )
    }

    private fun strings(array: List<JsonElement>?): List<String> = array.orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { text -> text.isNotEmpty() } }

    /**
     * Temporadas de un formato. El `seasonId` que filtra los episodios va en la
     * query del `link`; `seasonNumber` es el número editorial y no siempre
     * coincide con el título ("Temporada 16" puede traer 17).
     */
    private fun seasons(root: JsonObject): List<FormatSeason> = root.arr("seasons").orEmpty()
        .mapNotNull { element ->
            val season = element as? JsonObject ?: return@mapNotNull null
            val link = season.obj("link") ?: return@mapNotNull null
            val href = link.str("href").orEmpty()
            FormatSeason(
                id = extractQuery(href, "seasonId") ?: lastSegment(href).orEmpty(),
                title = season.str("title").orEmpty(),
                number = season.int("seasonNumber"),
                href = href,
            )
        }

    // ---------------------------------------------------------------- buscador

    /** `page/search`: los `entityType` disponibles, con su rótulo. */
    fun parseSearchEntities(raw: String): List<SearchEntity> {
        val root = json.parseToJsonElement(raw).jsonObject
        return rows(root).mapNotNull { row ->
            val href = row.contentUrl ?: return@mapNotNull null
            val entityType = extractQuery(href, "entityType") ?: return@mapNotNull null
            SearchEntity(title = row.title, contentUrl = href, entityType = entityType)
        }
    }

    // ---------------------------------------------------------------- explorar

    /** `info/channels`: los canales de la plataforma. */
    fun parseChannels(raw: String): List<ExploreEntry> = (json.parseToJsonElement(raw) as? JsonArray).orEmpty()
        .mapNotNull { element ->
            val channel = element as? JsonObject ?: return@mapNotNull null
            val link = channel.obj("link")
            val id = channel.str("id").orEmpty()
            if (id == AtresplayerUrls.HOME_CHANNEL_ID) return@mapNotNull null
            ExploreEntry(
                id = id,
                title = channel.str("title").orEmpty(),
                imageUrl = null,
                contentUrl = link?.str("href").orEmpty(),
                kind = ContentKind.CHANNEL,
            )
        }

    /** `info/categories/{canal}`: las categorías del menú (Series, Cine, Noticias…). */
    fun parseCategories(raw: String): List<ExploreEntry> = (json.parseToJsonElement(raw) as? JsonArray).orEmpty()
        .mapNotNull { element ->
            val category = element as? JsonObject ?: return@mapNotNull null
            val link = category.obj("link") ?: return@mapNotNull null
            // «Vertical» es todo contenido en vertical para el móvil: no se ofrece.
            if (category.str("title")?.trim().equals("Vertical", ignoreCase = true)) return@mapNotNull null
            ExploreEntry(
                id = compositeId(link.str("href")),
                title = category.str("title").orEmpty(),
                imageUrl = null,
                contentUrl = link.str("href").orEmpty(),
                kind = ContentKind.CATEGORY,
            )
        }

    /** `info/u7d`: los últimos 7 días por canal. */
    fun parseU7d(raw: String): List<ExploreEntry> = (json.parseToJsonElement(raw) as? JsonArray).orEmpty()
        .mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val link = entry.obj("link") ?: return@mapNotNull null
            ExploreEntry(
                id = compositeId(link.str("href")),
                title = entry.str("title").orEmpty(),
                imageUrl = null,
                contentUrl = link.str("href").orEmpty(),
                kind = ContentKind.CATEGORY,
            )
        }

    /** Colores y logos de los canales (`properties?key=channels`). */
    fun parseChannelProperties(raw: String): List<Channel> {
        val array = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val channel = element as? JsonObject ?: return@mapNotNull null
            val id = channel.str("id") ?: return@mapNotNull null
            Channel(
                id = id,
                title = channel.str("title").orEmpty(),
                color = channel.str("color"),
                logoUrl = channel.str("imageURL"),
                whiteLogoUrl = channel.str("whiteImageURL"),
                liveBackgroundUrl = channel.str("bgLive"),
                webPath = channel.str("hardcodedPath"),
            )
        }
    }

    fun exploreSections(
        channels: List<ExploreEntry>,
        categories: List<ExploreEntry>,
        u7d: List<ExploreEntry>,
    ): List<ExploreSection> = listOfNotNull(
        channels.takeIf { it.isNotEmpty() }?.let {
            ExploreSection(ExploreSectionKind.CHANNELS, "Canales", it)
        },
        categories.takeIf { it.isNotEmpty() }?.let {
            ExploreSection(ExploreSectionKind.CATEGORIES, "Categorías", it)
        },
        u7d.takeIf { it.isNotEmpty() }?.let {
            ExploreSection(ExploreSectionKind.U7D, "Últimos 7 días", it)
        },
    )

    // --------------------------------------------------------------- reproductor

    fun parsePlayer(raw: String): PlayerPayload {
        val root = json.parseToJsonElement(raw).jsonObject
        return PlayerPayload(
            id = root.str("id"),
            title = root.str("titulo"),
            durationMs = root.double("duration")?.let { (it * 1000).toLong() },
            maxQuality = root.str("maxQuality"),
            ageRating = root.str("ageRating"),
            posterUrl = root.str("imgPoster"),
            isLive = root.bool("live") ?: false,
            sources = sources(root, "sources"),
            liveSources = sources(root, "sourcesLive"),
            startOverSources = sources(root, "sourcesStartOver"),
            startOverOffsetMs = root.double("timeVideoStartOver")?.let { (it * 1000).toLong() },
            startsAtMillis = root.long("startTime"),
            endsAtMillis = root.long("endTime"),
            geoblocked = root.bool("geoblocked"),
        )
    }

    private companion object {
        val KNOWN_TYPES = setOf(
            "HIGHLIGHT", "HIGHLIGHT_PREMIUM", "MOSAIC", "VERTICAL_MOSAIC", "MOSAIC_INFO",
            "IMAGE", "IMAGE_CLEAR", "VERTICAL_IMAGE", "VERTICAL_INFO", "TOP_10",
            "PROMOTION", "OFFERS", "CHANNELS", "TAGS", "CATEGORY", "GENRE", "KEYWORD",
            "SQUARE", "FACES", "VERTICAL_SECTION", "HORIZONTAL_SECTION", "MESSAGE", "ADV", "LOADING",
            "HORIZONTAL_ADVENT",
            "LIVE", "LIVE_CHANNEL", "PROGRAMMING", "U7D", "CONTINUEWATCHING", "WATCHING",
            "EPISODE", "VIDEO", "NEWS", "RECORDING", "RECORDED", "DOWNLOAD",
            "EPISODES_AND_CLIPS", "EPISODES_AND_CLIPS_AND_IMAGE", "EPISODES_AND_CLIPS_HEADER",
            "EPISODES_AND_CLIPS_FORMAT_HEADER", "EPISODES_AND_CLIPS_FORMAT",
            "HORIZONTAL_MIXED", "HORIZONTAL_INFO", "PREMIERE", "NEW_PREMIERE",
            "VERTICAL_FORMAT", "VERTICAL_FORMAT_EDITORIALAGGREGATOR", "VERTICAL_MIXED", "VERTICALS",
            "VERTICAL_U7D", "VERTICAL_PREMIERE", "VERTICAL_VIDEO", "FORMAT", "SEASON",
            "EDITORIALAGGREGATOR", "EDITORIALAGGREGATOR_VERTICAL", "SHORTS", "PREMIERE", "NEW_PREMIERE",
        )

        /** "Row mosaico - ", "Row vertical - "…: nombre interno de la fila en el CMS. */
        val PLACEHOLDER_PREFIX = Regex("^Row\\s+[a-z][a-záéíóúüñ]*\\s*-\\s*", RegexOption.IGNORE_CASE)

        /** En un género, "Género - Comedia" solo repite lo que ya se ve. */
        val MULTIPLE_SPACES = Regex(" {2,}")
        val GENRE_PREFIX = Regex("^G[eé]nero\\s*-\\s*", RegexOption.IGNORE_CASE)
    }

    private fun sources(root: JsonObject, key: String): List<PlaybackSource> = root.arr(key).orEmpty()
        .mapNotNull { element ->
            val source = element as? JsonObject ?: return@mapNotNull null
            val src = source.str("src") ?: return@mapNotNull null
            PlaybackSource(
                type = source.str("type").orEmpty(),
                src = src,
                drmWidevine = source.obj("drm")?.str("widevine"),
            )
        }

    // ------------------------------------------------------------------- items

    /**
     * Nombre de la tarjeta, sin la nomenclatura interna que el servicio deja en su
     * CMS. Hay ítems que se llaman literalmente "Row mosaico - Cara al show - Marc
     * Giró" o "Row mosaico - Género - Comedia": el prefijo es el nombre que le
     * pusieron a la fila, no el del contenido, y enseñarlo parece un error.
     *
     * Solo se quita el prefijo conocido (`Row <algo> - `) y, en los géneros, el
     * `Género - ` redundante. Un título que no siga esa forma se deja intacto.
     */
    private fun cleanTitle(title: String, kind: ContentKind): String {
        var cleaned = title.replaceFirst(PLACEHOLDER_PREFIX, "").trim()
        if (kind == ContentKind.GENRE) cleaned = cleaned.replaceFirst(GENRE_PREFIX, "").trim()
        return cleaned.ifBlank { title }.collapseSpaces()
    }

    /** El CMS deja espacios dobles («El Hormiguero  - Hombres G»), que en pantalla se ven. */
    private fun String.collapseSpaces(): String = replace(MULTIPLE_SPACES, " ")

    /** Shorts y contenido en vertical para el móvil (`isShort`, `vertical`). */
    private fun JsonObject.isVerticalSnack(): Boolean = bool("isShort") == true || bool("vertical") == true

    private fun item(o: JsonObject): CatalogItem {
        val link = o.obj("link")
        val linkFormat = o.obj("linkFormat")
        val pageType = link?.str("pageType") ?: o.str("pageType")
        val rawType = o.str("type") ?: pageType
        val kind = ContentKind.fromPageType(pageType).takeIf { it != ContentKind.UNKNOWN }
            ?: ContentKind.fromPageType(rawType)
        val start = o.long("startTime")
        val end = o.long("endTime")
        val pageHref = link?.str("href") ?: o.obj("self")?.str("href")
        return CatalogItem(
            id = o.str("contentId") ?: o.str("id").orEmpty(),
            // El recurso lo dice el `href`, no el `contentId`.
            resourceId = lastSegment(pageHref).orEmpty(),
            // `block` no es un título: es la marca de una casilla de calendario cerrada.
            title = if (o.bool("isBlocked") == true) "" else cleanTitle(o.str("title").orEmpty(), kind),
            // Hay destacados cuyo subtítulo repite el título («Sidosa» / «Sidosa»):
            // la tarjeta lo pintaba dos veces en vez del rótulo.
            subtitle = o.str("subTitle")?.takeUnless { it.trim().equals(o.str("title")?.trim(), ignoreCase = true) },
            description = o.str("description"),
            kind = kind,
            pageHref = pageHref,
            webPath = link?.str("url") ?: o.obj("self")?.str("url"),
            images = images(o),
            // La API publica las dos grafías según el endpoint.
            formatId = (o.str("formatId") ?: o.str("formatID")) ?: linkFormat?.str("href")?.let(::lastSegment),
            // `linkFormat` casi nunca trae título: el programa de un episodio o un
            // clip viene en `subTitle` ("El Hormiguero"), y sólo esos tipos lo usan.
            formatTitle = linkFormat?.str("title")
                ?: o.str("subTitle")?.takeIf { kind == ContentKind.EPISODE || kind == ContentKind.VIDEO },
            seasonTitle = o.str("seasonTitle"),
            seasonNumber = o.int("seasonNumber"),
            episodeNumber = o.int("numberOfEpisode"),
            durationMs = o.double("duration")?.let { (it * 1000).toLong() },
            publicationDateMs = o.long("publicationDate") ?: o.str("publicationDate")?.let(::parseIsoDate),
            ageRating = o.str("ageRating"),
            // En las páginas de episodio `category` es un objeto con su título; en
            // las de formato, un texto suelto.
            category = o.str("category") ?: o.obj("category")?.str("title"),
            genre = o.str("genre") ?: o.arr("genres").orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { text -> text.isNotBlank() } }
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            channelId = o.str("mainChannel"),
            channelTitle = o.obj("channel")?.str("title"),
            channelLogoUrl = o.str("logoURL"),
            visibility = Visibility.from(o.str("visibility")),
            flowState = FlowState.from(o.str("nationalFlowState")) ?: FlowState.from(o.str("internationalFlowState")),
            drm = o.bool("drm"),
            open = o.bool("open"),
            claim = o.str("claim"),
            hideClaim = o.bool("hideClaimHighlight") ?: false,
            originalTitle = o.str("originalTitle"),
            monoChapter = o.bool("monoChapter") ?: false,
            episodeTitle = o.str("episodeTitle")?.collapseSpaces(),
            seasonEpNumber = o.str("seasonEpNumber"),
            productionYear = o.str("productionYear"),
            progress = o.double("progress")?.toFloat()?.takeIf { it > 0f }?.coerceAtMost(1f),
            // Un pódcast sin vídeo es audio: se reproduce en segundo plano.
            isAudio = o.bool("audio") == true ||
                (o.bool("podcast") == true && o.bool("videoPodcast") != true),
            isVertical = o.bool("vertical") == true,
            packageId = o.str("packageId"),
            tagType = o.str("tagType"),
            hideTextRow = o.bool("hideTextRow") == true,
            sticker = o.str("stickerU7D"),
            aggregatorType = o.str("aggregatorType"),
            calendarDay = o.int("numberDay"),
            locked = o.bool("isBlocked") == true,
            live = if (start != null || end != null || o.bool("geoblocked") != null) {
                LiveInfo(
                    startsAtMillis = start,
                    endsAtMillis = end,
                    geoblocked = o.bool("geoblocked"),
                    isRecording = rawType?.uppercase() == "RECORDING",
                    availableInU7d = o.bool("recording") ?: false,
                    nextTitle = o.obj("nextProgram")?.str("title"),
                )
            } else {
                null
            },
        )
    }

    /**
     * Recortes de imagen. La API publica un directorio por recorte en
     * `image.images`; cuando falta, se usan los atajos `pathHorizontal`,
     * `pathVertical` y `pathCharacter` del mismo objeto.
     */
    private fun images(o: JsonObject): Map<ImageCrop, String> {
        val image = o.obj("image") ?: return emptyMap()
        val result = mutableMapOf<ImageCrop, String>()
        image.obj("images")?.forEach { (key, value) ->
            val crop = ImageCrop.entries.firstOrNull { it.apiName == key.uppercase() } ?: return@forEach
            (value as? JsonObject)?.str("path")?.takeIf { it.isNotBlank() }?.let { result[crop] = it }
        }
        image.str("pathHorizontal")?.let { if (result[ImageCrop.HORIZONTAL] == null) result[ImageCrop.HORIZONTAL] = it }
        image.str("pathVertical")?.let { if (result[ImageCrop.VERTICAL] == null) result[ImageCrop.VERTICAL] = it }
        image.str("pathCharacter")?.let { if (result[ImageCrop.CHARACTER] == null) result[ImageCrop.CHARACTER] = it }
        return result
    }
}

// ------------------------------------------------------------------- utilidades

/**
 * Fecha ISO (`2026-09-17`) a milisegundos. La API publica la fecha de publicación
 * como número en unos sitios y como texto en otros.
 */
private fun parseIsoDate(value: String): Long? = runCatching {
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .parse(value)?.time
}.getOrNull()

private fun JsonObject.str(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull

private fun JsonObject.int(key: String): Int? = long(key)?.toInt()

private fun JsonObject.double(key: String): Double? = (get(key) as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.bool(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.obj(key: String): JsonObject? = (get(key) as? JsonObject)

private fun JsonObject.arr(key: String): List<JsonElement>? = (get(key) as? JsonArray)

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

/** `?entityType=X` o `?seasonId=Y` de un href de la API. */
internal fun extractQuery(href: String?, name: String): String? = href
    ?.substringAfter('?', missingDelimiterValue = "")
    ?.split('&')
    ?.firstOrNull { it.startsWith("$name=") }
    ?.substringAfter('=')
    ?.takeIf { it.isNotBlank() }

/** Último segmento de una ruta (`page/format/abc` -> `abc`), sin la query. */
internal fun lastSegment(href: String?): String? = href
    ?.substringBefore('?')
    ?.trimEnd('/')
    ?.substringAfterLast('/')
    ?.takeIf { it.isNotBlank() }

/** Id de una categoría a partir de su href (`…?categoryId=xyz`). */
internal fun compositeId(href: String?): String =
    extractQuery(href, "categoryId") ?: lastSegment(href) ?: href.orEmpty()
