package es.libretres.domain

/**
 * Recortes que publica atresplayer en `image.images`; el nombre es el de la API.
 *
 * No son variantes decorativas: cada uno está pensado para un sitio.
 *  - `*_HIGHLIGHTED` es el arte del carrusel destacado, ya compuesto para ello.
 *  - `*_CLEAN` es el arte sin rótulos quemados.
 *  - `*_CLEAN_LEFT_MARGIN` es el arte con el sujeto a un lado y hueco a la
 *    izquierda: es el que usan las cabeceras de ficha para que el texto no tape
 *    la cara, y el que más publica la API.
 *  - `*_ALTERNATE` es una segunda versión, útil como respaldo.
 */
enum class ImageCrop(val apiName: String) {
    HORIZONTAL("HORIZONTAL"),
    HORIZONTAL_CLEAN("HORIZONTAL_CLEAN"),
    HORIZONTAL_CLEAN_ALTERNATE("HORIZONTAL_CLEAN_ALTERNATE"),
    HORIZONTAL_CLEAN_LEFT_MARGIN("HORIZONTAL_CLEAN_LEFT_MARGIN"),
    HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE("HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE"),
    HORIZONTAL_HIGHLIGHTED("HORIZONTAL_HIGHLIGHTED"),
    VERTICAL("VERTICAL"),
    VERTICAL_CLEAN("VERTICAL_CLEAN"),
    VERTICAL_CLEAN_ALTERNATE("VERTICAL_CLEAN_ALTERNATE"),
    VERTICAL_HIGHLIGHTED("VERTICAL_HIGHLIGHTED"),
    SQUARE("SQUARE"),
    CHARACTER("CHARACTER"),
    ;

    companion object {
        /** Todos los recortes que publica la API, para poder comprobarlo en un test. */
        val API_NAMES: Set<String> get() = entries.map { it.apiName }.toSet()
    }
}

/**
 * Tamaños de imagen, tomados de los que usa la app oficial (`com.a3.sgt.ui.util.Crops`).
 * El recorte se pide añadiendo `{ancho}x{alto}.jpg` a la ruta del directorio que
 * devuelve la API.
 *
 * Dos reglas, las dos comprobadas contra el servidor de imágenes:
 *
 *  1. **Solo estas medidas existen.** Cualquier otra responde `503`, y la tarjeta
 *     sale vacía. Por eso [SERVED] las enumera y hay una prueba que lo comprueba.
 *  2. **La proporción tiene que ser la de la tarjeta.** El servidor recorta a la
 *     proporción que se le pide y luego la tarjeta vuelve a recortar para llenar su
 *     hueco: si no coinciden, se pierde contenido por los lados (títulos de póster
 *     cortados). Por eso cada medida es la de la presentación a la que sirve.
 */
object ImageSizes {
    /** Carrusel destacado, 16:9. */
    const val HERO = "1280x720"

    /** Tarjetas apaisadas y mosaicos, 16:9. */
    const val LANDSCAPE = "480x270"
    const val LANDSCAPE_LARGE = "1280x720"

    /** Pósters, 9:16. */
    const val POSTER = "360x640"
    const val POSTER_LARGE = "720x1280"

    /** Caras y cuadradas, 1:1. */
    const val SQUARE = "480x480"
    const val CHARACTER = "170x170"

    /** Todas las medidas que sirve `imagenes.atresplayer.com`. */
    val SERVED: Set<String> = setOf(
        "170x170", "265x466", "360x640", "386x217", "480x270", "480x360", "480x480",
        "600x100", "720x225", "720x540", "720x960", "720x1280", "1280x720",
        "1366x300", "1660x364", "1750x750", "1920x960",
    )
}

/**
 * Cómo pinta la UI una fila; se deduce del `type` editorial y del `rowSize` que
 * declara la propia API, nunca de una lista cerrada de ids.
 */
enum class RowLayout {
    /** `HIGHLIGHT`: carrusel a ancho completo, un item por página. */
    HERO,

    /** `VERTICAL_*`, `FORMAT`, `SEASON`: pósters verticales. */
    POSTER,

