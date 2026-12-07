package es.libretres.ui

import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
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
class ModuleViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()
    private val url = "https://api.atresplayer.com/client/v1/row/row-1"

    private fun viewModel() = ModuleViewModel(repository, url, "Capítulos", RowLayout.LANDSCAPE, RowSize.L)

    @Test
    fun `carga la lista completa`() = runTest {
        repository.modules = mapOf(
            url to es.libretres.testing.sampleModule(listOf(sampleItem(), sampleItem(id = "2"))),
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Capítulos", state.title)
        assertEquals(2, state.items.size)
        assertFalse(state.isLoading)
        assertFalse(state.hasMore)
    }

    @Test
    fun `un fallo deja el error visible`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `paginación acumula sin repetir`() = runTest {
        repository.modules = mapOf(
            url to es.libretres.testing.sampleModule(listOf(sampleItem()), totalPages = 3),
        )
        repository.pageItems = mapOf(url to listOf(sampleItem(id = "page-item")))

        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.page)
        assertEquals(listOf("item-1", "page-item"), viewModel.uiState.value.items.map { it.id })
        assertTrue(viewModel.uiState.value.totalPages > 0)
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
