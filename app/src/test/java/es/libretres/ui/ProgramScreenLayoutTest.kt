package es.libretres.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import es.libretres.data.WatchEntry
import es.libretres.domain.ContentKind
import es.libretres.domain.FormatDetail
import es.libretres.domain.ImageCrop
import es.libretres.testing.sampleItem
import es.libretres.ui.mobile.ProgramContent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La ficha de una serie, dibujada de verdad en el JVM. Hay fallos de aspecto que no
 * se ven leyendo el código: el botón de al lado aplastado en cuatro líneas, o la
 * cabecera quedándose sin nada. Las capturas quedan en `app/build/screenshots/` para
 * poder mirarlas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgramScreenLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val episodes = (1..5).map { sampleItem(id = "ep-$it", title = "Episodio $it de la serie", formatId = "f1") }

    /** Lo que se sabía de la tarjeta cuando la ficha todavía no había cargado. */
    private val fromCard = FormatDetail(
        id = "f1",
        title = "Una serie muy larga de título para ver cómo parte",
        description = "Una sinopsis que ocupa unas cuantas líneas para ver cómo queda el bloque en la pantalla del móvil.",
        images = mapOf(ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN to "https://imagenes.atresplayer.com/atp/x/"),
        genre = "Drama",
        ageRating = "PLUS_16",
        channelTitle = "Canal 1",
    )

    private fun show(
        name: String,
        detail: FormatDetail,
        episodes: List<es.libretres.domain.CatalogItem> = this.episodes,
        suggestion: PlaySuggestion?,
    ) {
        rule.setContent {
            MaterialTheme {
                ProgramContent(
                    state = ProgramUiState(formatId = "f1", title = detail.title, detail = detail, episodes = episodes, isLoading = false),
                    entriesById = emptyMap(),
                    suggestion = suggestion,
                    onBack = {}, onPlay = { _, _ -> }, onOpenItem = {}, onShare = { _, _ -> },
                    onSelectSeason = {}, onLoadMore = {}, onRetry = {},
                    onRetrySection = {}, onOpenTag = {},
                )
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun watchEntry(item: es.libretres.domain.CatalogItem) =
        WatchEntry(item = item, positionMs = 300_000, durationMs = 600_000, updatedAtMillis = 1)

    @Test
    fun `continuar lleva al lado el icono de empezar de cero, sin aplastarse`() {
        show("continuar", fromCard, suggestion = PlaySuggestion.Continue(episodes[2], watchEntry(episodes[2])))

        // Un icono tonal, no un rótulo: el texto largo del botón principal lo dejaba
        // en cuatro líneas.
        val restart = rule.onNodeWithContentDescription("Desde el inicio").getUnclippedBoundsInRoot()
        val alto = restart.bottom - restart.top
        assertTrue("el botón de al lado no es un icono: alto=$alto", alto <= 48.dp)
        rule.onNodeWithContentDescription("Desde el inicio").assertIsDisplayed()
        // Y el progreso del capítulo a medias, debajo del botón.
        rule.onNodeWithText("Continuar · Episodio 3 de la serie").assertIsDisplayed()
    }

    @Test
    fun `la sinopsis va en la cabecera, plegada y alineada con el margen`() {
        val long = fromCard.copy(description = List(12) { fromCard.description!! }.joinToString(" "))
        show("sinopsis", long, suggestion = PlaySuggestion.Play(episodes.first()))

        // Se lee antes de decidir: en una pestaña obligaba a un toque de más.
        val parrafo = rule.onNodeWithText(long.description!!).getUnclippedBoundsInRoot()
        assertEquals("la sinopsis empieza en el margen", 16.dp, parrafo.left)
        val mas = rule.onNodeWithText("más").getUnclippedBoundsInRoot()
        assertEquals("el botón no puede quedar sangrado respecto al texto", parrafo.left, mas.left)
    }

    @Test
    fun `una sinopsis que cabe entera no ofrece más`() {
        show("sinopsis-corta", fromCard.copy(description = "Breve."), suggestion = PlaySuggestion.Play(episodes.first()))
        rule.onNodeWithText("Breve.").assertIsDisplayed()
        rule.onAllNodesWithText("más").assertCountEquals(0)
    }

    @Test
    fun `el titulo y la linea de datos estan en la cabecera`() {
        show("cabecera", fromCard, suggestion = PlaySuggestion.Play(episodes.first()))
        rule.onNodeWithText(fromCard.title).assertIsDisplayed()
        rule.onNodeWithText("Canal 1 · Drama · +16").assertIsDisplayed()
    }

    @Test
    fun `sin capitulos el motivo se ve sin desplazar`() {
        show("sin-capitulos", fromCard, episodes = emptyList(), suggestion = null)

        // El aviso no puede quedar debajo del pliegue: sería otro hueco sin explicar.
        rule.onNodeWithText("Todavía no hay capítulos disponibles").assertIsDisplayed()
        rule.onNodeWithText("Reintentar").assertIsDisplayed()
    }

    @Test
    fun `el trailer y los primeros minutos van bajo el boton principal`() {
        val clip = sampleItem(id = "t1", title = "", kind = ContentKind.VIDEO, formatId = null)
        show(
            "trailer",
            fromCard.copy(trailer = clip, firstMinutes = clip.copy(id = "m1")),
            suggestion = PlaySuggestion.Play(episodes.first()),
        )
        val play = rule.onNodeWithText("Reproducir · Episodio 1 de la serie").getUnclippedBoundsInRoot()
        val trailer = rule.onNodeWithText("Tráiler").getUnclippedBoundsInRoot()
        rule.onNodeWithText("Primeros minutos").assertIsDisplayed()
        assertTrue("las pastillas van debajo del botón", trailer.top >= play.bottom)
    }

    @Test
    fun `una serie normal se ve entera`() {
        show("serie", fromCard, suggestion = PlaySuggestion.Play(episodes.first()))
        rule.onNodeWithText("Episodio 1 de la serie").assertIsDisplayed()
    }
}
