package es.libretres.data

import es.libretres.testing.ApiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El texto de una tarjeta se oculta sólo si lo piden **la fila y el ítem**.
 *
 * La app oficial lo resuelve con un AND (`ItemRowMapperImpl`: `z4 && itemFlag`, y
 * `z4` es el `useHideTextRow` de la fila). Mirando sólo el ítem, "Capítulos
 * destacados" se quedaba con dos tarjetas sin título entre otras que sí lo llevaban.
 *
 * Se afirman propiedades sobre las respuestas guardadas, no títulos concretos: si se
 * refrescan las capturas, esto sigue comprobando lo mismo.
 */
class HideTextRowTest {
    private val parser = AtresplayerJsonParser()

    private fun items(nombre: String) = parser.parseModule(ApiFixtures.text(nombre)).items

    @Test
    fun `el texto se oculta exactamente cuando lo piden la fila y el item`() {
        var ocultos = 0
        for (nombre in ApiFixtures.rows()) {
            val pideLaFila = ApiFixtures.rowHidesText(nombre)
            for (item in items(nombre)) {
                assertEquals(
                    "$nombre · '${item.title}': el ítem pide ${item.hideTextRow} y la fila $pideLaFila",
                    pideLaFila && item.hideTextRow,
                    item.hideText,
                )
                if (item.hideText) ocultos++
            }
        }
        assertTrue("ninguna captura ejercita el caso de ocultar el texto", ocultos > 0)
    }

    @Test
    fun `hay capturas de los dos lados de la regla`() {
        // Sin una fila que lo pida, otra que no, y un ítem con el flag, la regla no se
        // estaría probando: es el caso que se rompió.
        val filas = ApiFixtures.rows()
        assertTrue("falta una captura con `useHideTextRow: true`", filas.any { ApiFixtures.rowHidesText(it) })
        assertTrue("falta una captura con `useHideTextRow: false`", filas.any { !ApiFixtures.rowHidesText(it) })
        assertTrue(
            "falta una captura donde el ítem pida ocultarlo y su fila no",
            filas.any { fila -> !ApiFixtures.rowHidesText(fila) && items(fila).any { it.hideTextRow } },
        )
    }

    @Test
    fun `el rotulo de la fila se representa`() {
        // `hideTitle` va en la fila de la página, no en el contenido de la fila.
        val pagina = """{"rows":[{"id":"1","type":"HIGHLIGHT","title":"Una fila",""" +
            """"hideTitle":true,"useHideTextRow":false,"rowSize":"XL",""" +
            """"href":"https://api.atresplayer.com/client/v1/row/1"}]}"""
        val fila = parser.parseFeed(pagina).rows.single()
        assertTrue("la API pide no rotular esta fila", fila.hideTitle)
    }
}
