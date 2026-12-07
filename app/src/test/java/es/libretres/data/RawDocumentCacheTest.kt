package es.libretres.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RawDocumentCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun cache() = RawDocumentCache(File(folder.root, "catalog"))

    @Test
    fun `escribe y lee un documento con su etag`() {
        val cache = cache()
        cache.write("https://api.atresplayer.com/client/v1/page/channel/x", """{"a":1}""", 1_000L, "W/\"v1\"")

        val read = cache.read("https://api.atresplayer.com/client/v1/page/channel/x")
        assertEquals("""{"a":1}""", read?.raw)
        assertEquals("W/\"v1\"", read?.etag)
        assertEquals(1_000L, read?.savedAtMillis)
    }

    @Test
    fun `una clave distinta no se mezcla`() {
        val cache = cache()
        cache.write("a", "uno", 1L)
        cache.write("b", "dos", 2L)
        assertEquals("uno", cache.read("a")?.raw)
        assertEquals("dos", cache.read("b")?.raw)
    }

    @Test
    fun `sobrescribir el etag lo borra cuando no hay`() {
        val cache = cache()
        cache.write("a", "uno", 1L, "etag")
        cache.write("a", "dos", 2L, null)
        assertNull(cache.read("a")?.etag)
    }

    @Test
    fun `touch renueva la fecha sin tocar el contenido`() {
        val cache = cache()
        cache.write("a", "uno", 1L)
        cache.touch("a", 5_000L)
        assertEquals(5_000L, cache.read("a")?.savedAtMillis)
        assertEquals("uno", cache.read("a")?.raw)
    }

    @Test
    fun `leer una clave inexistente devuelve null`() {
        assertNull(cache().read("no-existe"))
    }

    @Test
    fun `un documento corrupto no lanza`() {
        val directory = File(folder.root, "catalog")
        directory.mkdirs()
        // Nombre con la pista de la clave y contenido basura.
        directory.resolve("basura.json").writeText("no es json")
        assertNull(cache().read("basura"))
    }

    @Test
    fun `size y clear miden y vacian la carpeta`() {
        val cache = cache()
        cache.write("a", "0123456789", 1L)
        assertEquals(true, cache.sizeBytes() > 0)
        cache.clear()
        assertEquals(0L, cache.sizeBytes())
        assertNull(cache.read("a"))
    }
}
