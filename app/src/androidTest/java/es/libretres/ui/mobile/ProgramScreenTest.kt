package es.libretres.ui.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.libretres.data.WatchEntry
import es.libretres.domain.FormatDetail
import es.libretres.domain.FormatSeason
import es.libretres.testing.sampleItem
import es.libretres.ui.PlaySuggestion
import es.libretres.ui.ProgramUiState
import es.libretres.ui.theme.LibreTresTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Ficha de formato contra un estado fijo. */
class ProgramScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val episodes = listOf(
        sampleItem(id = "ep-3", title = "Capítulo 3"),
        sampleItem(id = "ep-2", title = "Capítulo 2"),
        sampleItem(id = "ep-1", title = "Capítulo 1"),
    )

    private val detail = FormatDetail(
        id = "f1",
        title = "El Hormiguero",
        description = "Programa de entrevistas y humor.",
        images = emptyMap(),
        seasons = listOf(
            FormatSeason("s2", "Temporada 16", 16, "https://api.atresplayer.com/client/v1/page/format/f1?seasonId=s2"),
            FormatSeason("s1", "Temporada 15", 15, "https://api.atresplayer.com/client/v1/page/format/f1?seasonId=s1"),
        ),
        ageRating = "PLUS_12",
        category = "Programas",
        genre = "Entretenimiento",
        channelTitle = "Canal 1",
        channelLogoUrl = null,
        productionYear = null,
        claim = null,
        webPath = "/canal1/programas/el-hormiguero/",
        playerHref = null,
        continueWatchingUrl = null,
    )

    private fun state(seasonId: String? = null) = ProgramUiState(
        formatId = "f1",
        title = "El Hormiguero",
        detail = detail,
        selectedSeasonId = seasonId,
        episodes = episodes,
        page = 0,
        totalPages = 1,
        isLoading = false,
    )

    private fun render(
        state: ProgramUiState = state(),
        suggestion: PlaySuggestion? = PlaySuggestion.Play(episodes.first()),
        entriesById: Map<String, WatchEntry> = emptyMap(),
        onPlay: (String, Boolean) -> Unit = { _, _ -> },
        onSelectSeason: (String?) -> Unit = {},
        onOpenItem: (String) -> Unit = {},
    ) {
        compose.setContent {
            LibreTresTheme {
                ProgramContent(
                    state = state,
                    entriesById = entriesById,
                    suggestion = suggestion,
                    onBack = {},
                    onPlay = { item, restart -> onPlay(item.id, restart) },
                    onOpenItem = { onOpenItem(it.id) },
                    onShare = { _, _ -> },
                    onSelectSeason = onSelectSeason,
                    onLoadMore = {},
                    onRetry = {},
                    onRetrySection = {},
                    onOpenTag = {},
                )
            }
        }
    }

    @Test
    fun la_cabecera_las_temporadas_y_los_episodios_se_pintan() {
        render()

        compose.onNodeWithText("El Hormiguero").assertIsDisplayed()
        compose.onNodeWithText("Temporada 16").assertIsDisplayed()
        compose.onNodeWithText("Capítulo 3").assertIsDisplayed()
    }

    @Test
    fun el_boton_grande_reproduce_la_sugerencia() {
        var played: String? = null
        var restarted = true
        render(suggestion = PlaySuggestion.Play(episodes[1]), onPlay = { id, restart ->
            played = id
            restarted = restart
        })

        compose.onNodeWithText("Reproducir · Capítulo 2").performClick()

        assertEquals("ep-2", played)
        assertEquals(false, restarted)
    }

    @Test
    fun continuar_ofrece_tambien_empezar_de_cero() {
        val entry = WatchEntry(episodes.first(), 300_000L, 600_000L, 1L)
        var restart: Boolean? = null
        render(
            suggestion = PlaySuggestion.Continue(episodes.first(), entry),
            onPlay = { _, flag -> restart = flag },
        )

        compose.onNodeWithContentDescription("Desde el inicio").performClick()

        assertEquals(true, restart)
    }

    @Test
    fun seleccionar_una_temporada_avisa_al_viewmodel() {
        var selected: String? = ""
        render(onSelectSeason = { selected = it })

        compose.onNodeWithText("Temporada 15").performClick()

        assertEquals("s1", selected)
    }

    @Test
    fun un_episodio_visto_se_marca() {
        val watched = WatchEntry(episodes.first(), 600_000L, 600_000L, 1L, finished = true)
        render(entriesById = mapOf("ep-3" to watched))

        compose.onNodeWithText("Visto").assertIsDisplayed()
    }

    @Test
    fun tocar_un_episodio_lo_abre() {
        var opened: String? = null
        render(onOpenItem = { opened = it })

        compose.onNodeWithText("Capítulo 1").performClick()

        assertEquals("ep-1", opened)
    }
}
