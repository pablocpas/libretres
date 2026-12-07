package es.libretres.domain

import es.libretres.testing.sampleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Desde la ficha de un capítulo se puede subir a su serie.
 *
 * El capítulo publica el formato al que pertenece; sin usarlo, entrar por un enlace
 * directo a un capítulo dejaba al usuario sin manera de llegar a la serie.
 */
class ProgramEntryTest {
    @Test
    fun `un capitulo sabe cual es su serie`() {
        val capitulo = sampleItem(id = "ep-1", title = "Un capítulo").copy(
            formatId = "f1",
            formatTitle = "El Hormiguero",
        )
        val serie = capitulo.programEntry()

        assertEquals("f1", serie?.id)
        assertEquals("la identidad es el formato, no el capítulo", "f1", serie?.resourceId)
        assertEquals("El Hormiguero", serie?.title)
        assertEquals(ContentKind.FORMAT, serie?.kind)
    }

    @Test
    fun `sin formato conocido no se inventa una serie`() {
        assertNull(sampleItem(id = "suelto").copy(formatId = null).programEntry())
        assertNull(sampleItem(id = "vacio").copy(formatId = "  ").programEntry())
    }
}
