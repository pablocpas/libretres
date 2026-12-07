package es.libretres.data

import es.libretres.testing.FakeCatalogRepository
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * La URL del reproductor tiene que salir igual que la de la app oficial 5.32.2. Las
 * propiedades son las que servía atresplayer el 07-12-2026.
 */
class OfficialPlayerQueryTest {
    private val href = "https://api.atresplayer.com/player/v1/episode/abc"

    private fun catalog(properties: Map<String, String>) = object : CatalogRepository by FakeCatalogRepository() {
        override suspend fun loadProperty(key: String): String = properties[key] ?: throw IOException("sin $key")
    }

    private val live = mapOf(
        "drm.android" to """{"tv":false,"mobile":false}""",
        "uspDisable" to """{"androidMobile":{"versionApp":["5.10.0"]},"iOS":false,"tvOS":false}""",
        "dynamicPatternDevices.androidPhone" to "mobile",
        "dynamicPatternDevices.androidTablet" to "mobile",
        "dynamicPatternDevices.androidTv" to "smarttv",
    )

    @Test
    fun `un movil pide como la app oficial`() = runTest {
        val url = OfficialPlayerQuery(catalog(live), DeviceProfile(isTv = false)).appendTo(href)
        assertEquals("$href?NODRM=true&usp=true&device=mobile", url)
    }

    @Test
    fun `una tele dice smarttv`() = runTest {
        val url = OfficialPlayerQuery(catalog(live), DeviceProfile(isTv = true)).appendTo(href)
        assertEquals("$href?NODRM=true&usp=true&device=smarttv", url)
    }

    @Test
    fun `con DRM activo no se pide NODRM, salvo en un modelo excluido`() = runTest {
        val drm = live + mapOf(
            "drm.android" to """{"tv":true,"mobile":true}""",
            "drm.excludedDRMAndroidDevices.model" to """["SM-A202F"]""",
        )
        assertEquals(
            "$href?usp=true&device=mobile",
            OfficialPlayerQuery(catalog(drm), DeviceProfile(isTv = false, model = "Pixel 8")).appendTo(href),
        )
        assertEquals(
            "$href?NODRM=true&usp=true&device=mobile",
            OfficialPlayerQuery(catalog(drm), DeviceProfile(isTv = false, model = "sm-a202f")).appendTo(href),
        )
    }

    @Test
    fun `una version listada en uspDisable pide usp=false`() = runTest {
        val url = OfficialPlayerQuery(catalog(live), DeviceProfile(isTv = false), version = "5.10.0").appendTo(href)
        assertEquals("$href?NODRM=true&usp=false&device=mobile", url)
    }

    @Test
    fun `sin propiedades hace lo que la oficial ante el fallo`() = runTest {
        val url = OfficialPlayerQuery(catalog(emptyMap()), DeviceProfile(isTv = false)).appendTo(href)
        assertEquals("$href?NODRM=true&usp=true&device=", url)
    }
}
