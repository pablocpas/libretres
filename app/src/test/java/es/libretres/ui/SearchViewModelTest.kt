package es.libretres.ui

import es.libretres.domain.SearchEntity
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleItem
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()
    private val formatEntity = SearchEntity(
        title = "Formatos",
        contentUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat",
        entityType = "ATPFormat",
    )
    private val episodeEntity = SearchEntity(
        title = "Capítulos",
        contentUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode",
        entityType = "ATPEpisode",
    )

    private fun viewModel(): SearchViewModel {
        repository.searchEntities = listOf(formatEntity, episodeEntity)
        return SearchViewModel(repository)
    }

    @Test
    fun `las pestañas llegan de la API y la primera queda seleccionada`() = mainDispatcher.runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.entities.size)
        assertEquals(formatEntity, viewModel.uiState.value.selectedEntity)
    }

    @Test
    fun `con menos de tres letras no se busca`() = mainDispatcher.runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setQuery("ho")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.results is ResultsState.Idle)
        assertTrue(repository.requests.none { it.contains("text=") })
    }

    @Test
    fun `la consulta se retrasa y luego busca en la pestaña activa`() = mainDispatcher.runTest {
        repository.searchResults = mapOf("hormiguero" to listOf(sampleItem(id = "f1")))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setQuery("hormiguero")
        advanceTimeBy(1_000)
        advanceUntilIdle()

        val results = viewModel.uiState.value.results as ResultsState.Loaded
        assertEquals(listOf("f1"), results.items.map { it.id })
        assertTrue(repository.requests.any { it.contains("entityType=ATPFormat") && it.contains("text=hormiguero") })
    }

    @Test
    fun `escribir rápido solo busca una vez con el texto final`() = mainDispatcher.runTest {
        repository.searchResults = mapOf("hormig" to listOf(sampleItem()))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setQuery("hor")
        advanceTimeBy(100)
        viewModel.setQuery("hormig")
        advanceTimeBy(1_000)
        advanceUntilIdle()

        val searches = repository.requests.filter { it.contains("text=") }
        assertEquals(1, searches.size)
        assertTrue(searches.single().contains("text=hormig"))
    }

    @Test
    fun `cambiar de pestaña repite la búsqueda en el tipo nuevo`() = mainDispatcher.runTest {
        repository.searchResults = mapOf("voz" to listOf(sampleItem()))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setQuery("voz")
        advanceTimeBy(1_000)
        advanceUntilIdle()
        viewModel.selectEntity(episodeEntity)
        advanceUntilIdle()

        assertTrue(repository.requests.any { it.contains("entityType=ATPEpisode") && it.contains("text=voz") })
    }

    @Test
    fun `borrar la consulta vuelve al estado inicial`() = mainDispatcher.runTest {
        repository.searchResults = mapOf("voz" to listOf(sampleItem()))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.setQuery("voz")
        advanceTimeBy(1_000)
        advanceUntilIdle()

        viewModel.clearQuery()
        advanceTimeBy(1_000)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.results is ResultsState.Idle)
    }

    @Test
    fun `un fallo de la búsqueda se pinta en su sitio`() = mainDispatcher.runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        // Los fallos llegan con la búsqueda, no al cargar las pestañas.
        repository.failWith = IOException("sin red")
        viewModel.setQuery("voz")
        advanceTimeBy(1_000)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.results is ResultsState.Failed)
    }

    @Test
    fun `un fallo al cargar las pestañas deja el aviso`() = mainDispatcher.runTest {
        repository.failWith = IOException("sin red")
        val viewModel = SearchViewModel(repository)
        advanceUntilIdle()
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
    }

    @Test
    fun `retry recupera las pestañas si fallaron al arrancar`() = mainDispatcher.runTest {
        repository.failWith = IOException("sin red")
        val viewModel = SearchViewModel(repository)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.entities.isEmpty())

        repository.failWith = null
        repository.searchEntities = listOf(formatEntity, episodeEntity)
        repository.searchResults = mapOf("voz" to listOf(sampleItem(id = "v1")))
        viewModel.setQuery("voz")
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(formatEntity, viewModel.uiState.value.selectedEntity)
        assertEquals(listOf("v1"), viewModel.uiState.value.items.map { it.id })
    }

    @Test
    fun `un error al paginar conserva los resultados ya cargados`() = mainDispatcher.runTest {
        val firstPage = (1..20).map { sampleItem(id = "f$it") }
        repository.searchResults = mapOf("voz" to firstPage)
        repository.searchTotalPages = 2
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setQuery("voz")
        advanceTimeBy(1_000)
        advanceUntilIdle()
        assertEquals(20, viewModel.uiState.value.items.size)
        assertTrue(viewModel.uiState.value.hasMore)

        repository.failWith = IOException("sin red")
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(20, viewModel.uiState.value.items.size)
        assertTrue(viewModel.uiState.value.results is ResultsState.Loaded)
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
    }
}
