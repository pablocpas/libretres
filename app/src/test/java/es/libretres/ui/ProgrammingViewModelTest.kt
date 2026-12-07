package es.libretres.ui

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
class ProgrammingViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()

    private fun viewModel() = ProgrammingViewModel(repository, "ch-1", "Canal 1")

    private fun entry(start: Long) = es.libretres.domain.ProgrammingEntry(
        item = sampleItem(id = "p-$start", title = "Programa"),
        startsAtMillis = start,
        endsAtMillis = start + 3_600_000L,
    )

    @Test
    fun `carga la parrilla de hoy`() = runTest {
        repository.programming = listOf(entry(1_000L))
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(0, state.dayOffset)
        assertEquals(1, state.entries.size)
        assertFalse(state.isLoading)
    }

    @Test
    fun `cambiar de día vuelve a pedir la parrilla`() = runTest {
        repository.programming = listOf(entry(1_000L))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.selectDay(-1)
        advanceUntilIdle()

        assertEquals(-1, viewModel.uiState.value.dayOffset)
        assertEquals(2, repository.requests.size)
    }

    @Test
    fun `seleccionar el mismo día no repite la petición`() = runTest {
        repository.programming = listOf(entry(1_000L))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.selectDay(0)
        advanceUntilIdle()

        assertEquals(1, repository.requests.size)
    }

    @Test
    fun `un fallo deja el aviso`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.entries.isEmpty())
    }
}
