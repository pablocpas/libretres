package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.testing.FakeCatalogRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkResolverTest {
    private val repository = FakeCatalogRepository()
    private val resolver = DeepLinkResolver(repository)

    @Test
    fun `resuelve un enlace web de formato`() = runTest {
        repository.resolvedLinks = mapOf(
            "/canal1/programas/el-hormiguero/" to ResolvedLink(
                href = "https://api.atresplayer.com/client/v1/page/format/fmt-1",
                pageType = "FORMAT",
            ),
        )

        val item = resolver.resolve("https://www.atresplayer.com/canal1/programas/el-hormiguero/")

        assertEquals("fmt-1", item?.id)
        assertEquals(ContentKind.FORMAT, item?.kind)
        assertEquals("https://api.atresplayer.com/client/v1/page/format/fmt-1", item?.pageHref)
        assertEquals("/canal1/programas/el-hormiguero/", item?.webPath)
    }

    @Test
    fun `resuelve un enlace con esquema propio de la app`() = runTest {
        repository.resolvedLinks = mapOf(
            "/directos/canal1/" to ResolvedLink(
                href = "https://api.atresplayer.com/client/v1/page/live/canal1",
                pageType = "LIVE",
            ),
        )

        val item = resolver.resolve("atresplayer://www.atresplayer.com/directos/canal1/")

        assertEquals("canal1", item?.id)
        assertEquals(ContentKind.LIVE, item?.kind)
    }

    @Test
    fun `un host ajeno o una ruta sin resolver devuelven null`() = runTest {
        assertNull(resolver.resolve("https://example.com/video/123"))
        assertNull(resolver.resolve("https://www.atresplayer.com/no-existe/"))
    }

    @Test
    fun `un pageType desconocido devuelve null`() = runTest {
        repository.resolvedLinks = mapOf(
            "/raro/" to ResolvedLink(
                href = "https://api.atresplayer.com/client/v1/page/other/1",
                pageType = "MYSTERY",
            ),
        )

        assertNull(resolver.resolve("https://www.atresplayer.com/raro/"))
    }
}
