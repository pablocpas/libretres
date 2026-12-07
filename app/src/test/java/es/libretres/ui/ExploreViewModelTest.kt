package es.libretres.ui

import es.libretres.domain.ExploreSection
import es.libretres.domain.ExploreSectionKind
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.MainDispatcherRule
import es.libretres.testing.sampleExploreEntry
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
class ExploreViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val repository = FakeCatalogRepository()

    @Test
    fun `carga las secciones del menu`() = runTest {
        repository.exploreSections = listOf(ExploreSection(ExploreSectionKind.CHANNELS, "Canales", listOf(sampleExploreEntry())))
        repository.channels = mapOf("channel-1" to es.libretres.domain.Channel(
            id = "channel-1",
            title = "Canal 1",
            color = "#0057B8",
            logoUrl = "https://statics.atresplayer.com/a.png",
            whiteLogoUrl = null,
            liveBackgroundUrl = null,
            webPath = null,
        ))

        val viewModel = ExploreViewModel(repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(1, state.sections.size)
        assertEquals("Canal 1", state.channels["channel-1"]?.title)
    }

    @Test
    fun `sin logos el menú se sigue pintando`() = runTest {
        repository.exploreSections = listOf(ExploreSection(ExploreSectionKind.CHANNELS, "Canales", listOf(sampleExploreEntry())))
        repository.failingUrls = setOf("channels")

        val viewModel = ExploreViewModel(repository)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(1, viewModel.uiState.value.sections.size)
        assertTrue(viewModel.uiState.value.channels.isEmpty())
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun `un fallo del menú deja el error`() = runTest {
        repository.failWith = IOException("sin red")
        val viewModel = ExploreViewModel(repository)
        advanceUntilIdle()
        assertEquals(LoadError.Unknown, viewModel.uiState.value.error)
    }
}