    /** `EPISODE`, `VIDEO`, `HORIZONTAL_*`, `NEWS`: tarjetas apaisadas 16:9. */
    LANDSCAPE,

    /** `SQUARE`, `VERTICAL_SECTION`: tarjetas cuadradas (pódcast, música). */
    SQUARE,

    /** `MOSAIC*`, `IMAGE`: mosaico a dos columnas con imagen grande. */
    MOSAIC,

    /** `CHANNELS`: tarjetas de canal con su logo y color. */
    CHANNEL,

    /** `TAGS`, `CATEGORY`, `GENRE`: lista de accesos con solo título. */
    CATEGORY,

    /** `TOP_10`: apaisadas con su posición en el ranking. */
    RANKED,

    /** `PROMOTION`, `OFFERS`: tarjeta promocional a ancho completo. */
    PROMOTION,

    /** `MESSAGE`, `ADV`: sin contenido que pintar. */
    NONE,
    ;

    /**
     * Proporción ancho/alto de la imagen de cada tarjeta. Es la que se le pide al
     * servidor de imágenes, así que tiene que ser exactamente la del hueco donde se
     * pinta: si no, el servidor recorta a una proporción y la tarjeta a otra, y se
     * pierde contenido por los lados.
     */
    val aspectRatio: Float
        get() = when (this) {
            HERO, LANDSCAPE, MOSAIC, RANKED, PROMOTION, CHANNEL, CATEGORY -> 16f / 9f
            POSTER -> 9f / 16f
            SQUARE -> 1f
            NONE -> 0f
        }

    /** En rejilla los destacados no tienen sentido: se degradan a apaisada. */
    val gridLayout: RowLayout
        get() = if (this == HERO) LANDSCAPE else this
}

/** Tamaño editorial de la fila (`rowSize`); decide cuánto ocupa cada tarjeta. */
enum class RowSize {
    S, M, L, XL;

    companion object {
        /** La API omite `rowSize` a menudo; su valor por defecto es `L`. */
        fun from(value: String?): RowSize = when (value?.uppercase()) {
            "S" -> S
            "M" -> M
            "XL" -> XL
            else -> L
        }
    }
}

/** Qué es un item del catálogo; sale del `type` del item y del `pageType` de su enlace. */
enum class ContentKind {
    FORMAT,
    SEASON,
    EPISODE,
    VIDEO,
    LIVE,
    CHANNEL,
    CATEGORY,
    GENRE,
    NEWS,
    FACE,
    RECORDING,
    PROMOTION,
    UNKNOWN,
    ;

    /** Abre el reproductor directamente (episodios, clips, grabaciones y directos). */
    val isPlayable: Boolean
        get() = this == EPISODE || this == VIDEO || this == LIVE || this == RECORDING

    /** Tiene ficha propia con temporadas y lista de episodios. */
    val isProgram: Boolean
        get() = this == FORMAT || this == SEASON

    companion object {
        fun fromPageType(value: String?): ContentKind = when (value?.uppercase()) {
            "FORMAT" -> FORMAT
            "SEASON" -> SEASON
            "EPISODE" -> EPISODE
            "VIDEO", "CLIP" -> VIDEO
            "LIVE", "LIVE_CHANNEL" -> LIVE
            "CHANNEL" -> CHANNEL
            // Colecciones («Navidad», «Alma») y la página de clips (`linkClips`): páginas
            // con filas, como una categoría. Sin esto, un enlace web a /coleccion/ no se resolvía
            // y una casilla que lleva a una colección no sabía adónde ir.
            "CATEGORY", "EDITORIALAGGREGATOR", "AGGREGATOR", "CLIPS" -> CATEGORY
            "GENRE", "KEYWORD" -> GENRE
            "NEWS" -> NEWS
            "FACE" -> FACE
            "RECORDING" -> RECORDING
            "PROMOTION", "OFFERS" -> PROMOTION
            else -> UNKNOWN
        }
    }
}

/** Visibilidad que declara la API: `FREE`, `REGISTERED` o de pago. */
enum class Visibility {
    FREE, REGISTERED, PREMIUM, UNKNOWN;

