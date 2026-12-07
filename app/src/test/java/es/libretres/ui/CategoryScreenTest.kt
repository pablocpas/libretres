package es.libretres.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import es.libretres.domain.ContentKind
import es.libretres.domain.HomeRow
import es.libretres.domain.RowLayout
import es.libretres.domain.SortOrder
import es.libretres.testing.sampleItem
import es.libretres.ui.mobile.PortadaContent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Una categoría en el móvil: su nombre, el orden a la vista y la rejilla debajo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CategoryScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val row = HomeRow(
        id = 0, title = "Series", type = "FORMAT", layout = RowLayout.POSTER,
        contentUrl = "https://api.atresplayer.com/client/v1/row/search?sectionCategory=true",
        sortable = true, defaultSort = SortOrder.POPULAR,
    )

    @Test
    fun `la categoria lleva su nombre y el orden encima de la rejilla`() {
        val items = (1..6).map { sampleItem(id = "f$it", title = "Serie $it", kind = ContentKind.FORMAT) }
        val chosen = mutableListOf<SortOrder>()
        rule.setContent {
            MaterialTheme {
                PortadaContent(
                    state = PortadaUiState(
                        title = "atresplayer Series",
                        gridRow = row,
                        sections = listOf(HomeSection(row, SectionState.Loaded(items, isStale = false))),
                        isLoading = false,
                    ),
                    resumable = emptyList(),
                    title = "Series",
                    onBack = {},
                    onOpenItem = {}, onOpenRow = { _, _, _, _ -> }, onOpenLive = { _, _ -> },
                    onRetrySection = {}, onRetry = {},
                    onSort = { chosen += it },
                )
            }
        }
        rule.waitForIdle()
        File("build/screenshots").mkdirs()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots/categoria.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        rule.onNodeWithText("Series").assertIsDisplayed()
        rule.onNodeWithText("Más vistos").assertIsSelected()
        rule.onNodeWithText("Últimos").assertIsNotSelected()
        rule.onNodeWithText("Serie 1").assertIsDisplayed()
        rule.onNodeWithText("A-Z").performClick()
        assertEquals(listOf(SortOrder.AZ), chosen)
    }
}
