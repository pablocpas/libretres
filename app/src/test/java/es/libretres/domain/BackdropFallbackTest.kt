package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La cabecera de una ficha busca un fondo entre varios recortes. Un formato puede
 * no publicar ninguno horizontal, así que el vertical también vale: sin respaldo, la
 * cabecera se queda en negro y parece un error.
 */
class BackdropFallbackTest {
    private fun format(vararg crops: ImageCrop) = FormatDetail(
        id = "f1",
        title = "Una serie",
        description = null,
        images = crops.associateWith { "https://imagenes.atresplayer.com/atp/x/" },
    )

    @Test
    fun `prefiere el recorte que deja hueco al texto`() {
        val detail = format(ImageCrop.VERTICAL, ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN)
        val esperado = detail.images.getValue(ImageCrop.HORIZONTAL_CLEAN_LEFT_MARGIN) + ImageSizes.HERO + ".jpg"
        assertEquals(esperado, detail.backdropUrl())
    }

    @Test
    fun `un formato solo vertical sigue teniendo cabecera`() {
        assertTrue(format(ImageCrop.VERTICAL).backdropUrl() != null)
        assertTrue(format(ImageCrop.VERTICAL_CLEAN_ALTERNATE).backdropUrl() != null)
        assertTrue(format(ImageCrop.SQUARE).backdropUrl() != null)
    }

    @Test
    fun `sin ninguna imagen no se inventa una direccion`() {
        assertNull(format().backdropUrl())
    }
}