    companion object {
        fun from(value: String?): Visibility? = when (value?.uppercase()) {
            "FREE" -> FREE
            "REGISTERED", "LOGIN" -> REGISTERED
            "PREMIUM", "PAID", "PAY" -> PREMIUM
            "UNKNOWN" -> UNKNOWN
            else -> null
        }
    }
}

/**
 * Qué hace falta para ver un contenido, según `nationalFlowState` /
 * `internationalFlowState` de la ficha. Es la información fiable: `visibility`
 * de las filas dice `FREE` incluso en contenido que luego pide cuenta.
 */
enum class FlowState {
    /** Abierto sin nada. */
    FREE,

    /** Gratuito, pero hay que tener cuenta de atresplayer (`required_registered`). */
    REGISTER,

    /** Requiere suscripción de pago (`required_paid`). */
    PREMIUM,

    /** No disponible en el país. */
    GEO,

    UNKNOWN,
    ;

    companion object {
        fun from(value: String?): FlowState? = when (value?.uppercase()) {
            "FREE" -> FREE
            "REGISTER", "REGISTERED" -> REGISTER
            "PREMIUM", "PAID", "PAY" -> PREMIUM
            "FAIL", "GEOBLOCKED", "NOT_AVAILABLE" -> GEO
            "UNKNOWN" -> UNKNOWN
            else -> null
        }
    }
}

/**
 * Un item de fila o de ficha. Guarda las rutas de imagen que publica la API
 * (directorios a los que se añade el tamaño) y todo lo que la UI necesita para
 * pintar la tarjeta y para decidir el destino que abre.
 */
