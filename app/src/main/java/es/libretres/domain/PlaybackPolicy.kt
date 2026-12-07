package es.libretres.domain

/** Por qué no se puede reproducir un contenido. */
enum class BlockReason {
    GEO_RESTRICTED,
    LOGIN_REQUIRED,
    SUBSCRIPTION_REQUIRED,
    DRM_PROTECTED,
    NO_SOURCE,
    NOT_STARTED_YET,
}

/** Una fuente de vídeo tal como la publica el servidor de reproducción. */
data class PlaybackSource(
    val type: String,
    val src: String,
    /** URL de licencia si la fuente va protegida; `null` cuando se sirve en claro. */
    val drmWidevine: String? = null,
)

/** Lo que hay que entregar al reproductor. */
sealed interface PlaybackDecision {
    data class Ready(
        val uri: String,
        val mimeType: String,
        val title: String,
        /** Clave del item en "Seguir viendo"; `null` en directos y grabaciones. */
        val historyKey: String? = null,
        val isLive: Boolean = false,
        /** Pódcast: sigue sonando al salir del reproductor. */
        val isAudio: Boolean = false,
        /** Vídeo vertical: la ventana flotante también lo es. */
        val isVertical: Boolean = false,
        /** Directos: URL para empezar desde el principio del programa. */
        val startOverUri: String? = null,
        /** Emisión cuyo "siguiente" hay que buscar para encadenar, si procede. */
        val nextEpisodeOf: String? = null,
    ) : PlaybackDecision

    data class Blocked(val reason: BlockReason) : PlaybackDecision
}

/**
 * Elige, entre las fuentes que devuelve la API, la que el cliente libre puede
 * reproducir: la primera **sin DRM**, prefiriendo HLS sobre DASH y descartando
 * las variantes con anuncios insertados (`+ssai`), que además de publicidad
 * rompen el salto dentro de la ventana DVR.
 *
 * Si todas traen Widevine, el contenido no es reproducible aquí.
 */
object PlaybackSourcePolicy {
    /** Lo que publica la API para HLS. */
    private const val API_HLS = "application/vnd.apple.mpegurl"
    private const val API_DASH = "application/dash+xml"

    /**
     * MIME que **sí** entiende Media3. La API publica `application/vnd.apple.mpegurl`,
     * que Media3 no reconoce: `Util.inferContentTypeForUriAndMimeType` sólo mapea
     * `application/x-mpegURL` a HLS y `application/dash+xml` a DASH, y cualquier
     * otro valor cae en `CONTENT_TYPE_OTHER`, es decir, se intenta reproducir el
     * manifiesto como si fuera un archivo progresivo y falla. Por eso hay que
     * traducir el tipo antes de entregárselo.
     *
     * `null` significa "que Media3 lo deduzca de la extensión de la URL".
     */
    fun media3MimeType(apiType: String): String? = when (apiType.lowercase()) {
        API_HLS, "application/x-mpegurl", "application/hls+legacy",
        "application/hls+legacyv3", "application/hls+ssai" -> MEDIA3_HLS
        API_DASH, "application/dashvo+xml", "application/dash+ssai" -> MEDIA3_DASH
        else -> null
    }

    const val MEDIA3_HLS = "application/x-mpegURL"
    const val MEDIA3_DASH = "application/dash+xml"

    /** Prioridad de cada tipo: menor es mejor. */
    private fun rank(type: String): Int = when (type.lowercase()) {
        API_HLS -> 0
        API_DASH -> 1
        "application/hls+legacy" -> 2
        "application/dashvo+xml" -> 3
        "application/hls+legacyv3" -> 4
        "application/hls+ssai" -> 5
        "application/dash+ssai" -> 6
        else -> 7
    }

    fun choose(sources: List<PlaybackSource>): PlaybackSource? = sources
        .asSequence()
        .filter { it.drmWidevine == null && it.src.isNotBlank() }
        .filter { !isAdInserted(it.type) }
        .minByOrNull { rank(it.type) }

    /** Fuente protegida, si es la única que queda: sirve para explicar el bloqueo. */
    fun hasOnlyProtected(sources: List<PlaybackSource>): Boolean =
        sources.isNotEmpty() && sources.none { it.drmWidevine == null && it.src.isNotBlank() && !isAdInserted(it.type) }

    /**
     * Las variantes con anuncios insertados en servidor llevan publicidad en el
     * propio manifiesto. El cliente libre reproduce las señales limpias.
     */
    private fun isAdInserted(type: String): Boolean = type.lowercase().let {
        it == "application/hls+ssai" || it == "application/dash+ssai"
    }
}
