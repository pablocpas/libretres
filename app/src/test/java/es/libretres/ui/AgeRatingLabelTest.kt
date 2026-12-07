package es.libretres.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cómo se enseña lo que la API publica en crudo. */
class AgeRatingLabelTest {
    @Test
    fun `los codigos de la API se traducen a algo legible`() {
        // "PLUS_12" tal cual en la ficha quedaba raro: es la edad mínima recomendada.
        assertEquals("+12", "PLUS_12".ageRatingLabel())
        assertEquals("+7", "PLUS_7".ageRatingLabel())
        assertEquals("+16", "PLUS_16".ageRatingLabel())
        assertEquals("+18", "PLUS_18".ageRatingLabel())
    }

    @Test
    fun `el resto de codigos se respetan`() {
        assertEquals("TP", "TP".ageRatingLabel())
        assertEquals("X", "X".ageRatingLabel())
        assertEquals("X", "PLUS_X".ageRatingLabel())
    }

    @Test
    fun `sin calificar e infantil, como en la app oficial`() {
        assertEquals("SC", "SIN".ageRatingLabel())
        assertEquals("TP", "ERI".ageRatingLabel())
    }

    @Test
    fun `un valor nuevo se enseña tal cual en vez de tragarselo`() {
        assertEquals("LO_QUE_SEA", "LO_QUE_SEA".ageRatingLabel())
        assertEquals("pegui", "pegui".ageRatingLabel())
    }

    @Test
    fun `no le afectan las mayusculas ni los espacios del codigo`() {
        assertEquals("+12", "plus_12".ageRatingLabel())
    }
}
