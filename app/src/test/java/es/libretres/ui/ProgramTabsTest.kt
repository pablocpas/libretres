package es.libretres.ui

import es.libretres.R
import es.libretres.domain.ContentKind
import es.libretres.domain.FormatDetail
import es.libretres.domain.HomeRow
import es.libretres.domain.RowLayout
import es.libretres.testing.sampleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Qué pestañas lleva la ficha y en qué orden.
 *
 * Material 3: agrupan contenido del mismo nivel, con un solo juego basta la fila
 * primaria, y a partir de cinco hay que pasar a desplazables. Aquí son cuatro como
 * mucho, y sólo se enseñan las que tienen algo.
 */
class ProgramTabsTest {
    private val detail = FormatDetail(id = "f1", title = "Una serie", channelTitle = "Canal 1")

    private fun section(type: String, layout: RowLayout, items: List<es.libretres.domain.CatalogItem> = listOf(sampleItem())) =
        HomeSection(
            row = HomeRow(id = type.hashCode(), title = "Una fila", type = type, layout = layout),
            state = SectionState.Loaded(items, isStale = false),
        )

    private fun state(
        detail: FormatDetail? = this.detail,
        episodes: List<es.libretres.domain.CatalogItem> = listOf(sampleItem()),
        related: List<HomeSection> = emptyList(),
    ) = ProgramUiState(formatId = "f1", title = "Una serie", detail = detail, episodes = episodes, related = related, isLoading = false)

    @Test
    fun `una serie con de todo enseña tres, en orden`() {
        val tabs = programTabs(
            body = ProgramBody.Episodes,
            state = state(related = listOf(section("VIDEO", RowLayout.LANDSCAPE), section("FACES", RowLayout.SQUARE))),
        )
        assertEquals(listOf(ProgramTab.EPISODES, ProgramTab.MORE_VIDEOS, ProgramTab.DETAILS), tabs)
        assertTrue("no caben más de cuatro pestañas fijas", tabs.size <= MAX_TABS)
    }

    @Test
    fun `el reparto no es una pestaña, va dentro de detalles`() {
        // Separarlo obligaba a un toque de más para ver quién sale, justo lo que se
        // consulta después de leer la sinopsis.
        val conReparto = state(related = listOf(section("FACES", RowLayout.SQUARE)))
        assertFalse(
            "el reparto no lleva pestaña propia",
            ProgramTab.entries.any { it.name == "CAST" } &&
                programTabs(ProgramBody.Episodes, conReparto).any { it.name == "CAST" },
        )
        assertEquals(
            "pero sí está disponible para la pestaña de detalles",
            1,
            conReparto.related.castItems().size,
        )
    }

    @Test
    fun `una fila aun en carga no abre la pestaña de mas videos`() {
        // Si se contaba, la pestaña salía y, al volver la fila vacía, se quitaba:
        // un parpadeo al abrir cada película. Las pestañas aparecen, nunca se van.
        val cargando = HomeSection(
            row = HomeRow(id = 1, title = "Clips", type = "VIDEO", layout = RowLayout.LANDSCAPE),
            state = SectionState.Loading,
        )
        val tabs = programTabs(body = ProgramBody.Episodes, state = state(related = listOf(cargando)))
        assertFalse(ProgramTab.MORE_VIDEOS in tabs)
        // Una fila que falló sí: la pestaña es donde está su reintento.
        val fallida = cargando.copy(state = SectionState.Failed(LoadError.Offline))
        assertTrue(ProgramTab.MORE_VIDEOS in programTabs(ProgramBody.Episodes, state(related = listOf(fallida))))
    }

    @Test
    fun `una pelicula no tiene pestaña de capitulos`() {
        // Su vídeo ya está en la cabecera, con su botón de reproducir.
        val tabs = programTabs(
            body = ProgramBody.SingleVideo,
            state = state(episodes = emptyList(), related = listOf(section("VIDEO", RowLayout.LANDSCAPE))),
        )
        assertFalse(ProgramTab.EPISODES in tabs)
        assertTrue(ProgramTab.MORE_VIDEOS in tabs)
        assertTrue("detalles siempre tiene algo que contar", ProgramTab.DETAILS in tabs)
    }

    @Test
    fun `sin capitulos la pestaña sigue, que es donde se explica`() {
        val tabs = programTabs(body = ProgramBody.NoEpisodes(null), state = state(episodes = emptyList()))
        assertEquals("los capítulos van primeros: es lo que se viene a ver", ProgramTab.EPISODES, tabs.first())
    }

    @Test
    fun `una pestaña sin contenido no se enseña`() {
        val tabs = programTabs(body = ProgramBody.Episodes, state = state(detail = null, related = emptyList()))
        assertEquals(listOf(ProgramTab.EPISODES), tabs)
    }

    @Test
    fun `la edad se enseña como etiqueta, no como codigo`() {
        val facts = FichaFacts(ageRating = "PLUS_12")
        assertEquals(listOf(R.string.detail_age to "+12"), facts.rows)
    }

    @Test
    fun `el genero no se repite si ya está en las etiquetas`() {
        val genero = es.libretres.domain.ExploreEntry(
            id = "g",
            title = "Drama",
            imageUrl = null,
            contentUrl = "https://api.atresplayer.com/client/v1/page/genre/1",
            kind = ContentKind.GENRE,
        )
        val conEtiquetas = FichaFacts(genre = "Drama", category = "Series", tags = listOf(genero))
        assertFalse("el género ya son las etiquetas", conEtiquetas.rows.any { it.first == R.string.detail_genre })
        assertTrue(conEtiquetas.rows.any { it.first == R.string.detail_category })

        // Sin etiquetas, el género se escribe como cualquier otro dato.
        val sinEtiquetas = FichaFacts(genre = "Drama")
        assertTrue(sinEtiquetas.rows.any { it.first == R.string.detail_genre })
    }

    @Test
    fun `el reparto solo ya justifica la pestaña de detalles`() {
        val tabs = programTabs(
            body = ProgramBody.Episodes,
            state = state(detail = FormatDetail(id = "f1", title = "Nada"), related = listOf(section("FACES", RowLayout.SQUARE))),
        )
        assertEquals(listOf(ProgramTab.EPISODES, ProgramTab.DETAILS), tabs)
    }

    @Test
    fun `la sinopsis sola no abre pestaña de detalles`() {
        // La sinopsis va en la cabecera: una pestaña con sólo eso quedaría vacía.
        assertFalse(FormatDetail(id = "f1", title = "Nada", description = "Una sinopsis").hasDetails)
    }

    @Test
    fun `la pestaña de detalles necesita algo que contar`() {
        assertFalse(FormatDetail(id = "f1", title = "Nada").hasDetails)
        assertTrue(detail.hasDetails)
        assertTrue(
            "las etiquetas por sí solas ya son detalles",
            FormatDetail(id = "f1", title = "x", tags = listOf(es.libretres.domain.ExploreEntry(id = "g", title = "Drama", imageUrl = null, contentUrl = "https://api.atresplayer.com/client/v1/page/genre/1", kind = ContentKind.GENRE))).hasDetails,
        )
    }
}
