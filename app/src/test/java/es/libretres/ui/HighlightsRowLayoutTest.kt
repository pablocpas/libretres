package es.libretres.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import es.libretres.data.AtresplayerJsonParser
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.mobile.ContentCard
import es.libretres.testing.ApiFixtures
import es.libretres.ui.mobile.SectionRow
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
 * "Capítulos destacados" con la respuesta real de la API: había tarjetas sin título
 * entre otras que sí lo llevaban, porque se miraba el `hideTextRow` del ítem sin
 * mirar el `useHideTextRow` de su fila. Aquí se dibuja y se comprueba que se ve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HighlightsRowLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val parser = AtresplayerJsonParser()

    private fun row(name: String) = parser.parseModule(ApiFixtures.text(name)).items

    /** La captura del caso que fallaba: su fila no lo pide y algún ítem sí. */
    private fun filaQueNoLoPide(): String = ApiFixtures.rows().first { nombre ->
        !ApiFixtures.rowHidesText(nombre) && row(nombre).any { it.hideTextRow }
    }

    /** La captura contraria: la fila sí lo pide. */
    private fun filaQueSiLoPide(): String? = ApiFixtures.rows()
        .firstOrNull { ApiFixtures.rowHidesText(it) && row(it).any { it.hideTextRow } }

    @Test
    fun `la tarjeta que dice ocultar el texto lo enseña si su fila no lo pide`() {
        val items = row(filaQueNoLoPide())
        val tarjeta = items.first { it.hideTextRow }
        assertTrue("y aun así tiene que verse", !tarjeta.hideText)
        assertTrue("la fila no esconde ninguna tarjeta", items.none { it.hideText })

        rule.setContent {
            MaterialTheme {
                // La tarjeta del fallo, la primera para que se dibuje (la fila es perezosa).
                val otras = items.filter { it.title != tarjeta.title }.take(2)
                SectionRow(title = "Capítulos destacados", items = listOf(tarjeta) + otras, onSeeAll = null) { _, item ->
                    ContentCard(item = item, layout = RowLayout.LANDSCAPE, size = RowSize.XL, onClick = {})
                }
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/destacados.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        rule.onAllNodesWithText(tarjeta.title).onFirst().assertIsDisplayed()
    }

    @Test
    fun `si la fila lo pide, la tarjeta se queda sin titulo`() {
        val items = row(filaQueSiLoPide() ?: return)
        val conTexto = items.filter { it.hideText }
        assertTrue("la fixture debería traer tarjetas sin texto", conTexto.isNotEmpty())
        assertTrue("y otras con texto, como en la app", items.any { !it.hideText })

        rule.setContent {
            MaterialTheme {
                SectionRow(title = "Destacados", items = items.take(3), onSeeAll = null) { _, item ->
                    ContentCard(item = item, layout = RowLayout.LANDSCAPE, size = RowSize.XL, onClick = {})
                }
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/destacados-sin-texto.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Aquí la API sí pide ocultarlo: la tarjeta se queda sin título a propósito.
        val escondido = conTexto.first()
        rule.onNodeWithText(escondido.title).assertDoesNotExist()
    }
}