data class CatalogItem(
    /** Identificador del ítem dentro de su fila. Dos tarjetas pueden compartirlo? No:
     *  es único por ítem, y es lo que se usa como clave de lista. */
    val id: String,
    /**
     * Id del **recurso** al que apunta el ítem, sacado de su `link.href`.
     *
     * No siempre coincide con [id]: hay filas (las de mosaico) cuyos ítems son
     * tarjetas del mismo formato con imágenes distintas, y ahí `contentId` es el del
     * ítem mientras que el formato es el del `href`. Navegar y reproducir con el
     * `contentId` daba 404. La API es hipermedia: el `href` manda.
     */
    val resourceId: String = id,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val kind: ContentKind = ContentKind.UNKNOWN,
    /** `href` de la página de la API de este item; `null` en items sintéticos. */
    val pageHref: String? = null,
    /** Ruta web (`/{canal}/programas/…/`), sirve para compartir y para casar enlaces. */
    val webPath: String? = null,
    /** URL completa del vídeo bajo demanda, tal como la publica la ficha. */
    val playerHref: String? = null,
    val images: Map<ImageCrop, String> = emptyMap(),
    /** Formato al que pertenece (una serie, un programa). En un episodio, su serie. */
    val formatId: String? = null,
    val formatTitle: String? = null,
    val seasonTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val durationMs: Long? = null,
    val publicationDateMs: Long? = null,
    val ageRating: String? = null,
    val category: String? = null,
    val genre: String? = null,
    val channelId: String? = null,
    val channelTitle: String? = null,
    val channelLogoUrl: String? = null,
    val visibility: Visibility? = null,
    /** Lo que pide la plataforma para verlo, cuando la API lo declara. */
    val flowState: FlowState? = null,
    /** `drm` de la ficha: `true` significa que no hay fuente en claro. */
    val drm: Boolean? = null,
    /** `open` de la ficha: gratuito sin necesidad de cuenta. */
    val open: Boolean? = null,
    /** Rótulo editorial del item ("Estreno", "Preestreno…"). */
    val claim: String? = null,
    /** La API pide no destacar el rótulo en este ítem. */
    val hideClaim: Boolean = false,
    /** Título original, cuando la API lo publica (versión original de una serie o película). */
    val originalTitle: String? = null,
    /** Formato de un solo capítulo (una película): no tiene sentido elegir temporada. */
    val monoChapter: Boolean = false,
    /**
     * Título del episodio en emisión, cuando la API lo publica aparte. En la fila de
     * directos `title` viene concatenado ("El Hormiguero  - Pablo López") y esto es
     * solo la parte del episodio, así que permite separar programa y episodio.
     */
    val episodeTitle: String? = null,
    /** "T1 E8", ya montado por la API; evita recomponerlo a mano. */
    val seasonEpNumber: String? = null,
    /** Año de producción, cuando la API lo publica. */
    val productionYear: String? = null,
    /**
     * Progreso guardado que publica la API (0..1) en las filas de la cuenta, como
     * "Seguir viendo". Sin sesión no llega y se usa el historial local.
     */
    val progress: Float? = null,
    /** Contenido de audio (pódcast): sigue sonando al salir del reproductor. */
    val isAudio: Boolean = false,
    /** Vídeo vertical (formato corto). */
    val isVertical: Boolean = false,
    /** Paquete que lo desbloquea, si la API lo dice. */
    val packageId: String? = null,
    /**
     * Pegatina editorial: `ORIGINAL`, `EXCLUSIVE`, `NOVELTY`, `PREVIEW`. Es lo que
     * la app oficial enseña como "Original", "Exclusivo", "Novedad" o "Preestreno".
     */
    val tagType: String? = null,
    /**
     * El ítem pide no escribir su texto. Sólo cuenta si **la fila** también lo pide
     * (`useHideTextRow`), como hace la app oficial; por eso el parser publica aquí
     * el resultado de las dos condiciones.
     */
    val hideText: Boolean = false,
    /** Lo que publica el ítem, antes de combinarlo con lo que diga su fila. */
    val hideTextRow: Boolean = false,
    /** Pegatina de los últimos 7 días ("Emitido en TV"). */
    val sticker: String? = null,
    /** Presentación que la propia API declara para una colección (`ROW`, `GRID`). */
    val aggregatorType: String? = null,
    /** Día de un calendario de adviento (`numberDay`), si la tarjeta es una de sus casillas. */
    val calendarDay: Int? = null,
    /** Casilla de calendario aún cerrada (`isBlocked`): se ve, pero no se abre. */
    val locked: Boolean = false,
    val live: LiveInfo? = null,
) {
    /** Nombre del programa sin el episodio, cuando la API los separa. */
    val liveFormatTitle: String?
        get() = episodeTitle
            ?.takeIf { it.isNotBlank() && title.endsWith(" - $it") }
            ?.let { title.dropLast(" - $it".length).trim().ifBlank { title } }

    /** Requiere suscripción de pago. */
    val requiresSubscription: Boolean
        get() = flowState == FlowState.PREMIUM || visibility == Visibility.PREMIUM || open == false || drm == true

    /**
     * Gratuito, pero la API no sirve el manifiesto sin cuenta
     * (`required_registered`), y esta app no tiene inicio de sesión.
     */
    val requiresAccount: Boolean get() = !requiresSubscription && flowState == FlowState.REGISTER

    val imageUrl: String? get() = imageUrl(ImageCrop.HORIZONTAL, ImageSizes.LANDSCAPE)

    /**
     * Imagen de fondo de una cabecera de ficha, con la medida pedida. Se prefiere el
     * recorte con hueco a la izquierda, que es el que la API publica para eso: así el
     * título y la sinopsis no tapan la cara.
     */
    fun backdropUrl(size: String = ImageSizes.HERO): String? = listOf(
        ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN, ImageCrop.HORIZONTAL_CLEAN,
        ImageCrop.HORIZONTAL_CLEAN_ALTERNATE, ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE,
        ImageCrop.HORIZONTAL_HIGHLIGHTED, ImageCrop.HORIZONTAL,
        // Un formato que solo publique arte vertical sigue teniendo cabecera.
        ImageCrop.VERTICAL_CLEAN, ImageCrop.VERTICAL_CLEAN_ALTERNATE, ImageCrop.VERTICAL,
        ImageCrop.VERTICAL_HIGHLIGHTED, ImageCrop.SQUARE,
    ).firstNotNullOfOrNull { imageUrl(it, size) }
    val posterUrl: String? get() = imageUrl(ImageCrop.VERTICAL, ImageSizes.POSTER)

    /** Retrato para la fila de reparto, cuadrado y recortado por el servidor. */
    val characterUrl: String? get() = listOf(
        ImageCrop.CHARACTER, ImageCrop.SQUARE, ImageCrop.VERTICAL, ImageCrop.VERTICAL_CLEAN,
        ImageCrop.HORIZONTAL,
    ).firstNotNullOfOrNull { imageUrl(it, ImageSizes.CHARACTER) }
    val squareUrl: String? get() = imageUrl(ImageCrop.SQUARE, ImageSizes.SQUARE)

    /**
     * Identidad del contenido para el historial y la reproducción: el recurso al
     * que apunta el ítem. Así el mismo episodio visto desde dos filas distintas
     * comparte progreso.
     */
    val key: String get() = resourceId.ifBlank { id }

    /** Ruta del recorte pedido con el tamaño indicado, elevada a HTTPS. */
    fun imageUrl(crop: ImageCrop, size: String): String? = images[crop]?.let { base ->
        val full = if (base.endsWith('/')) base + "$size.jpg" else base
        full.takeIf { it.startsWith("https://") }
    }

    /** Recorte que corresponde a cada presentación, con sus respaldos. */
    /** Medida que se le pide al servidor para cada presentación. */
    fun imageSizeFor(layout: RowLayout, size: RowSize = RowSize.L): String? = when (layout) {
        RowLayout.HERO -> ImageSizes.HERO
        RowLayout.MOSAIC, RowLayout.PROMOTION -> ImageSizes.LANDSCAPE_LARGE
        RowLayout.LANDSCAPE, RowLayout.RANKED, RowLayout.CHANNEL, RowLayout.CATEGORY -> ImageSizes.LANDSCAPE
        RowLayout.POSTER -> when (size) {
            RowSize.S, RowSize.M -> ImageSizes.POSTER
            RowSize.L, RowSize.XL -> ImageSizes.POSTER_LARGE
        }
        RowLayout.SQUARE -> ImageSizes.SQUARE
        RowLayout.NONE -> null
    }

    /**
     * URL de la imagen de una tarjeta: el recorte que corresponde a su presentación
     * y, si el ítem no lo publica, otro recorte **con la misma medida**. Pedir
     * siempre la medida de la presentación hace que el servidor recorte desde la
     * imagen original a la proporción correcta, en vez de encadenar dos recortes.
     */
    fun imageFor(layout: RowLayout, size: RowSize = RowSize.L): String? {
        val requested = imageSizeFor(layout, size) ?: return null
        val crops = when (layout) {
            RowLayout.POSTER -> listOf(
                ImageCrop.VERTICAL, ImageCrop.VERTICAL_CLEAN, ImageCrop.VERTICAL_CLEAN_ALTERNATE,
                ImageCrop.HORIZONTAL, ImageCrop.HORIZONTAL_CLEAN, ImageCrop.SQUARE,
            )
            RowLayout.SQUARE -> listOf(ImageCrop.SQUARE, ImageCrop.HORIZONTAL, ImageCrop.VERTICAL)
            RowLayout.CHANNEL -> listOf(
                ImageCrop.HORIZONTAL, ImageCrop.HORIZONTAL_CLEAN, ImageCrop.HORIZONTAL_HIGHLIGHTED,
                ImageCrop.SQUARE,
            )
            RowLayout.HERO -> listOf(
                ImageCrop.HORIZONTAL_HIGHLIGHTED, ImageCrop.HORIZONTAL_CLEAN,
                ImageCrop.HORIZONTAL, ImageCrop.VERTICAL_HIGHLIGHTED, ImageCrop.VERTICAL,
            )
            else -> listOf(
                ImageCrop.HORIZONTAL, ImageCrop.HORIZONTAL_CLEAN, ImageCrop.HORIZONTAL_HIGHLIGHTED,
                ImageCrop.VERTICAL, ImageCrop.VERTICAL_CLEAN, ImageCrop.SQUARE, ImageCrop.CHARACTER,
            )
        }
        return crops.firstNotNullOfOrNull { imageUrl(it, requested) }
    }
}

