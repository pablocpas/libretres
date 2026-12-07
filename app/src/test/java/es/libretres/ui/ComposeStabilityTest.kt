package es.libretres.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ¿Hacen falta `@Immutable` y memorizar los lambdas a mano?
 *
 * La guía pide anotar los modelos con listas y envolver con `remember` los lambdas
 * que se pasan a los hijos, para que Compose no recompponga de más. Desde el
 * compilador de Compose que viene con Kotlin 2.x, **strong skipping** está activo por
 * defecto: compara los parámetros inestables por **instancia** y memoriza los lambdas
 * solo.
 *
 * Este test lo **mide** en vez de darlo por hecho: un hijo recibe un modelo sin
 * anotar (con una lista dentro) y un lambda nuevo en cada recomposición del padre. Si
 * el saltado fuerte funciona, el hijo no vuelve a componerse; si alguien lo desactiva,
 * este test falla y habrá que anotar y memorizar a mano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h807dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeStabilityTest {
    @get:Rule
    val rule = createComposeRule()

    /** Modelo sin anotar y con una lista: lo que Compose considera inestable. */
    internal data class SinAnotar(val titulo: String, val etiquetas: List<String>)

    /** Contador estable: guardarlo en una caja fija deja que el lambda se memorice. */
    private class Caja {
        var veces = 0
    }

    @Test
    fun `un modelo sin anotar y con lista no recompone al hijo si no cambia`() {
        val caja = Caja()
        rule.setContent {
            MaterialTheme {
                var tick by remember { mutableIntStateOf(0) }
                // Misma instancia en cada recomposición del padre.
                val modelo = remember { SinAnotar("Una serie", listOf("Drama")) }
                val cajaRecordada = remember { caja }
                Hijo(modelo) { cajaRecordada.veces++ }
                Text("latido $tick", modifier = Modifier.testTag("latido").clickable { tick++ })
            }
        }
        rule.waitForIdle()
        assertEquals("el hijo se compone una vez al principio", 1, caja.veces)

        rule.onNodeWithTag("latido").performClick()
        rule.waitForIdle()

        assertEquals(
            "el hijo se recompuso aunque ni su modelo ni su lambda cambiaron: " +
                "o no hay strong skipping, o este modelo necesita @Immutable",
            1,
            caja.veces,
        )
    }
}

/** Se cuenta cada vez que se compone: `SideEffect` corre tras cada composición válida. */
@Composable
private fun Hijo(modelo: ComposeStabilityTest.SinAnotar, alComponer: () -> Unit) {
    SideEffect { alComponer() }
    Text(modelo.titulo)
}
