package es.libretres.ui.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.libretres.data.WatchEntry
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.RowLayout
import es.libretres.testing.sampleItem
import es.libretres.testing.sampleRow
import es.libretres.ui.HomeSection
import es.libretres.ui.LoadError
import es.libretres.ui.PortadaUiState
import es.libretres.ui.SectionState
import es.libretres.ui.theme.LibreTresTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Portada contra un estado fijo: sin red y sin ViewModel. */
class PortadaScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val hero = sampleItem(id = "hero", title = "La Voz 2026", kind = ContentKind.EPISODE)
    private val episode = sampleItem(id = "ep-1", title = "Julio Iglesias Jr.")
    private val live = sampleItem(id = "ch-1", title = "Canal 1", kind = ContentKind.LIVE)

    private fun loaded(row: es.libretres.domain.HomeRow, items: List<CatalogItem>) =
        HomeSection(row = row, state = SectionState.Loaded(items, isStale = false), title = row.title)

    private fun state() = PortadaUiState(
        title = "atresplayer",
        isLoading = false,
        sections = listOf(
            loaded(sampleRow(0, "Destacado", RowLayout.HERO), listOf(hero)),
            loaded(sampleRow(1, "Capítulos", RowLayout.LANDSCAPE), listOf(episode)),
            loaded(sampleRow(2, "En directo", RowLayout.LANDSCAPE).copy(type = "LIVE"), listOf(live)),
        ),
    )

    private fun render(
        state: PortadaUiState = state(),
        resumable: List<WatchEntry> = emptyList(),
        onOpenItem: (CatalogItem) -> Unit = {},
        onSeeAll: (String) -> Unit = {},
    ) {
        compose.setContent {
            LibreTresTheme {
                PortadaContent(
                    state = state,
                    resumable = resumable,
                    title = "Inicio",
                    onBack = null,
                    onOpenItem = onOpenItem,
                    onOpenRow = { url, _, _, _ -> onSeeAll(url) },
                    onOpenLive = { _, _ -> },
                    onRetrySection = {},
                    onRetry = {},
                )
            }
        }
    }

    @Test
    fun la_portada_pinta_titulo_y_filas() {
        render()

        compose.onNodeWithText("atresplayer").assertIsDisplayed()
        compose.onNodeWithText("La Voz 2026").assertIsDisplayed()
        compose.onNodeWithText("Julio Iglesias Jr.").assertIsDisplayed()
    }

    @Test
    fun tocar_una_tarjeta_abre_su_item() {
        var opened: String? = null
        render(onOpenItem = { opened = it.id })

        compose.onNodeWithText("Julio Iglesias Jr.").performClick()

        assertEquals("ep-1", opened)
    }

    @Test
    fun ver_todo_avisa_con_la_url_de_la_fila() {
        var url: String? = null
        render(onSeeAll = { url = it })

        compose.onNodeWithText("Ver todo").performClick()

        assertTrue(url!!.contains("/row/row-1"))
    }

    @Test
    fun la_fila_de_seguir_viendo_aparece_con_su_progreso() {
        val entry = WatchEntry(
            item = sampleItem(id = "ep-9", title = "A medias"),
            positionMs = 300_000L,
            durationMs = 600_000L,
            updatedAtMillis = 1L,
        )
        render(resumable = listOf(entry))

        compose.onNodeWithText("Seguir viendo").assertIsDisplayed()
        compose.onNodeWithText("A medias").assertIsDisplayed()
    }

    @Test
    fun una_fila_caida_muestra_su_reintento() {
        render(
            state = PortadaUiState(
                title = "atresplayer",
                isLoading = false,
                sections = listOf(
                    HomeSection(
                        row = sampleRow(0, "Rota"),
                        state = SectionState.Failed(LoadError.Offline),
                        title = "Rota",
                    ),
                ),
            ),
        )

        compose.onNodeWithText("Rota").assertIsDisplayed()
        compose.onNodeWithText("Reintentar").assertIsDisplayed()
    }
}
