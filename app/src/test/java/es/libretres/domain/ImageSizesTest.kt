package es.libretres.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Invariantes de las imágenes, que son las que hacían que se vieran tarjetas
 * vacías y pósters con el título cortado.
 *
 * Comprobado contra `imagenes.atresplayer.com`: solo sirve las medidas de
 * [ImageSizes.SERVED] (cualquier otra responde 503) y recorta a la proporción que
 * se le pide.
 */
class ImageSizesTest {
    private val item = CatalogItem(
        id = "x",
        title = "x",
        images = mapOf(
            ImageCrop.HORIZONTAL to "https://imagenes.atresplayer.com/a/",
            ImageCrop.HORIZONTAL_CLEAN to "https://imagenes.atresplayer.com/b/",
            ImageCrop.VERTICAL to "https://imagenes.atresplayer.com/c/",
            ImageCrop.VERTICAL_CLEAN to "https://imagenes.atresplayer.com/d/",
            ImageCrop.SQUARE to "https://imagenes.atresplayer.com/e/",
        ),
    )

    private fun sizeOf(url: String): String = url.substringAfterLast('/').removeSuffix(".jpg")

    private fun aspect(size: String): Float {
        val (w, h) = size.split("x").map { it.toInt() }
        return w.toFloat() / h
    }

    @Test
    fun `todas las medidas que pide la app las sirve el servidor`() {
        // `960x540` no existe y devolvía 503: la tarjeta salía vacía.
        val usadas = listOf(
            ImageSizes.HERO, ImageSizes.LANDSCAPE, ImageSizes.LANDSCAPE_LARGE,
            ImageSizes.POSTER, ImageSizes.POSTER_LARGE, ImageSizes.SQUARE, ImageSizes.CHARACTER,
        )
        usadas.forEach { size ->
            assertTrue("la medida $size no está entre las que sirve el servidor", size in ImageSizes.SERVED)
        }
    }

    @Test
    fun `la proporcion pedida coincide con la de la tarjeta`() {
        // El servidor recorta a la proporción pedida y la tarjeta vuelve a recortar:
        // si no coinciden se pierde contenido por los lados.
        RowLayout.entries.filter { it != RowLayout.NONE }.forEach { layout ->
            RowSize.entries.forEach { size ->
                val url = item.imageFor(layout, size) ?: return@forEach
                val requested = aspect(sizeOf(url))
                val card = layout.aspectRatio
                assertEquals(
                    "$layout/$size pide ${sizeOf(url)} ($requested) para una tarjeta de $card",
                    card.toDouble(),
                    requested.toDouble(),
                    0.02,
                )
            }
        }
    }

    @Test
    fun `la portada inmersiva y el carrusel comparten proporcion 16 9`() {
        assertEquals(RowLayout.HERO.aspectRatio, RowLayout.LANDSCAPE.aspectRatio, 0.001f)
        assertEquals(16f / 9f, RowLayout.HERO.aspectRatio, 0.001f)
    }

    @Test
    fun `sin el recorte que pide la presentacion se usa el que haya`() {
        // Un ítem con solo imagen vertical debe seguir pintando algo en una fila apaisada.
        val soloVertical = CatalogItem(
            id = "x",
            title = "x",
            images = mapOf(ImageCrop.VERTICAL to "https://imagenes.atresplayer.com/c/"),
        )
        assertEquals("https://imagenes.atresplayer.com/c/480x270.jpg", soloVertical.imageFor(RowLayout.LANDSCAPE))
    }

    @Test
    fun `sin imagenes no hay url`() {
        val vacio = CatalogItem(id = "x", title = "x")
        RowLayout.entries.forEach { layout ->
            assertEquals(null, vacio.imageFor(layout, RowSize.L))
        }
    }
}
