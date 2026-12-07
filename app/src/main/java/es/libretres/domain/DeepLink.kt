package es.libretres.domain

import java.net.URI
import java.net.URLDecoder

/** Destino que codifica un enlace de atresplayer. */
sealed interface DeepLink {
    /** Ruta web que la API sabe resolver (`client/v1/url?href=`). */
    data class WebPath(val path: String) : DeepLink

    /** Ejecuciones con el esquema propio: `atresplayer://www.atresplayer.com/…`. */
    data class AppScheme(val path: String) : DeepLink
}

/** Dominios que la app reconoce como propios de atresplayer.com. */
private val DOMAINS = setOf(
    "atresplayer.com",
    "www.atresplayer.com",
    "click.mail.atresplayer.com",
    "cloud.mail.atresplayer.com",
    "image.mail.atresplayer.com",
    "view.mail.atresplayer.com",
)

/**
 * Función pura sobre la URL, sin red. Acepta las URLs web de atresplayer.com y
 * las del esquema propio de la app (`atresplayer://`), que comparten estructura
 * de rutas: `/{canal}/programas/…/`, `/directos/{canal}/`, `/…/temporada-2/…`.
 *
 * El manifiesto oficial declara `www.atresplayer.com` como dominio; el resto son
 * hosts de campañas que redirigen a la misma ruta web.
 */
fun parseDeepLink(raw: String): DeepLink? {
    val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val isSelfScheme = scheme == "atresplayer"
    if (!isSelfScheme && scheme != "https" && scheme != "http") return null
    if (host !in DOMAINS) return null

    val path = uri.path.orEmpty().ifBlank { "/" }
    // `content?uri=…` de los correos de campaña: se decodifica una sola vez.
    if (path == "/content" || path.endsWith("/content")) {
        val inner = uri.rawQuery?.split('&')
            ?.firstOrNull { it.startsWith("uri=") }
            ?.removePrefix("uri=")
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?: return null
        return parseDeepLink(inner)
    }

    val normalized = if (path.startsWith("/")) path else "/$path"
    return if (isSelfScheme) DeepLink.AppScheme(normalized) else DeepLink.WebPath(normalized)
}
