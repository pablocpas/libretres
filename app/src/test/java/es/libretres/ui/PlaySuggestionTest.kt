package es.libretres.ui

import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.testing.sampleItem
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Qué reproduce el botón grande de una ficha. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaySuggestionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var now = 1_000L
    private val history by lazy {
        WatchHistory(
            file = File(folder.root, "w.json"),
            nowMillis = { now },
            ioDispatcher = StandardTestDispatcher(),
        )
    }

    private fun episodes(vararg ids: String): List<CatalogItem> =
        ids.map { sampleItem(id = it, formatId = "f1") }

    @Test
    fun `sin historial propone el primero de la lista`() {
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2", "ep-1"))
        assertTrue(suggestion is PlaySuggestion.Play)
        assertEquals("ep-3", suggestion!!.item.id)
    }

    @Test
    fun `sin episodios no hay sugerencia`() {
        assertNull(suggestPlay(history, "f1", emptyList()))
    }

    @Test
    fun `a medias propone continuar`() {
        history.register(sampleItem(id = "ep-2", formatId = "f1"))
        history.updateProgress("ep-2", 120_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2", "ep-1"))
        assertTrue(suggestion is PlaySuggestion.Continue)
        assertEquals("ep-2", suggestion!!.item.id)
    }

    @Test
    fun `terminado propone el siguiente cronológico`() {
        history.register(sampleItem(id = "ep-2", formatId = "f1"))
        history.updateProgress("ep-2", 600_000L, 600_000L)
        // La API ordena del más nuevo al más antiguo, así que el episodio siguiente
        // al visto es el de su izquierda.
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2", "ep-1"))
        assertTrue(suggestion is PlaySuggestion.Next)
        assertEquals("ep-3", suggestion!!.item.id)
    }

    @Test
    fun `terminado el más antiguo propone el que le sigue`() {
        history.register(sampleItem(id = "ep-1", formatId = "f1"))
        history.updateProgress("ep-1", 600_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2", "ep-1"))
        assertTrue(suggestion is PlaySuggestion.Next)
        assertEquals("ep-2", suggestion!!.item.id)
    }

    @Test
    fun `terminado el más nuevo vuelve a empezar por el primero de la lista`() {
        history.register(sampleItem(id = "ep-3", formatId = "f1"))
        history.updateProgress("ep-3", 600_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2", "ep-1"))
        assertTrue(suggestion is PlaySuggestion.Play)
        assertEquals("ep-3", suggestion!!.item.id)
    }

    @Test
    fun `un episodio visto que ya no está en la lista reinicia`() {
        history.register(sampleItem(id = "ep-99", formatId = "f1"))
        history.updateProgress("ep-99", 600_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes("ep-3", "ep-2"))
        assertTrue(suggestion is PlaySuggestion.Play)
        assertEquals("ep-3", suggestion!!.item.id)
    }

    @Test
    fun `el historial de otro formato no interfiere`() {
        history.register(sampleItem(id = "otro", formatId = "f2"))
        history.updateProgress("otro", 600_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes("ep-1"))
        assertTrue(suggestion is PlaySuggestion.Play)
    }

    // El botón sale del historial, no de la lista: por eso seguía apareciendo en una
    // ficha cuyos capítulos no habían llegado. Eso hay que explicarlo en pantalla
    // (ver ProgramBody), no esconderlo.

    @Test
    fun `sin lista pero con algo a medias, sigue ofreciendo continuar`() {
        history.register(sampleItem(id = "ep-2", formatId = "f1"))
        history.updateProgress("ep-2", 300_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes = emptyList())
        assertTrue("$suggestion", suggestion is PlaySuggestion.Continue)
        assertEquals("ep-2", suggestion!!.item.id)
    }

    @Test
    fun `sin lista y sin historial no hay nada que proponer`() {
        assertNull(suggestPlay(history, "f1", episodes = emptyList()))
    }

    @Test
    fun `sin lista nunca se propone un capitulo que no existe`() {
        history.register(sampleItem(id = "ep-2", formatId = "f1"))
        history.updateProgress("ep-2", 600_000L, 600_000L)
        val suggestion = suggestPlay(history, "f1", episodes = emptyList())
        assertTrue("no puede proponer algo que no está en la lista: $suggestion", suggestion !is PlaySuggestion.Play)
    }
}
