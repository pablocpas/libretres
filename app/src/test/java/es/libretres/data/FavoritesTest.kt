package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import es.libretres.testing.sampleItem
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesTest {
    private val file = Files.createTempDirectory("libretres-favorites").resolve("favorites.json").toFile()
    private var now = 1_000_000L
    private val favorites = Favorites(file, nowMillis = { now }, ioDispatcher = Dispatchers.Unconfined)

    @Test
    fun `alternar añade lo último primero y quita con la segunda pulsación`() {
        assertTrue(favorites.toggle(item("v1")))
        now += 10
        assertTrue(favorites.toggle(item("f1", ContentKind.FORMAT)))
        assertEquals(listOf("f1", "v1"), favorites.items.value.map { it.id })

        assertFalse(favorites.toggle(item("v1")))
        assertFalse(favorites.contains("v1"))
        assertEquals(listOf("f1"), favorites.items.value.map { it.id })
    }

    @Test
    fun `deshacer devuelve el título a su sitio`() {
        favorites.toggle(item("v1"))
        now += 10
        favorites.toggle(item("v2"))
        now += 10
        favorites.toggle(item("v3"))

        val removed = favorites.remove("v2")!!
        assertEquals(listOf("v3", "v1"), favorites.items.value.map { it.id })
        favorites.restore(removed)
        assertEquals(listOf("v3", "v2", "v1"), favorites.items.value.map { it.id })
    }

    @Test
    fun `directos, canales y grabaciones no se guardan`() {
        listOf(ContentKind.LIVE, ContentKind.CHANNEL, ContentKind.RECORDING).forEach { kind ->
            val item = item("x-$kind", kind)
            assertFalse(Favorites.canAdd(item))
            assertFalse(favorites.toggle(item))
        }
        assertTrue(favorites.items.value.isEmpty())
    }

    @Test
    fun `la identidad es el recurso, como en el historial`() {
        val card = item("tarjeta").copy(resourceId = "recurso")
        favorites.toggle(card)
        assertTrue(favorites.contains("recurso"))
        assertFalse("otra tarjeta del mismo recurso lo quita", favorites.toggle(item("otra").copy(resourceId = "recurso")))
        assertTrue(favorites.items.value.isEmpty())
    }

    @Test
    fun `la lista, su orden y los recortes sobreviven a un reinicio`() {
        val format = item("f1", ContentKind.FORMAT).copy(
            pageHref = "https://api.atresplayer.com/client/v1/page/format/f1",
            images = mapOf(
                ImageCrop.HORIZONTAL to "https://imagenes.atresplayer.com/atp/h/",
                ImageCrop.VERTICAL to "https://imagenes.atresplayer.com/atp/v/",
                ImageCrop.HORIZONTAL_CLEAN to "https://imagenes.atresplayer.com/atp/c/",
            ),
            monoChapter = true,
        )
        favorites.toggle(item("v1"))
        now += 10
        favorites.toggle(format)

        val reloaded = Favorites(file, nowMillis = { now }, ioDispatcher = Dispatchers.Unconfined)
        assertEquals(listOf("f1", "v1"), reloaded.items.value.map { it.id })
        val restored = reloaded.items.value.first()
        assertEquals(format.images, restored.images)
        assertEquals(format.pageHref, restored.pageHref)
        assertTrue(restored.monoChapter)
        assertEquals(ContentKind.FORMAT, restored.kind)
    }

    private fun item(id: String, kind: ContentKind = ContentKind.VIDEO) = sampleItem(id = id, title = "Título $id", kind = kind)
}
