package es.libretres.ui

import es.libretres.data.AtresplayerJsonParser
import es.libretres.domain.HomeRow
import es.libretres.domain.RowLayout
import es.libretres.domain.SortOrder
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleFeed
import es.libretres.testing.sampleItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Orden de una categoría completa (Series, Cine…): en la app oficial, el botón
 * «Filtrar» de `CategoryGridFragment`; en la API, `sortType` sobre la fila
 * `sectionCategory`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CategorySortTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val pageUrl = "https://api.atresplayer.com/client/v1/page/category/series"
    private val rowUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat" +
        "&sectionCategory=true&categoryId=series&defaultSortType=THE_MOST"
    private val categoryRow = HomeRow(
        id = 0,
        title = "Series",
        type = "FORMAT",
        layout = RowLayout.POSTER,
        contentUrl = rowUrl,
        sortable = true,
        defaultSort = SortOrder.POPULAR,
    )
    private val repository = FakeCatalogRepository().apply {
        feeds = mapOf(pageUrl to sampleFeed(listOf(categoryRow)))
        pageItems = mapOf(
            rowUrl to listOf(sampleItem("popular", "La más vista")),
            "$rowUrl&sortType=THE_LAST" to listOf(sampleItem("nueva", "La última")),
            "$rowUrl&sortType=AZ" to listOf(sampleItem("a", "A")),
        )
    }

    @Test
    fun `la api marca la fila de categoria y su orden`() {
        val raw = """{"title":"atresplayer Series","rows":[{"type":"FORMAT","title":"Series",""" +
            """"sectionCategory":true,"defaultSortType":"THE_MOST","href":"$rowUrl",""" +
            """"hrefRecommended":"https://api.atresplayer.com/client/v1/row/recommended?c=1"},""" +
            """{"type":"FORMAT","title":"Otra","href":"https://api.atresplayer.com/client/v1/row/x"}]}"""
        val (category, other) = AtresplayerJsonParser().parseFeed(raw).rows
        assertTrue(category.sortable)
        assertEquals(SortOrder.POPULAR, category.defaultSort)
        assertEquals("https://api.atresplayer.com/client/v1/row/recommended?c=1", category.sortedUrl(SortOrder.RECOMMENDED))
        assertEquals(false, other.sortable)
        assertNull("una fila normal no se reordena", other.sortedUrl(SortOrder.AZ))
    }

    @Test
    fun `el orden se pone o se cambia en la url`() {
        assertEquals("$rowUrl&sortType=THE_LAST", categoryRow.sortedUrl(SortOrder.LATEST))
        val sorted = categoryRow.copy(contentUrl = "$rowUrl&sortType=THE_LAST&page=0")
        assertEquals("$rowUrl&sortType=AZ&page=0", sorted.sortedUrl(SortOrder.AZ))
        // `defaultSortType` no es `sortType`: no se toca.
        assertTrue(categoryRow.sortedUrl(SortOrder.AZ)!!.contains("defaultSortType=THE_MOST"))
    }

    @Test
    fun `cambiar el orden recarga la rejilla desde la primera pagina`() = runTest {
        val viewModel = PortadaViewModel(repository, pageUrl)
        advanceUntilIdle()
        // Los de «Filtrar» en la app oficial; Recomendados no, sin sesión.
        assertEquals(
            listOf(SortOrder.POPULAR, SortOrder.LATEST, SortOrder.AZ, SortOrder.ZA),
            viewModel.uiState.value.sortOptions,
        )
        assertEquals(SortOrder.POPULAR, viewModel.uiState.value.currentSort)
        assertEquals(listOf("popular"), viewModel.uiState.value.gridItems.map { it.id })

        viewModel.setSort(SortOrder.LATEST)
        advanceUntilIdle()
        assertEquals(SortOrder.LATEST, viewModel.uiState.value.currentSort)
        assertEquals(listOf("nueva"), viewModel.uiState.value.gridItems.map { it.id })

        // La página siguiente sigue en el orden elegido.
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(repository.requests.contains("$rowUrl&sortType=THE_LAST#page=1"))
    }

    @Test
    fun `una respuesta del orden anterior que llega tarde se descarta`() = runTest {
        val viewModel = PortadaViewModel(repository, pageUrl)
        advanceUntilIdle()
        val held = CompletableDeferred<Unit>()
        repository.beforePage = { url -> if (url.endsWith("THE_LAST")) held.await() }

        viewModel.setSort(SortOrder.LATEST)
        advanceUntilIdle()
        viewModel.setSort(SortOrder.AZ)
        advanceUntilIdle()
        held.complete(Unit)
        advanceUntilIdle()

        assertEquals(SortOrder.AZ, viewModel.uiState.value.currentSort)
        assertEquals(listOf("a"), viewModel.uiState.value.gridItems.map { it.id })
    }

    @Test
    fun `recomendados es otra lista y solo con sesion`() = runTest {
        val recommended = "https://api.atresplayer.com/client/v1/row/recommended?context=categoria&contextValue=series"
        repository.feeds = mapOf(pageUrl to sampleFeed(listOf(categoryRow.copy(recommendedUrl = recommended))))
        repository.pageItems = repository.pageItems + (recommended to listOf(sampleItem("para-ti", "Para ti")))
        val viewModel = PortadaViewModel(repository, pageUrl)
        advanceUntilIdle()
        assertTrue(SortOrder.RECOMMENDED !in viewModel.uiState.value.sortOptions)

        viewModel.setSignedIn(true)
        assertEquals(SortOrder.RECOMMENDED, viewModel.uiState.value.sortOptions.first())
        viewModel.setSort(SortOrder.RECOMMENDED)
        advanceUntilIdle()
        assertEquals(listOf("para-ti"), viewModel.uiState.value.gridItems.map { it.id })

        // Al salir de la cuenta vuelve al orden de la API.
        viewModel.setSignedIn(false)
        advanceUntilIdle()
        assertEquals(SortOrder.POPULAR, viewModel.uiState.value.currentSort)
        assertEquals(listOf("popular"), viewModel.uiState.value.gridItems.map { it.id })
    }

    @Test
    fun `una portada que no es categoria no ofrece orden`() = runTest {
        repository.feeds = mapOf(pageUrl to sampleFeed(listOf(categoryRow.copy(sortable = false))))
        val viewModel = PortadaViewModel(repository, pageUrl)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.sortOptions.isEmpty())
    }

    @Test
    fun `el titulo es el nombre que se toco, sin la marca`() {
        assertEquals("Series", portadaTitle("Series", "atresplayer Series"))
        assertEquals("Series", portadaTitle("", "atresplayer Series"))
        assertEquals("Antena 3", portadaTitle("", "Antena 3"))
    }
}
