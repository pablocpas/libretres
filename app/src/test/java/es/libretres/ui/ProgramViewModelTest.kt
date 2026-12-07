package es.libretres.ui

import es.libretres.data.PageDetail
import es.libretres.domain.CatalogItem
import es.libretres.domain.FormatSeason
import es.libretres.domain.RowLayout
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleItem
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
class ProgramViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()
    private val formatId = "f1"
    private val episodesUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=f1"

    private fun page(seasons: List<FormatSeason> = emptyList()) = PageDetail(
        item = sampleItem(id = formatId, title = "El Hormiguero", kind = es.libretres.domain.ContentKind.FORMAT),
        rows = listOf(sampleRow(0, "Capítulos", RowLayout.LANDSCAPE, episodesUrl)),
        seasons = seasons,
        playerHref = null,
        startOverHref = null,
        nextHref = null,
        previousHref = null,
    )

    private fun viewModel(openedFrom: CatalogItem? = null) =
        ProgramViewModel(repository, formatId, "El Hormiguero", openedFrom)

    @Test
    fun `carga la ficha y sus episodios`() = runTest {
        repository.pages = mapOf(formatId to page())
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem(id = "ep-1"), sampleItem(id = "ep-2")))

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("El Hormiguero", state.title)
        assertEquals(listOf("ep-1", "ep-2"), state.episodes.map { it.id })
        assertFalse(state.isLoading)
    }

    @Test
    fun `las temporadas llegan en el orden de la API`() = runTest {
        val seasons = listOf(
            FormatSeason("s2", "Temporada 2", 2, "https://api.atresplayer.com/client/v1/page/format/f1?seasonId=s2"),
            FormatSeason("s1", "Temporada 1", 1, "https://api.atresplayer.com/client/v1/page/format/f1?seasonId=s1"),
        )
        repository.pages = mapOf(formatId to page(seasons))
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem()))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(listOf("s2", "s1"), viewModel.uiState.value.detail?.seasons?.map { it.id })
    }

    @Test
    fun `cambiar de temporada vuelve a pedir la ficha acotada`() = runTest {
        val seasonUrl = "$formatId?s1"
        repository.pages = mapOf(
            formatId to page(listOf(FormatSeason("s1", "Temporada 1", 1, seasonUrl))),
            seasonUrl to page(),
        )
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem()))

        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.selectSeason("s1")
        advanceUntilIdle()

        assertEquals("s1", viewModel.uiState.value.selectedSeasonId)
        assertTrue(repository.requests.contains(seasonUrl))
    }

    @Test
    fun `seleccionar la misma temporada no repite la petición`() = runTest {
        repository.pages = mapOf(formatId to page())
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem()))

        val viewModel = viewModel()
        advanceUntilIdle()
        val before = repository.requests.size
        viewModel.selectSeason(null)
        advanceUntilIdle()

        assertEquals(before, repository.requests.size)
    }

    @Test
    fun `paginación acumula sin repetir episodios`() = runTest {
        repository.pages = mapOf(formatId to page())
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem(id = "ep-1")))

        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("ep-1"), viewModel.uiState.value.episodes.map { it.id })
    }

    @Test
    fun `un fallo de la ficha deja el error`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
    }

    @Test
    fun `una pelicula sin fila propia pide su contenido al formato`() = runTest {
        // La ficha de una película sólo publica recomendados de OTROS formatos: si se
        // toman por los episodios, la lista queda vacía y no hay botón de reproducir.
        val recommended = page().copy(
            rows = listOf(
                sampleRow(
                    0, "Contenido Relacionado", RowLayout.LANDSCAPE,
                    "https://api.atresplayer.com/client/v1/row/recommended?context=formato&contentType=ATPEpisode&formatId=f1",
                ),
                sampleRow(
                    1, "Te puede interesar", RowLayout.POSTER,
                    "https://api.atresplayer.com/client/v1/row/recommended?context=formato&contentType=ATPFormat&formatId=f1",
                ),
            ),
        )
        repository.pages = mapOf(formatId to recommended)
        // La consulta que se compone es la del propio formato.
        val built = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode&formatId=f1"
        repository.pageItems = mapOf(built to listOf(sampleItem(id = "la-pelicula", title = "La gran familia española")))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(listOf("la-pelicula"), viewModel.uiState.value.episodes.map { it.id })
        assertTrue("los recomendados no son los episodios", repository.requests.none { it.contains("/recommended?") })
    }

    @Test
    fun `si la ficha publica su fila propia, se usa esa`() = runTest {
        repository.pages = mapOf(formatId to page())
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem(id = "propio")))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(listOf("propio"), viewModel.uiState.value.episodes.map { it.id })
        assertTrue(repository.requests.any { it.startsWith(episodesUrl) })
    }

    @Test
    fun `sin fila de episodios no se pide nada mas`() = runTest {
        val noRows = page().copy(rows = emptyList())
        repository.pages = mapOf(formatId to noRows)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(emptyList<CatalogItem>(), viewModel.uiState.value.episodes)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    // El fallo que dejaba la ficha con un botón de continuar y dos huecos encima:
    // la página del formato llegaba sin título ni imágenes y la cabecera se quedaba
    // vacía, aunque la tarjeta desde la que se abrió lo tenía todo.

    @Test
    fun `si la pagina llega vacia, la cabecera conserva lo de la tarjeta`() = runTest {
        val card = sampleItem(id = formatId, title = "Una serie", kind = es.libretres.domain.ContentKind.FORMAT)
        repository.pages = mapOf(formatId to page().copy(item = sampleItem(id = formatId, title = "")))
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem(id = "ep-1")))

        val viewModel = viewModel(openedFrom = card)
        advanceUntilIdle()

        val detail = viewModel.uiState.value.detail
        assertEquals("Una serie", detail?.title)
        assertTrue("la cabecera se queda sin imagen", detail?.images?.isNotEmpty() == true)
        assertTrue("la cabecera se queda sin fondo", detail?.backdropUrl() != null)
    }

    @Test
    fun `elegir temporada no cambia el nombre de la serie`() = runTest {
        val seasons = listOf(FormatSeason("s2", "Temporada 2", 2, "https://api.atresplayer.com/client/v1/page/format/f1?seasonId=s2"))
        val card = sampleItem(id = formatId, title = "Una serie", kind = es.libretres.domain.ContentKind.FORMAT)
        repository.pages = mapOf(
            formatId to page(seasons),
            // la página de la temporada se titula como la temporada, no como la serie
            "f1?s2" to page(seasons).copy(item = sampleItem(id = formatId, title = "Temporada 2")),
        )
        repository.pageItems = mapOf(episodesUrl to listOf(sampleItem(id = "ep-1")))

        val viewModel = viewModel(openedFrom = card)
        advanceUntilIdle()
        viewModel.selectSeason("s2")
        advanceUntilIdle()

        assertEquals("Una serie", viewModel.uiState.value.detail?.title)
    }
}
