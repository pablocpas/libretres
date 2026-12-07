package es.libretres.ui.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import es.libretres.data.WatchHistory
import es.libretres.testing.sampleItem
import es.libretres.ui.ResultsState
import es.libretres.ui.SearchUiState
import es.libretres.ui.theme.LibreTresTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Buscador contra un estado fijo. */
class SearchScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val history = WatchHistory(
        file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "search-screen-test-${System.nanoTime()}.json",
        ),
    )

    private val results = listOf(
        sampleItem(id = "f1", title = "El Hormiguero", kind = es.libretres.domain.ContentKind.FORMAT),
        sampleItem(id = "f2", title = "La Voz", kind = es.libretres.domain.ContentKind.FORMAT),
    )

    private fun state(query: String = "", loaded: Boolean = true) = SearchUiState(
        query = query,
        entities = listOf(
            es.libretres.domain.SearchEntity(
                title = "Formatos",
                contentUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat",
                entityType = "ATPFormat",
            ),
            es.libretres.domain.SearchEntity(
                title = "Capítulos",
                contentUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPEpisode",
                entityType = "ATPEpisode",
            ),
        ),
        selectedEntity = es.libretres.domain.SearchEntity(
            title = "Formatos",
            contentUrl = "https://api.atresplayer.com/client/v1/row/search?entityType=ATPFormat",
            entityType = "ATPFormat",
        ),
        results = if (loaded) ResultsState.Loaded(results) else ResultsState.Idle,
        page = 0,
        totalPages = 1,
    )

    private fun render(
        state: SearchUiState = state(query = "hormiguero"),
        onQueryChange: (String) -> Unit = {},
        onOpenItem: (String) -> Unit = {},
    ) {
        compose.setContent {
            LibreTresTheme {
                SearchContent(
                    state = state,
                    history = history,
                    onQueryChange = onQueryChange,
                    onClear = {},
                    onSelectEntity = {},
                    onRetry = {},
                    onLoadMore = {},
                    onOpenItem = { onOpenItem(it.id) },
                )
            }
        }
    }

    @Test
    fun las_pestanas_y_los_resultados_se_pintan() {
        render()

        compose.onNodeWithText("Formatos").assertIsDisplayed()
        compose.onNodeWithText("El Hormiguero").assertIsDisplayed()
        compose.onNodeWithText("La Voz").assertIsDisplayed()
    }

    @Test
    fun sin_texto_suficiente_se_pide_escribir() {
        render(state = state(query = "", loaded = false))

        compose.onNodeWithText("Escribe al menos 3 letras para buscar").assertIsDisplayed()
    }

    @Test
    fun sin_resultados_se_avisa() {
        render(
            state = state(query = "zzz").copy(results = ResultsState.Loaded(emptyList()), totalPages = 0),
        )

        compose.onNodeWithText("No hay resultados").assertIsDisplayed()
    }

    @Test
    fun escribir_avisa_al_viewmodel() {
        var typed: String? = null
        render(onQueryChange = { typed = it })

        compose.onNodeWithText("Series, programas, películas…").performTextInput("voz")

        assertEquals("voz", typed)
    }

    @Test
    fun tocar_un_resultado_lo_abre() {
        var opened: String? = null
        render(onOpenItem = { opened = it })

        compose.onNodeWithText("La Voz").performClick()

        assertEquals("f2", opened)
    }
}