/**
 * Lo que la API sabe de una emisión en directo: si está en el aire, cuándo
 * empieza y acaba, y de qué canal es.
 */
data class LiveInfo(
    val startsAtMillis: Long? = null,
    val endsAtMillis: Long? = null,
    val geoblocked: Boolean? = null,
    /** Grabación de los últimos 7 días (`U7D`), no una emisión en vivo. */
    val isRecording: Boolean = false,
    /** La emisión ya pasó y está disponible en los últimos 7 días. */
    val availableInU7d: Boolean = false,
    /** Título del programa siguiente, si la fila de directos lo publica. */
    val nextTitle: String? = null,
) {
    val durationMs: Long? get() = if (startsAtMillis != null && endsAtMillis != null) endsAtMillis - startsAtMillis else null

    fun isOnAirAt(nowMillis: Long): Boolean =
        startsAtMillis != null && endsAtMillis != null && nowMillis in startsAtMillis until endsAtMillis

    fun isUpcomingAt(nowMillis: Long): Boolean = startsAtMillis != null && startsAtMillis > nowMillis

    fun progressAt(nowMillis: Long): Float? {
        val start = startsAtMillis ?: return null
        val duration = durationMs ?: return null
        if (duration <= 0) return null
        return ((nowMillis - start).toFloat() / duration).coerceIn(0f, 1f)
    }
}

