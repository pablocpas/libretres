package es.libretres.data

import es.libretres.domain.ContentKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import es.libretres.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private var now = 1_000_000L

    private fun history(name: String = "watch.json") = WatchHistory(
        file = File(folder.root, name),
        nowMillis = { now },
        ioDispatcher = mainDispatcher.dispatcher,
    )

    private val video = es.libretres.testing.sampleItem(id = "ep-1", formatId = "format-1")

    @Test
    fun `registrar crea una entrada a cero`() {
        val history = history()
        history.register(video)
        val entry = history.entryFor("ep-1")
        assertEquals(0L, entry?.positionMs)
        assertFalse(entry!!.inProgress)
    }

    @Test
    fun `el progreso por debajo del minimo no cuenta`() {
        val history = history()
        history.register(video)
        history.updateProgress("ep-1", 10_000L, 600_000L)
        assertNull(history.resumable.firstOrNull())
        assertFalse(history.entryFor("ep-1")!!.inProgress)
    }

    @Test
    fun `a partir del minimo la entrada es reanudable`() = runTest {
        val history = history()
        history.register(video)
        history.updateProgress("ep-1", 120_000L, 600_000L)
        val entry = history.entryFor("ep-1")!!
        assertEquals(120_000L, entry.positionMs)
        assertTrue(entry.inProgress)
        assertEquals(0.2f, entry.progress, 0.001f)
        assertEquals(listOf("ep-1"), history.resumable.map { it.item.id })
    }

    @Test
    fun `al 95 por ciento pasa a visto y sale de seguir viendo`() {
        val history = history()
        history.register(video)
        history.updateProgress("ep-1", 570_000L, 600_000L)
        val entry = history.entryFor("ep-1")!!
        assertTrue(entry.finished)
        assertFalse(entry.inProgress)
        assertTrue(history.resumable.isEmpty())
    }

    @Test
    fun `un directo no se registra`() {
        val history = history()
        history.register(es.libretres.testing.sampleItem(id = "live", kind = ContentKind.LIVE))
        assertNull(history.entryFor("live"))
    }

    @Test
    fun `una grabacion no guarda progreso`() {
        val history = history()
        history.register(es.libretres.testing.sampleItem(id = "rec", kind = ContentKind.RECORDING))
        assertNull(history.entryFor("rec"))
    }

    @Test
    fun `lastWatchedOf devuelve lo ultimo del formato`() {
        val history = history()
        val first = es.libretres.testing.sampleItem(id = "ep-1", formatId = "f1")
        val second = es.libretres.testing.sampleItem(id = "ep-2", formatId = "f1")
        history.register(first)
        history.updateProgress("ep-1", 60_000L, 600_000L)
        now += 1_000
        history.register(second)
        history.updateProgress("ep-2", 60_000L, 600_000L)
        assertEquals("ep-2", history.lastWatchedOf("f1")?.item?.id)
        assertNull(history.lastWatchedOf("otro"))
    }

    @Test
    fun `remove quita la entrada`() {
        val history = history()
        history.register(video)
        history.remove("ep-1")
        assertNull(history.entryFor("ep-1"))
    }

    @Test
    fun `sin archivo previo el historial arranca vacío`() {
        val history = history("nuevo.json")
        assertTrue(history.entries.value.isEmpty())
    }
}
