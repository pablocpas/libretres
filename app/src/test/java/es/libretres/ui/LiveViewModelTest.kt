package es.libretres.ui

import es.libretres.domain.CatalogModule
import es.libretres.domain.ContentKind
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleItem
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
class LiveViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()

    private fun liveItem(id: String = "ch-1", title: String = "Canal 1") =
        sampleItem(id = id, title = title, kind = ContentKind.LIVE)

    @Test
    fun `carga los directos en emisión`() = runTest {
        repository.modules = mapOf("live" to CatalogModule("En directo", listOf(liveItem())))

        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf("ch-1"), state.items.map { it.id })
    }

    @Test
    fun `sin logos los directos se siguen pintando`() = runTest {
        repository.modules = mapOf("live" to CatalogModule("En directo", listOf(liveItem())))
        repository.failingUrls = setOf("channels")

        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.channels.isEmpty())
        assertEquals(1, viewModel.uiState.value.items.size)
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun `un fallo deja el aviso y el estado cargado`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `refresh vuelve a pedir la fila`() = runTest {
        repository.modules = mapOf("live" to CatalogModule("En directo", listOf(liveItem())))
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(repository.requests.count { it == "live" } >= 2)
    }
}
