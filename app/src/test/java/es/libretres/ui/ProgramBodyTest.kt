package es.libretres.ui

import es.libretres.data.WatchHistory
import es.libretres.domain.FormatDetail
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El cuerpo de la ficha de un formato. El caso que fallaba: la ficha carga, los
 * capítulos no llegan, y la pantalla se quedaba con la cabecera, el botón de
 * continuar y **nada debajo** que explicara el hueco.
 */
class ProgramBodyTest {
    private val detail = FormatDetail(id = "f1", title = "Una serie")

    private fun state(
        detail: FormatDetail?,
        episodes: List<es.libretres.domain.CatalogItem> = emptyList(),
        isLoading: Boolean = false,
        error: LoadError? = null,
    ) = ProgramUiState(
        formatId = "f1",
        title = "Una serie",
        detail = detail,
        episodes = episodes,
        isLoading = isLoading,
        error = error,
    )

    @Test
    fun `mientras carga lo primero no hay nada que enseñar`() {
        assertEquals(ProgramBody.Loading, programBody(state(detail = null, isLoading = true)))
    }

    @Test
    fun `con capitulos se enseña la lista`() {
        val body = programBody(state(detail = detail, episodes = listOf(es.libretres.testing.sampleItem())))
        assertEquals(ProgramBody.Episodes, body)
    }

    @Test
    fun `sin capitulos se explica el hueco en vez de dejarlo vacio`() {
        val body = programBody(state(detail = detail))
        assertTrue("$body", body is ProgramBody.NoEpisodes)
        assertEquals(null, (body as ProgramBody.NoEpisodes).error)
    }

    @Test
    fun `si los capitulos fallan se dice por que, con reintento`() {
        val body = programBody(state(detail = detail, error = LoadError.Offline))
        assertTrue("$body", body is ProgramBody.NoEpisodes)
        assertEquals(LoadError.Offline, (body as ProgramBody.NoEpisodes).error)
    }

    @Test
    fun `una pelicula no se lista a si misma`() {
        // Publica su propio vídeo como único "episodio", marcado `monoChapter` y del
        // mismo formato: listarlo parecía una carpeta con dos niveles.
        val pelicula = es.libretres.testing.sampleItem(id = "pelicula", formatId = "f1")
            .copy(monoChapter = true, title = "Una película")
        val body = programBody(state(detail = detail, episodes = listOf(pelicula)))

        assertEquals(ProgramBody.SingleVideo, body)
        // El vídeo sigue en la lista: es lo que reproduce el botón de la cabecera.
        assertTrue(
            "una película sin historial se quedaría sin botón de reproducir",
            suggestPlay(history = es.libretres.data.WatchHistory(file = File("/dev/null"), nowMillis = { 0L }), formatId = "f1", episodes = listOf(pelicula)) is PlaySuggestion.Play,
        )
    }

    @Test
    fun `un capitulo suelto que no es la propia ficha si se lista`() {
        val capitulo = es.libretres.testing.sampleItem(id = "ep-1", formatId = "f1")
        assertEquals(ProgramBody.Episodes, programBody(state(detail = detail, episodes = listOf(capitulo))))

        // Y un `monoChapter` de otro formato no es el vídeo de esta ficha.
        val ajeno = es.libretres.testing.sampleItem(id = "otro", formatId = "f2").copy(monoChapter = true)
        assertEquals(ProgramBody.Episodes, programBody(state(detail = detail, episodes = listOf(ajeno))))
    }

    @Test
    fun `si no se pudo cargar ni la ficha no se enseña cabecera`() {
        val body = programBody(state(detail = null, error = LoadError.Timeout))
        assertTrue("$body", body is ProgramBody.Failed)
        assertEquals(LoadError.Timeout, (body as ProgramBody.Failed).error)
    }
}
