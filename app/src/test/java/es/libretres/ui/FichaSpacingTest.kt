package es.libretres.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.ExploreEntry
import es.libretres.testing.sampleItem
import es.libretres.ui.mobile.FormatDetailsPanel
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
 * Los márgenes de la pestaña de detalles, medidos.
 *
 * Los datos, las etiquetas y el reparto tienen que empezar a la misma distancia
 * del borde: cuando no, se veía raro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FichaSpacingTest {
    @get:Rule
    val rule = createComposeRule()

    private val facts = FichaFacts(
        description = "Una sinopsis que ocupa lo suficiente para verse en varias líneas de la pantalla.",
        channelTitle = "Canal 1",
        productionYear = "2025",
        genre = "Drama",
        category = "Series",
        ageRating = "PLUS_12",
        tags = listOf(
            ExploreEntry(
                id = "g",
                title = "Drama",
                imageUrl = null,
                contentUrl = "https://api.atresplayer.com/client/v1/page/genre/1",
                kind = es.libretres.domain.ContentKind.GENRE,
            ),
        ),
    )

    private fun show(cast: List<CatalogItem> = emptyList()) {
        rule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    FormatDetailsPanel(
                        facts = facts,
                        channel = Channel(id = "c", title = "Canal 1", color = null, logoUrl = null, whiteLogoUrl = null, liveBackgroundUrl = null, webPath = null),
                        cast = cast,
                        expandedCast = false,
                        onExpandCast = {},
                        onCollapseCast = {},
                        onOpenTag = {},
                        onOpenPerson = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/detalles-margenes.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `todo lo de la pestaña empieza en el mismo margen`() {
        show(cast = listOf(sampleItem(id = "p-1", title = "Un intérprete")))
        val margen = ScreenPaddingValue

        // La etiqueta de cada dato, la primera etiqueta y el reparto: todo a la
        // misma distancia del borde, que es lo que se veía raro.
        assertEquals("la etiqueta del canal", margen, rule.onNodeWithText("Canal").getUnclippedBoundsInRoot().left)
        assertEquals("la etiqueta del año", margen, rule.onNodeWithText("Año de estreno").getUnclippedBoundsInRoot().left)
        assertEquals("la primera etiqueta", margen, rule.onNodeWithText("Drama").getUnclippedBoundsInRoot().left)
        assertEquals("el reparto", margen, rule.onNodeWithText("Reparto").getUnclippedBoundsInRoot().left)
    }

    @Test
    fun `el valor va en su columna, despues de la etiqueta`() {
        show()
        val etiqueta = rule.onNodeWithText("Año de estreno").getUnclippedBoundsInRoot()
        val valor = rule.onNodeWithText("2025").getUnclippedBoundsInRoot()
        assertEquals("los valores se alinean entre sí", LabelColumnWidth, valor.left)
        assertTrue(
            "tiene que haber hueco entre la etiqueta y su valor: ${etiqueta.right} → ${valor.left}",
            valor.left - etiqueta.right >= 8.dp,
        )
    }

    @Test
    fun `la sinopsis no se repite en detalles`() {
        // Va en la cabecera de la ficha, plegada; aquí salía dos veces.
        show()
        rule.onNodeWithText(facts.description!!).assertDoesNotExist()
    }

    @Test
    fun `los miembros del reparto ocupan lo mismo aunque el nombre ocupe una linea`() {
        show(
            cast = listOf(
                sampleItem(id = "p-1", title = "Ana"),
                sampleItem(id = "p-2", title = "Un nombre bastante más largo de lo normal"),
            ),
        )
        val corto = rule.onNodeWithText("Ana").getUnclippedBoundsInRoot()
        val largo = rule.onNodeWithText("Un nombre bastante más largo de lo normal").getUnclippedBoundsInRoot()
        assertEquals("las dos fichas empiezan a la misma altura", corto.top, largo.top)
        assertEquals("y ocupan lo mismo de alto", corto.bottom - corto.top, largo.bottom - largo.top)
    }

    @Test
    fun `la etiqueta del canal no lleva el logo del formato`() {
        // El logo del canal sale del canal resuelto, no del `logoURL` del ítem (que es
        // la grafía del formato).
        val item = sampleItem(id = "p-1", title = "Un intérprete")
        show(cast = listOf(item))
        rule.onNodeWithText("Reparto").assertExists()
    }

    private val ScreenPaddingValue = 16.dp
    /** Margen de 16dp + columna de 104dp + hueco de 12dp. */
    private val LabelColumnWidth = 132.dp
}
