package es.libretres.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.ui.FichaFacts
import es.libretres.testing.sampleItem
import es.libretres.ui.mobile.VideoContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Desde la ficha de un capítulo se llega a su serie.
 *
 * La ficha publica los capítulos de **su temporada** (por `episodeId`, una página:
 * sin paginar se veían 8). Los demás capítulos y las demás temporadas están en la
 * ficha de la serie, así que la lista de capítulos ofrece ese salto: con un enlace
 * directo a un capítulo, si no, te quedabas encerrado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoScreenLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `el capitulo ofrece su serie y el boton lleva al formato`() {
        val capitulo = sampleItem(id = "ep-1", title = "Julio Iglesias Jr.").copy(
            formatId = "f1",
            formatTitle = "El Hormiguero",
            kind = ContentKind.EPISODE,
        )
        val capitulos = listOf(capitulo, sampleItem(id = "ep-2", title = "Otro capítulo"))
        var abierto: CatalogItem? = null
        rule.setContent {
            MaterialTheme {
                VideoContent(
                    state = VideoUiState(
                        item = capitulo,
                        chapters = capitulos,
                        facts = FichaFacts(),
                        isLoading = false,
                    ),
                    resume = null,
                    entryById = emptyMap(),
                    onBack = {},
                    onPlay = { _, _, _ -> },
                    onOpenItem = { abierto = it },
                    onShare = { _, _ -> },
                    onRetry = {},
                    onOpenTag = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Ver todos los capítulos").assertIsDisplayed()
        // La temporada del capítulo también se lista, con el que ves marcado.
        rule.onNodeWithText("Otro capítulo").assertIsDisplayed()
        rule.onNodeWithText("Ver todos los capítulos").performClick()
        rule.waitForIdle()

        assertEquals("tiene que abrir la serie", "f1", abierto?.id)
        assertEquals(ContentKind.FORMAT, abierto?.kind)
    }

    @Test
    fun `un video sin formato conocido no ofrece el salto`() {
        rule.setContent {
            MaterialTheme {
                VideoContent(
                    state = VideoUiState(
                        item = sampleItem(id = "v-1").copy(formatId = null),
                        chapters = listOf(sampleItem(id = "c-1")),
                        isLoading = false,
                    ),
                    resume = null,
                    entryById = emptyMap(),
                    onBack = {},
                    onPlay = { _, _, _ -> },
                    onOpenItem = {},
                    onShare = { _, _ -> },
                    onRetry = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Ver todos los capítulos").assertDoesNotExist()
    }
}