data class HomeFeed(
    val id: String?,
    val title: String,
    val rows: List<HomeRow>,
)

/**
 * Órdenes de una categoría, los mismos que el botón «Filtrar» de la app oficial,
 * con el valor de `sortType` que entiende la API. Recomendados no es un orden sino
 * otra lista (`hrefRecommended`), personalizada: sólo se ofrece con sesión.
 */
enum class SortOrder(val query: String) {
    /** Lista propia (`hrefRecommended`), no un `sortType`; personalizada, pide sesión. */
    RECOMMENDED("RECOMMENDED"),
    POPULAR("THE_MOST"),
    LATEST("THE_LAST"),
    AZ("AZ"),
    ZA("ZA"),
    ;

    companion object {
        fun fromQuery(query: String?): SortOrder? = entries.firstOrNull { it.query.equals(query, ignoreCase = true) }
    }
}

data class HomeRow(
    /** Posición estable dentro de la portada; los títulos pueden repetirse. */
    val id: Int,
    val title: String,
    val type: String,
    val layout: RowLayout,
    val size: RowSize = RowSize.L,
    val contentUrl: String? = null,
    val hideTitle: Boolean = false,
    /** Rótulo pequeño sobre el título ("Series", "Cine"…). */
    val subtitle: String? = null,
    /**
     * Fila con todo el catálogo de una categoría (`sectionCategory`): la API la ordena
     * con `sortType`, y la app oficial ofrece ese orden con su botón «Filtrar».
     */
    val sortable: Boolean = false,
    /** Orden con el que la publica la API (`defaultSortType`), si lo dice. */
    val defaultSort: SortOrder? = null,
    /** Lista «Recomendados» de la categoría (`hrefRecommended`); vacía sin sesión. */
    val recommendedUrl: String? = null,
) {
    /** La misma fila en otro orden; `null` si no se puede ordenar. */
    fun sortedUrl(order: SortOrder): String? {
        if (order == SortOrder.RECOMMENDED) return recommendedUrl?.takeIf { sortable }
        val url = contentUrl?.takeIf { sortable } ?: return null
        return if (Regex("[?&]sortType=").containsMatchIn(url)) {
            url.replace(Regex("sortType=[^&]*"), "sortType=${order.query}")
        } else {
            url + (if ('?' in url) "&" else "?") + "sortType=${order.query}"
        }
    }

    /** Se puede pintar: tiene una fuente remota admitida. */
    val isRenderable: Boolean get() = contentUrl != null

    /** Fila de reparto: los personajes y sus intérpretes. */
    val isCast: Boolean get() = type.uppercase() == "FACES"

    /** Fila de directos o de parrilla: su contenido caduca en minutos. */
    val isLive: Boolean
        get() = type.uppercase() in LIVE_TYPES

    /**
     * Fila que es sólo una lista de contenidos, sin nada que caduque ni que dependa
     * de la cuenta. Es la única que tiene sentido reordenar en rejilla cuando una
     * página trae una sola: una categoría, un género o una lista de la búsqueda.
     */
    val isFlatCandidate: Boolean
        get() = type.uppercase() in CONTENT_TYPES

    private companion object {
        val LIVE_TYPES = setOf("LIVE", "LIVE_CHANNEL", "PROGRAMMING", "U7D", "VERTICAL_U7D", "WATCHING")

        val CONTENT_TYPES = setOf(
            "EPISODE", "VIDEO", "FORMAT", "FACES", "SQUARE", "MOSAIC", "MOSAIC_INFO", "VERTICAL_MOSAIC",
            "IMAGE", "IMAGE_CLEAR", "VERTICAL_IMAGE", "VERTICAL_INFO", "TOP_10", "VERTICALS",
            "VERTICAL_FORMAT", "VERTICAL_FORMAT_EDITORIALAGGREGATOR", "VERTICAL_SECTION", "HORIZONTAL_SECTION",
            "PREMIERE", "NEW_PREMIERE", "VERTICAL_PREMIERE", "EDITORIALAGGREGATOR",
            "EDITORIALAGGREGATOR_VERTICAL", "EPISODES_AND_CLIPS", "EPISODES_AND_CLIPS_AND_IMAGE",
            "EPISODES_AND_CLIPS_FORMAT", "RECORDING", "RECORDED", "VERTICAL_VIDEO",
            "HORIZONTAL_MIXED", "HORIZONTAL_INFO", "VERTICAL_INFO",
        )
    }
}

