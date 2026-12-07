package es.libretres.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import es.libretres.domain.ContentKind
import es.libretres.domain.ExploreEntry
import es.libretres.testing.sampleItem
import es.libretres.ui.theme.LibreTresTvTheme
import es.libretres.ui.tv.TvDetailsActions
import es.libretres.ui.tv.TvDetailsHeaderText
import es.libretres.ui.tv.TvDetailsScaffold
import es.libretres.ui.tv.tvDetailsPanel
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La ficha de TV, común a programa y vídeo, dibujada en el JVM a 1080p. La captura
 * queda en `app/build/screenshots/` para poder mirarla.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvDetailsLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val facts = FichaFacts(
        description = "Sinopsis.",
        channelTitle = "Antena 3",
        genre = "Drama",
        productionYear = "2024",
        ageRating = "PLUS_16",
        languages = listOf("VE", "SUBTITLES"),
        tags = listOf(ExploreEntry(id = "drama", title = "Drama", imageUrl = null, contentUrl = "https://api.atresplayer.com/client/v1/row/drama", kind = ContentKind.GENRE)),
    )

    private fun show(name: String, facts: FichaFacts, cast: List<es.libretres.domain.CatalogItem>) {
        rule.setContent {
            LibreTresTvTheme {
                TvDetailsScaffold(
                    backdrop = null,
                    header = {
                        TvDetailsHeaderText(
                            title = "Una serie",
                            meta = "Antena 3 · Drama · 2024",
                            claim = "Nuevo capítulo cada lunes",
                            synopsis = "Una sinopsis de unas cuantas palabras.",
                        )
                        TvDetailsActions { Button(onClick = {}) { Text("Reproducir") } }
                    },
                ) {
                    tvDetailsPanel(facts, channel = null, cast = cast, onOpenTag = {}, onOpenPerson = {})
                }
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `la cabecera y los detalles salen de los mismos datos que en el movil`() {
        show("tv-ficha", facts, cast = listOf(sampleItem(id = "p1", title = "Personaje", kind = ContentKind.UNKNOWN)))
        rule.onNodeWithText("Una serie").assertIsDisplayed()
        rule.onNodeWithText("Nuevo capítulo cada lunes").assertIsDisplayed()
        rule.onNodeWithText("Reproducir").assertIsDisplayed()
        rule.onNodeWithText("Versión española · Subtítulos").assertExists()
        rule.onNodeWithText("Personaje").assertExists()
        // El género ya va en las etiquetas: no se lee dos veces.
        rule.onAllNodesWithText("Género").assertCountEquals(0)
    }

    @Test
    fun `solo con reparto no sale un titulo de detalles vacio`() {
        show("tv-ficha-reparto", FichaFacts(description = "Solo sinopsis."), cast = listOf(sampleItem(id = "p1", title = "Personaje")))
        rule.onAllNodesWithText("Detalles").assertCountEquals(0)
        rule.onNodeWithText("Reparto").assertExists()
    }
}
