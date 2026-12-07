package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkTest {
    @Test
    fun `acepta las rutas web de atresplayer`() {
        assertEquals(
            DeepLink.WebPath("/canal1/programas/el-hormiguero/"),
            parseDeepLink("https://www.atresplayer.com/canal1/programas/el-hormiguero/"),
        )
        assertEquals(
            DeepLink.WebPath("/directos/canal1/"),
            parseDeepLink("https://www.atresplayer.com/directos/canal1/"),
        )
        assertEquals(
            DeepLink.WebPath("/canal1/programas/el-hormiguero/temporada-16/julio-iglesias-jr_x/"),
            parseDeepLink("https://atresplayer.com/canal1/programas/el-hormiguero/temporada-16/julio-iglesias-jr_x/"),
        )
    }

    @Test
    fun `acepta el esquema propio de la app`() {
        assertEquals(
            DeepLink.AppScheme("/canal1/programas/el-hormiguero/"),
            parseDeepLink("atresplayer://www.atresplayer.com/canal1/programas/el-hormiguero/"),
        )
    }

    @Test
    fun `descodifica content uri una sola vez`() {
        val url = "https://www.atresplayer.com/content?uri=https%3A%2F%2Fwww.atresplayer.com%2Fdirectos%2Flasexta%2F"
        assertEquals(DeepLink.WebPath("/directos/lasexta/"), parseDeepLink(url))
    }

    @Test
    fun `la raiz es la portada`() {
        assertEquals(DeepLink.WebPath("/"), parseDeepLink("https://www.atresplayer.com/"))
        assertEquals(DeepLink.WebPath("/"), parseDeepLink("https://www.atresplayer.com"))
    }

    @Test
    fun `rechaza dominios ajenos y esquemas desconocidos`() {
        assertNull(parseDeepLink("https://example.com/canal1/"))
        assertNull(parseDeepLink("https://atresplayer.com.evil.example/canal1/"))
        assertNull(parseDeepLink("mailto:alguien@atresplayer.com"))
        assertNull(parseDeepLink("no-es-una-url"))
    }

    @Test
    fun `acepta los hosts de campana`() {
        assertEquals(
            DeepLink.WebPath("/canal1/"),
            parseDeepLink("https://click.mail.atresplayer.com/canal1/"),
        )
    }
}
