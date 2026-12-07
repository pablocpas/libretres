package es.libretres.data

import es.libretres.domain.CatalogItem
import es.libretres.ui.fichaTitle
import es.libretres.ui.programTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Campos del DTO real de fila (`RowItemDTO`) que la app representa. Se comprueban
 * con la forma exacta que publica la API, para que el modelo no se quede corto en
 * silencio, como pasó con las pegatinas editoriales o el progreso.
 */
class RowItemFieldsTest {
    private val parser = AtresplayerJsonParser()

    /** Campos extra del ítem, ya en JSON: `item("hideTextRow" to "true")`. */
    private fun item(vararg fields: Pair<String, String>, kind: String = "FORMAT"): CatalogItem {
        val extra = fields.joinToString(separator = "") { (key, value) -> ",\"$key\":$value" }
        val json = "{\"itemRows\":[{\"title\":\"x\",\"type\":\"$kind\",\"contentId\":\"1\"," +
            "\"link\":{\"href\":\"https://api.atresplayer.com/client/v1/page/format/9\"," +
            "\"pageType\":\"$kind\"}$extra}]}"
        return parser.parseModule(json).items.single()
    }

    @Test
    fun `el flag del item se guarda y solo decide junto al de su fila`() {
        val parsed = item("hideTextRow" to "true")
        assertTrue("el ítem lo publica", parsed.hideTextRow)
        // Ocultar el texto es cosa de dos: el ítem y su fila (`useHideTextRow`).
        assertFalse("el ítem por su cuenta no oculta nada", parsed.hideText)
        assertFalse(item().hideTextRow)
        assertFalse(item().hideText)
    }

    @Test
    fun `tagType y la pegatina de los ultimos siete dias se representan`() {
        val parsed = item("tagType" to "\"ORIGINAL\"", "stickerU7D" to "\"Emitido en TV\"")
        assertEquals("ORIGINAL", parsed.tagType)
        assertEquals("Emitido en TV", parsed.sticker)
    }

    @Test
    fun `un podcast sin video es audio y el vertical se distingue`() {
        assertTrue(item("audio" to "true").isAudio)
        assertTrue(item("podcast" to "true", "videoPodcast" to "false").isAudio)
        assertFalse("un videopodcast no es solo audio", item("podcast" to "true", "videoPodcast" to "true").isAudio)
        // En las filas, lo vertical se descarta (ver UnrepresentedFieldsTest); la ficha
        // de un enlace directo sigue sabiendo que lo es, para el reproductor.
        val page = """{"id":"9","title":"x","pageType":"EPISODE","vertical":true,""" +
            """"self":{"href":"https://api.atresplayer.com/client/v1/page/episode/9"}}"""
        assertTrue(parser.parsePageDetail(page).item.isVertical)
    }

    @Test
    fun `el progreso de la API se acota y el cero no cuenta`() {
        assertEquals(0.42f, item("progress" to "0.42").progress!!, 0.001f)
        assertEquals("un valor fuera de rango se recorta", 1f, item("progress" to "3.0").progress!!, 0.001f)
        assertNull(item("progress" to "0").progress)
    }

    @Test
    fun `productionYear y seasonEpNumber se representan`() {
        val parsed = item("productionYear" to "\"2013\"", "seasonEpNumber" to "\"T1 E8\"")
        assertEquals("2013", parsed.productionYear)
        assertEquals("T1 E8", parsed.seasonEpNumber)
    }

    @Test
    fun `el formato se lee en las dos grafias que publica la API`() {
        assertEquals("abc", item("formatId" to "\"abc\"").formatId)
        assertEquals("abc", item("formatID" to "\"abc\"").formatId)
    }

    @Test
    fun `el programa de un episodio sale de su subTitle`() {
        // `linkFormat` casi nunca trae título: el programa está en `subTitle`.
        val episodio = item("subTitle" to "\"El Hormiguero\"", kind = "EPISODE")
        assertEquals("El Hormiguero", episodio.formatTitle)
        assertEquals("El Hormiguero", episodio.programTitle)
        assertEquals("El Hormiguero", episodio.fichaTitle)
    }

    @Test
    fun `solo los episodios y los clips tienen programa`() {
        // Un formato con subTitle no convierte ese texto en "programa".
        val formato = item("subTitle" to "\"Algo\"")
        assertEquals(null, formato.formatTitle)
        assertEquals("x", formato.fichaTitle)
    }

    @Test
    fun `la presentacion declarada de una coleccion se guarda`() {
        assertEquals("ROW", item("aggregatorType" to "\"ROW\"").aggregatorType)
    }
}
