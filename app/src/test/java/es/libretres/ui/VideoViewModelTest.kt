package es.libretres.ui

import es.libretres.data.PageDetail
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()
    private val href = "https://api.atresplayer.com/client/v1/page/episode/ep-1"
    private val relatedUrl = "https://api.atresplayer.com/client/v1/row/row-9"
    private val castUrl = "https://api.atresplayer.com/client/v1/row/row-10"
    private val chaptersUrl = "https://api.atresplayer.com/client/v1/row/row-8"

    private val item = sampleItem(id = "ep-1").copy(pageHref = href)

    private fun page() = PageDetail(
        item = sampleItem(id = "ep-1").copy(description = "Recibimos a Julio Iglesias Jr."),
        rows = listOf(
            // Las filas como las publica la API: la de capítulos es de tipo EPISODE y la
            // de "Te puede interesar", de formatos.
            sampleRow(8, "Capítulos", url = chaptersUrl),
            sampleRow(9, "Te puede interesar", url = relatedUrl).copy(type = "VERTICAL_FORMAT"),
            sampleRow(10, "Caras").copy(type = "FACES"),
        ),
        seasons = emptyList(),
        playerHref = "https://api.atresplayer.com/player/v1/episode/ep-1",
        startOverHref = null,
        nextHref = null,
        previousHref = null,
    )

    @Test
    fun `carga la ficha y sus filas relacionadas, con el reparto`() = runTest {
        repository.pages = mapOf(href to page())
        repository.modules = mapOf(
            relatedUrl to es.libretres.testing.sampleModule(listOf(sampleItem(id = "rel")), title = "Te puede interesar"),

            castUrl to es.libretres.testing.sampleModule(
                listOf(sampleItem(id = "p-1", title = "Un intérprete")),
                title = "Caras",
            ),
        )

        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Recibimos a Julio Iglesias Jr.", state.detail?.description)
        // El reparto se carga también: es lo que se enseña dentro de Detalles. Los
        // capítulos no van aquí, tienen su propia pestaña y su paginación.
        assertEquals(listOf("Te puede interesar", "Caras"), state.related.map { it.title })
        assertTrue(state.related.all { it.state is SectionState.Loaded })
        assertEquals(1, state.related.castItems().size)
    }

    @Test
    fun `una fila relacionada vacía desaparece`() = runTest {
        // "Te puede interesar" vuelve vacía y "Caras" no: la primera se descarta y la
        // segunda se queda, que es el reparto que enseña Detalles.
        repository.pages = mapOf(href to page())
        repository.modules = mapOf(relatedUrl to es.libretres.testing.sampleModule(items = emptyList()))

        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        assertEquals(listOf("Caras"), viewModel.uiState.value.related.map { it.title })
    }

    @Test
    fun `los capitulos van aparte de las filas, con su paginacion`() = runTest {
        // La ficha de un capítulo publica su temporada por `episodeId`: sin paginar se
        // veían 8 y parecía que no había más.
        repository.pages = mapOf(href to page())
        repository.pageItems = mapOf(chaptersUrl to listOf(sampleItem(id = "ep-3")))

        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("error al cargar la temporada: ${state.chaptersError}", null, state.chaptersError)
        assertEquals(listOf("ep-3"), state.chapters.map { it.id })
        assertTrue("no se cuelan en las filas relacionadas", state.related.none { it.title == "Capítulos" })
        assertEquals("se ha pedido la primera página", 0, state.chaptersPage)
        assertEquals("y hay más de una", true, state.chaptersHasMore)
    }

    @Test
    fun `si la temporada falla se dice, no se deja la pestaña vacia`() = runTest {
        // Antes se tragaba el error: no cargar y no haber capítulos se veían igual.
        repository.pages = mapOf(href to page())
        repository.failingUrls = setOf(chaptersUrl)

        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("los capítulos están vacíos", state.chapters.isEmpty())
        assertNotNull("pero se sabe por qué falló", state.chaptersError)
    }

    @Test
    fun `el reparto no se pierde por el limite de filas`() = runTest {
        // La fila de "Caras" iba la quinta y el límite la cortaba: el reparto de
        // Detalles desaparecía sin decir nada.
        val muchas = (0 until 8).map { sampleRow(20 + it, "Fila $it", url = "https://api.atresplayer.com/client/v1/row/row-2$it") } +
            sampleRow(30, "Caras").copy(type = "FACES")
        repository.pages = mapOf(href to page().copy(rows = muchas))
        repository.modules = mapOf(
            "https://api.atresplayer.com/client/v1/row/row-30" to es.libretres.testing.sampleModule(
                listOf(sampleItem(id = "p-1", title = "Un intérprete")),
                title = "Caras",
            ),
        )

        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        assertEquals("el reparto tiene que llegar", 1, viewModel.uiState.value.related.castItems().size)
    }

    @Test
    fun `sin href no se pide nada y se deja de cargar`() = runTest {
        val viewModel = VideoViewModel(repository, sampleItem(id = "sin-href").copy(pageHref = null))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(repository.requests.isEmpty())
    }

    @Test
    fun `un fallo de la ficha deja el error`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
    }

    @Test
    fun `la ficha confirmada reemplaza los datos de la tarjeta`() = runTest {
        repository.pages = mapOf(href to page())
        val viewModel = VideoViewModel(repository, item)
        advanceUntilIdle()

        assertEquals("ep-1", viewModel.uiState.value.item.id)
        assertTrue(viewModel.uiState.value.detail != null)
    }
}
