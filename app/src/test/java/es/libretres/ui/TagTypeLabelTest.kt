package es.libretres.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Las pegatinas editoriales de la API (`tagType`) se enseñan como en la app oficial.
 * Un valor nuevo no desaparece: se enseña capitalizado.
 */
class TagTypeLabelTest {
    @Test
    fun `los valores conocidos se traducen`() {
        assertEquals("Original", "ORIGINAL".tagTypeLabel())
        assertEquals("Exclusivo", "EXCLUSIVE".tagTypeLabel())
        assertEquals("Novedad", "NOVELTY".tagTypeLabel())
        assertEquals("Preestreno", "PREVIEW".tagTypeLabel())
    }

    @Test
    fun `un valor nuevo se enseña en vez de desaparecer`() {
        assertEquals("Lo que sea", "LO_QUE_SEA".tagTypeLabel())
    }
}
