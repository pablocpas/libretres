package es.libretres.ui

import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleFeed
import es.libretres.testing.sampleItem
import es.libretres.testing.sampleModule
import es.libretres.testing.sampleRow
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PortadaViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()
    private val feedUrl = "https://api.atresplayer.com/client/v1/page/channel/home"

    private fun viewModel() = PortadaViewModel(repository, feedUrl)

    @Test
    fun `carga el feed y despues cada fila por separado`() = runTest {
        val rowUrl = "https://api.atresplayer.com/client/v1/row/row-0"
        repository.feeds = mapOf(feedUrl to sampleFeed(listOf(sampleRow(0, "Capítulos"))))
        repository.pageItems = mapOf(rowUrl to listOf(sampleItem()))

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("atresplayer", state.title)
        assertFalse(state.isLoading)
        assertEquals(1, state.sections.size)
        assertEquals(SectionState.Loaded::class, state.sections.single().state::class)
        assertEquals(1, (state.sections.single().state as SectionState.Loaded).items.size)
    }

    @Test
    fun `una fila vacía desaparece en vez de dejar un hueco`() = runTest {
        repository.feeds = mapOf(
            feedUrl to sampleFeed(listOf(sampleRow(0, "Apaisada"), sampleRow(1, "Vacía"))),
        )
        repository.modules = mapOf(
            "https://api.atresplayer.com/client/v1/row/row-0" to sampleModule(items = emptyList()),
            "https://api.atresplayer.com/client/v1/row/row-1" to sampleModule(items = emptyList()),
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.sections.isEmpty())
    }

    @Test
    fun `una fila caída no tumba al resto`() = runTest {
        val rows = listOf(sampleRow(0, "Buena"), sampleRow(1, "Rota"))
        repository.feeds = mapOf(feedUrl to sampleFeed(rows))
        repository.modules = mapOf(
            "https://api.atresplayer.com/client/v1/row/row-0" to sampleModule(listOf(sampleItem())),
        )
        repository.failingUrls = setOf("https://api.atresplayer.com/client/v1/row/row-1")

        val viewModel = viewModel()
        advanceUntilIdle()

        val sections = viewModel.uiState.value.sections
        assertEquals(2, sections.size)
        assertTrue(sections[0].state is SectionState.Loaded)
        assertTrue(sections[1].state is SectionState.Failed)
    }

    @Test
    fun `reintentar una fila caída la vuelve a pedir`() = runTest {
        val rowUrl = "https://api.atresplayer.com/client/v1/row/row-0"
        repository.feeds = mapOf(feedUrl to sampleFeed(listOf(sampleRow(0, "Rota"))))
        repository.failingUrls = setOf(rowUrl)

        val viewModel = viewModel()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.sections.single().state is SectionState.Failed)

        repository.failingUrls = emptySet()
        repository.pageItems = mapOf(rowUrl to listOf(sampleItem()))
        viewModel.retrySection(sampleRow(0, "Rota"))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.sections.single().state is SectionState.Loaded)
    }

    @Test
    fun `un fallo del feed deja el error y ninguna sección`() = runTest {
        repository.failWith = IOException("sin red")

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(LoadError.Unknown, state.error)
        assertTrue(state.sections.isEmpty())
    }

    @Test
    fun `las filas de directos se recargan al refrescar directos`() = runTest {
        val liveRow = sampleRow(0, "En directo").copy(type = "LIVE")
        repository.feeds = mapOf(feedUrl to sampleFeed(listOf(liveRow)))
        repository.modules = mapOf(
            "https://api.atresplayer.com/client/v1/row/row-0" to sampleModule(listOf(sampleItem())),
        )

        val viewModel = viewModel()
        advanceUntilIdle()
        val before = repository.requests.size

        viewModel.refreshLiveSections()
        advanceUntilIdle()

        assertTrue("la fila de directos se vuelve a pedir", repository.requests.size > before)
    }

    @Test
    fun `dismissError limpia el aviso`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.dismissError()
        assertEquals(null, viewModel.uiState.value.error)
    }
}

