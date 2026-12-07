package es.libretres.data

import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.DeepLink
import es.libretres.domain.parseDeepLink

/**
 * Convierte un enlace de atresplayer en el item al que apunta. La propia API
 * resuelve la ruta web (`client/v1/url?href=`), así que la app no duplica las
 * reglas de la web: solo pide el recurso y decide qué pantalla lo abre.
 */
class DeepLinkResolver(
    private val catalog: CatalogRepository,
) {
    suspend fun resolve(url: String): CatalogItem? {
        val link = parseDeepLink(url) ?: return null
        val path = when (link) {
            is DeepLink.WebPath -> link.path
            is DeepLink.AppScheme -> link.path
        }
        val resolved = catalog.resolveWebPath(path) ?: return null
        val id = lastSegment(resolved.href)?.takeIf { it.isNotBlank() } ?: return null
        val kind = ContentKind.fromPageType(resolved.pageType)
        if (kind == ContentKind.UNKNOWN) return null
        return CatalogItem(
            id = id,
            title = "",
            kind = kind,
            pageHref = resolved.href,
            webPath = path,
        )
    }
}
