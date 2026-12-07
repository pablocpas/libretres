package es.libretres.data

import es.libretres.testing.sampleItem
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryWriterTest {
    @Test
    fun `una ráfaga deja una sola escritura pendiente y guarda el último progreso`() {
        val folder = File.createTempFile("history-writer", "").apply { check(delete() && mkdirs()) }
        val file = File(folder, "history.json")
        val dispatcher = QueuedDispatcher()
        val history = WatchHistory(file, ioDispatcher = dispatcher)
        // El escritor arranca al crear el historial: se deja esperando su primer aviso.
        dispatcher.drain()
        repeat(100) { index ->
            history.register(sampleItem(id = "video"))
            history.updateProgress("video", 30_000L + index * 1_000, 600_000)
        }
        val queued = dispatcher.pending
        dispatcher.drain()
        val restored = WatchHistory(file, ioDispatcher = QueuedDispatcher())
        assertEquals(129_000L, restored.entryFor("video")!!.positionMs)
        assertTrue("Una ráfaga no debe acumular una escritura por cada cambio", queued <= 1)
        folder.deleteRecursively()
    }

    @Test
    fun `quitar devuelve la entrada y restaurarla la deja como estaba`() {
        val folder = File.createTempFile("history-undo", "").apply { check(delete() && mkdirs()) }
        val history = WatchHistory(File(folder, "history.json"), ioDispatcher = QueuedDispatcher())
        history.register(sampleItem(id = "video"))
        history.updateProgress("video", 60_000, 600_000)
        val removed = history.remove("video")!!
        assertEquals(null, history.entryFor("video"))
        history.restore(removed)
        assertEquals(60_000L, history.entryFor("video")!!.positionMs)
        folder.deleteRecursively()
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        val pending get() = tasks.size
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun drain() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }
}
