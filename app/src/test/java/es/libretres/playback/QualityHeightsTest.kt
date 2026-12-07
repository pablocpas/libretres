package es.libretres.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Un caso con la calidad máxima en un códec (AV1) y el resto en otro (AVC), en
 * grupos distintos: un aparato sin AV1 por hardware reproduce AVC; uno con AV1, el 1080p.
 */
class QualityHeightsTest {
    @Test
    fun `sin AV1 por hardware el menú no ofrece el 1080p que solo existe en AV1`() {
        val (heights, ceiling) = qualityHeights(listOf(av1(playing = false), avc(playing = true)), userCapped = false, knownCeiling = null)
        assertEquals(listOf(720, 576, 360), heights)
        assertEquals(720, ceiling)
    }

    @Test
    fun `con AV1 sonando también se ofrecen las alturas AVC inferiores`() {
        val (heights, ceiling) = qualityHeights(listOf(av1(playing = true), avc(playing = false)), userCapped = false, knownCeiling = null)
        assertEquals(listOf(1080, 720, 576, 360), heights)
        assertEquals(1080, ceiling)
    }

    @Test
    fun `con un tope puesto se conserva el techo medido en automático`() {
        val (heights, ceiling) = qualityHeights(listOf(av1(playing = false), avc(playing = true)), userCapped = true, knownCeiling = 1080)
        assertEquals(listOf(1080, 720, 576, 360), heights)
        assertEquals(1080, ceiling)
    }

    @Test
    fun `sin techo medido un tope usa lo que suena`() {
        val (heights, _) = qualityHeights(listOf(av1(playing = false), avc(playing = true)), userCapped = true, knownCeiling = null)
        assertEquals(listOf(720, 576, 360), heights)
    }

    @Test
    fun `si aún no suena nada no hay opciones`() {
        assertEquals(emptyList<Int>() to null, qualityHeights(listOf(av1(false), avc(false)), userCapped = false, knownCeiling = null))
    }

    private fun av1(playing: Boolean) = VideoGroup(listOf(1080), playing)
    private fun avc(playing: Boolean) = VideoGroup(listOf(720, 576, 360), playing)
}
