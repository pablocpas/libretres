package es.libretres.domain

import java.net.URI

/**
 * Única definición de qué hosts remotos acepta la app. La usan el cliente HTTPS,
 * el parser (imágenes) y el resolver de reproducción.
 *
 * atresplayer sirve el catálogo, las imágenes y las propiedades desde
 * `atresplayer.com`, y los manifiestos de vídeo (VOD y directos) y estáticos
 * desde sus dominios CDN asociados.
 */
class AtresplayerHostPolicy(
    private val rootDomains: Set<String> = DEFAULT_ROOTS,
) {
    fun requireAllowed(uri: URI) {
        val host = uri.host?.lowercase()
        require(uri.scheme.equals("https", ignoreCase = true)) { "Solo se permite HTTPS" }
        require(uri.rawUserInfo == null) { "La URL no puede contener credenciales" }
        require(uri.port == -1 || uri.port == 443) { "Puerto no permitido" }
        require(rootDomains.any { host == it || host?.endsWith(".$it") == true }) {
            "Host no permitido"
        }
    }

    fun isAllowed(value: String): Boolean = runCatching {
        requireAllowed(URI(value))
        true
    }.getOrDefault(false)

    /**
     * Devuelve la URL lista para usarse o `null` si no es admisible. Algunas
     * rutas llegan en `http://`; se elevan a HTTPS antes de validar porque los
     * hosts del servicio lo sirven.
     */
    fun sanitize(value: String): String? {
        val upgraded = value.trim().replaceFirst(HTTP_SCHEME, "https://")
        return upgraded.takeIf(::isAllowed)
    }

    private companion object {
        val HTTP_SCHEME = Regex("^http://", RegexOption.IGNORE_CASE)
        val DEFAULT_ROOTS = setOf("atresplayer.com", "atresmedia.com", "antena3.com")
    }
}
