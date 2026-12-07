package es.libretres.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import es.libretres.data.WatchHistory
import es.libretres.domain.ContentKind
import es.libretres.domain.SearchEntity
import es.libretres.testing.sampleItem
import es.libretres.ui.mobile.SearchContent
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Buscar en el móvil hace de Explorar mientras no se escribe, como el Buscador de la
 * app oficial: sin texto, canales y categorías; con texto, pestañas de tipo y resultados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
class SearchBrowseTest {
    @get:Rule
    val rule = createComposeRule()

    private val history = WatchHistory(
        Files.createTempDirectory("search-browse").resolve("history.json").toFile(),
        ioDispatcher = Dispatchers.Unconfined,
    )
    private val formats = SearchEntity("Formatos", "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat", "ATPFormat")
    private val episodes = SearchEntity("Capítulos", "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode", "ATPEpisode")

    private fun show(query: String) {
        val state = SearchUiState(
            query = query,
            entities = listOf(formats, episodes),
            selectedEntity = formats,
            results = if (query.length >= SearchUiState.MIN_QUERY_LENGTH) {
                ResultsState.Loaded(listOf(sampleItem(id = "f1", title = "La Voz", kind = ContentKind.FORMAT)))
            } else {
                ResultsState.Idle
            },
            page = 0,
            totalPages = 1,
        )
        rule.setContent {
            MaterialTheme {
                SearchContent(
                    state = state,
                    history = history,
                    onQueryChange = {},
                    onClear = {},
                    onSelectEntity = {},
                    onRetry = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    browse = { Text("Canales y categorías") },
                )
            }
        }
    }

    @Test
    fun `sin texto se explora y no hay pestañas de tipo`() {
        show("")
        rule.onNodeWithText("Canales y categorías").assertIsDisplayed()
        rule.onAllNodesWithText("Formatos").assertCountEquals(0)
        rule.onAllNodesWithText("Capítulos").assertCountEquals(0)
    }

    @Test
    fun `con texto se ven las pestañas y los resultados, no las categorías`() {
        show("voz")
        rule.onNodeWithText("Formatos").assertIsDisplayed()
        rule.onNodeWithText("La Voz").assertIsDisplayed()
        rule.onAllNodesWithText("Canales y categorías").assertCountEquals(0)
    }

    @Test
    fun `con menos letras de las necesarias se sigue pidiendo escribir`() {
        show("vo")
        rule.onNodeWithText("Escribe al menos 3 letras para buscar").assertIsDisplayed()
        rule.onAllNodesWithText("Canales y categorías").assertCountEquals(0)
    }
}