data class CatalogModule(
    val title: String,
    val items: List<CatalogItem>,
    /** Páginas que declara la fila (`pageInfo`); 0 si la API no las publica. */
    val totalPages: Int = 0,
)

data class CatalogPage(
    val items: List<CatalogItem>,
    val page: Int,
    val totalPages: Int,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class CatalogLoad<T>(val value: T, val isStale: Boolean)

/** Temporada tal como la publica la ficha de un formato. */
data class FormatSeason(
    val id: String,
    val title: String,
    val number: Int?,
    val href: String,
)

/**
 * La serie de un capítulo, para poder subir a ella desde su ficha.
 *
 * El capítulo publica el formato al que pertenece (`linkFormat`, o el `format` de su
 * página), así que se puede ofrecer el salto sin volver atrás. Entrar por un enlace
 * directo a un capítulo dejaba al usuario encerrado: no había forma de llegar a la
 * serie.
 */
fun CatalogItem.programEntry(): CatalogItem? = formatId
    ?.takeIf { it.isNotBlank() }
    ?.let { id ->
        CatalogItem(
            id = id,
            resourceId = id,
            title = formatTitle.orEmpty(),
            kind = ContentKind.FORMAT,
        )
    }

/**
 * Ficha de un formato (serie, programa, pódcast): lo que la app oficial llama
 * "detalle de formato".
 */
data class FormatDetail(
    val id: String,
    val title: String,
    /** Puede contener HTML; la UI lo limpia. */
    val description: String? = null,
    val images: Map<ImageCrop, String> = emptyMap(),
    val seasons: List<FormatSeason> = emptyList(),
    val ageRating: String? = null,
    val category: String? = null,
    val genre: String? = null,
    val channelTitle: String? = null,
    val channelLogoUrl: String? = null,
    val productionYear: String? = null,
    val claim: String? = null,
    /** Título original, si la API lo publica. */
    val originalTitle: String? = null,
    /** Un solo capítulo (una película): no se ofrece elegir temporada. */
    val monoChapter: Boolean = false,
    val webPath: String? = null,
    val playerHref: String? = null,
    /** `continueWatching` de la ficha: el formato que se está viendo, si lo hay. */
    val continueWatchingUrl: String? = null,
    /**
     * Categorías y géneros de la ficha, cada uno con su enlace: son las etiquetas
     * clicables de la pestaña de detalles.
     */
    val tags: List<ExploreEntry> = emptyList(),
    /** Tráiler (`linkTrailer`): la app oficial lo ofrece como botón en la cabecera. */
    val trailer: CatalogItem? = null,
    /** Primeros minutos (`linkFirstMinutes`): un avance gratuito de un formato de pago. */
    val firstMinutes: CatalogItem? = null,
    /** Versiones disponibles (`languages`): `VE`, `VO`, `SUBTITLES`… */
    val languages: List<String> = emptyList(),
    /** Descriptores de contenido junto a la edad (`codConduct`): «Violencia», «Lenguaje»… */
    val contentWarnings: List<String> = emptyList(),
) {
    val imageUrl: String? get() = imageUrl(ImageCrop.HORIZONTAL, ImageSizes.HERO)
    val posterUrl: String? get() = imageUrl(ImageCrop.VERTICAL, ImageSizes.POSTER_LARGE)

    private fun imageUrl(crop: ImageCrop, size: String): String? = images[crop]?.let {
        if (it.endsWith('/')) it + "$size.jpg" else it
    }

    /** Fondo de la cabecera, con el recorte que deja hueco al texto si existe. */
    fun backdropUrl(size: String = ImageSizes.HERO): String? = listOf(
        ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN, ImageCrop.HORIZONTAL_CLEAN,
        ImageCrop.HORIZONTAL_CLEAN_ALTERNATE, ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE,
        ImageCrop.HORIZONTAL_HIGHLIGHTED, ImageCrop.HORIZONTAL,
        ImageCrop.VERTICAL_CLEAN, ImageCrop.VERTICAL_CLEAN_ALTERNATE, ImageCrop.VERTICAL,
        ImageCrop.VERTICAL_HIGHLIGHTED, ImageCrop.SQUARE,
    ).firstNotNullOfOrNull { imageUrl(it, size) }
}

/** Ficha de un vídeo, clip o grabación. */
data class VideoDetail(
    val item: CatalogItem,
    val description: String?,
    val genres: List<String>,
    val durationMs: Long?,
    val ageRating: String?,
    val productionYear: String?,
    val webPath: String?,
)

data class SearchResults(
    val formats: List<CatalogItem>,
    val episodes: List<CatalogItem>,
    val videos: List<CatalogItem>,
    val faces: List<CatalogItem>,
) {
    val isEmpty: Boolean get() = formats.isEmpty() && episodes.isEmpty() && videos.isEmpty() && faces.isEmpty()
}

/** Pestaña del buscador (`client/v1/page/search`): un `entityType` con su rótulo. */
data class SearchEntity(
    val title: String,
    val contentUrl: String,
    val entityType: String,
)

/** Acceso del menú de Explorar: un canal, una categoría o los últimos 7 días. */
data class ExploreEntry(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val contentUrl: String,
    val kind: ContentKind,
    val color: String? = null,
)

/** Qué es cada bloque del menú de Explorar; decide cómo se pinta. */
enum class ExploreSectionKind {
    /** Canales de la plataforma: tarjeta con su color y su logo. */
    CHANNELS,

    /** Categorías del catálogo (Series, Cine, Noticias…): accesos sin imagen. */
    CATEGORIES,

    /** Últimos 7 días por canal: muchos accesos cortos. */
    U7D,
}

data class ExploreSection(
    val kind: ExploreSectionKind,
    val title: String,
    val entries: List<ExploreEntry>,
)

/** Canal con su imagen de marca, del servicio de propiedades. */
data class Channel(
    val id: String,
    val title: String,
    val color: String?,
    val logoUrl: String?,
    val whiteLogoUrl: String?,
    val liveBackgroundUrl: String?,
    val webPath: String?,
)

/** Un programa de la parrilla con su franja horaria. */
data class ProgrammingEntry(
    val item: CatalogItem,
    val startsAtMillis: Long,
    val endsAtMillis: Long,
)

/**
 * Nombre del canal de un directo. La fila de directos no lo publica, solo el id
 * (`mainChannel`): sale de las propiedades de canales y, sin ellas, del programa.
 */
fun CatalogItem.channelName(channel: Channel?): String = channelTitle ?: channel?.title ?: liveFormatTitle ?: title
