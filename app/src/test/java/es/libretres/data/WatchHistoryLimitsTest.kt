package es.libretres.data

import es.libretres.domain.ContentKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import es.libretres.testing.MainDispatcherRule
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Los límites del historial: entradas totales, caducidad y persistencia en disco. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistoryLimitsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val file by lazy { File(folder.root, "watch.json") }
    private var now = 1_700_000_000_000L

    private fun open() = WatchHistory(
        file = file,
        nowMillis = { now },
        ioDispatcher = mainDispatcher.dispatcher,
    )

    @Test
    fun `no guarda mas de sesenta entradas y conserva las mas recientes`() = mainDispatcher.runTest {
        val history = open()
        repeat(70) { index ->
            now += 1_000
            val item = es.libretres.testing.sampleItem(id = "ep-$index", formatId = "f")
            history.register(item)
            history.updateProgress("ep-$index", 60_000L, 600_000L)
        }
        advanceUntilIdle()
        val raw = Json.parseToJsonElement(file.readText()).jsonArray
        assertEquals(60, raw.size)
        val ids = history.entries.value.map { it.item.id }
        assertTrue("las primeras deben caer", !ids.contains("ep-0"))
        assertTrue(ids.contains("ep-69"))
    }

    @Test
    fun `descarta lo que lleva mas de sesenta dias sin tocarse`() = mainDispatcher.runTest {
        val history = open()
        history.register(es.libretres.testing.sampleItem(id = "viejo", formatId = "f"))
        history.updateProgress("viejo", 60_000L, 600_000L)
        // Sesenta y un días después se registra otra cosa.
        now += 61L * 24 * 60 * 60 * 1_000
        history.register(es.libretres.testing.sampleItem(id = "nuevo", formatId = "f"))
        advanceUntilIdle()
        assertEquals(listOf("nuevo"), history.entries.value.map { it.item.id })
    }

    @Test
    fun `el historial sobrevive al reinicio de la app`() = mainDispatcher.runTest {
        val first = open()
        first.register(es.libretres.testing.sampleItem(id = "ep-1", formatId = "f", title = "Uno"))
        first.updateProgress("ep-1", 120_000L, 600_000L)
        first.remove("no-existe")
        advanceUntilIdle()

        val second = open()
        val entry = second.entryFor("ep-1")
        assertNotNull(entry)
        assertEquals("Uno", entry!!.item.title)
        assertEquals(120_000L, entry.positionMs)
        assertEquals("f", entry.item.formatId)
        assertEquals(ContentKind.EPISODE, entry.item.kind)
    }

    @Test
    fun `un fichero corrupto no impide arrancar`() {
        file.writeText("{no es json")
        assertTrue(open().entries.value.isEmpty())
    }

    @Test
    fun `el orden por fecha pone primero lo mas reciente`() = mainDispatcher.runTest {
        val history = open()
        listOf("a", "b", "c").forEach { id ->
            now += 5_000
            history.register(es.libretres.testing.sampleItem(id = id, formatId = "f"))
            history.updateProgress(id, 60_000L, 600_000L)
        }
        assertEquals(listOf("c", "b", "a"), history.entries.value.map { it.item.id })
    }
}
