package es.libretres.domain

/**
 * Puntos de entrada de la API de atresplayer. Todo lo demás es hipermedia: los
 * `link.href` que devuelven estas respuestas se siguen tal cual, sin componer
 * rutas a mano (ver docs/api-contracts.md).
 */
object AtresplayerUrls {
    const val API = "https://api.atresplayer.com/"

    /** Canal raíz "atresplayer": su página es la portada general. */
    const val HOME_CHANNEL_ID = "5a6b32667ed1a834493ec03b"
    const val HOME = "${API}client/v1/page/channel/$HOME_CHANNEL_ID"

    const val SEARCH_PAGE = "${API}client/v1/page/search"
    const val LIVE_PAGE = "${API}client/v1/page/live"
    const val PROGRAMMING_PAGE = "${API}client/v1/page/programming"

    const val CHANNELS = "${API}client/v1/info/channels"
    const val CATEGORIES = "${API}client/v1/info/categories/$HOME_CHANNEL_ID"
    const val U7D = "${API}client/v1/info/u7d"

    /** Resolver de URLs de la web (`/{canal}/programas/…/`) a su `href` de API. */
    const val URL_RESOLVER = "${API}client/v1/url"

    /** Logos, colores y nombres de los canales; servicio de propiedades remoto. */
    const val CHANNEL_PROPERTIES = "https://properties.atresplayer.com/properties/v1/find/properties?key=channels"

    /** Una propiedad remota, por su clave (`drm.android`, `uspDisable`…). */
    fun property(key: String): String = "https://properties.atresplayer.com/properties/v1/find/properties?key=$key"

    /** Búsqueda dentro de las filas: `row/search?entityType=…`. */
    fun searchRow(entityType: String): String = "${API}client/v1/row/search?entityType=$entityType"

    /**
     * Fila con el contenido propio de un formato, para pedir sus capítulos.
     *
     * No vale buscar la fila por su tipo: las películas publican filas `EPISODE` de
     * **otros** formatos ("Contenido Relacionado") y filas `VIDEO` con
     * `entityType=ATPVideo` que son **Clips**, no la película. Lo único que
     * identifica la fila propia de capítulos es `entityType=ATPEpisode` junto con
     * `formatId`. Si la ficha no la publica, se pide la búsqueda.
     */
    fun formatContentUrl(
        formatId: String,
        seasonId: String? = null,
        rows: List<HomeRow> = emptyList(),
    ): String {
        val own = rows.mapNotNull { it.contentUrl }
            .firstOrNull { it.contains("formatId=$formatId") && it.contains("entityType=ATPEpisode") }
        return own ?: buildString {
            append(API).append("client/v1/row/search?entityType=ATPEpisode&formatId=").append(formatId)
            if (!seasonId.isNullOrBlank()) append("&seasonId=").append(seasonId)
        }
    }
}
