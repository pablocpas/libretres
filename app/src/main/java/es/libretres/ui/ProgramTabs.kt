package es.libretres.ui

import es.libretres.R
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.ExploreEntry
import es.libretres.domain.FormatDetail

/**
 * Pestañas de la ficha: la de un formato y también la de cada capítulo, como en la
 * app oficial.
 *
 * Material 3 dice que las pestañas agrupan contenido **al mismo nivel** y que con
 * rótulos largos hay que pasar a desplazables. Aquí son tres y caben.
 *
 * El reparto **no** es una pestaña: va dentro de Detalles, como carrusel con "ver
 * todos" al final. Separarlo obligaba a un toque de más para ver quién sale, cuando
 * es justo lo que se consulta después de leer la sinopsis.
 */
enum class ProgramTab {
    /** Los capítulos: los del formato, o los de su serie si estamos en un capítulo. */
    EPISODES,

    /** Clips, extras y contenido relacionado. */
    MORE_VIDEOS,

    /** Sinopsis, datos del formato, etiquetas y reparto. */
    DETAILS,
}

fun programTabs(body: ProgramBody, state: ProgramUiState): List<ProgramTab> {
    val tabs = buildList {
        // La pestaña de capítulos existe siempre que el formato no sea un único
        // vídeo, aunque no tenga capítulos: es donde se explica por qué no los hay.
        if (body !is ProgramBody.SingleVideo) add(ProgramTab.EPISODES)
        // Sólo con filas ya cargadas y con algo: las pestañas aparecen según llega
        // el contenido, pero nunca se quitan. Contar las filas aún en carga hacía
        // que la pestaña saliera y desapareciera si todas volvían vacías.
        if (state.related.videos().any { it.hasItems || it.state is SectionState.Failed }) add(ProgramTab.MORE_VIDEOS)
        // Detalles sólo si cuenta algo más que la cabecera: ficha técnica, etiquetas o reparto.
        if (state.detail?.hasDetails == true || state.related.castItems().isNotEmpty()) add(ProgramTab.DETAILS)
    }
    return tabs.take(MAX_TABS)
}

/**
 * Pestañas de la ficha de un capítulo. Las mismas que la de su serie: los demás
 * capítulos, los clips y extras, y los detalles con el reparto.
 */
fun videoTabs(state: VideoUiState): List<ProgramTab> {
    val tabs = buildList {
        if (state.chapters.isNotEmpty()) add(ProgramTab.EPISODES)
        if (state.related.otherVideos().any { it.hasItems }) add(ProgramTab.MORE_VIDEOS)
        if (state.facts.hasDetails || state.related.castItems().isNotEmpty()) add(ProgramTab.DETAILS)
    }
    return tabs.take(MAX_TABS)
}

/** Si la pestaña de detalles tiene algo que enseñar. */
val FormatDetail.hasDetails: Boolean
    get() = facts.hasDetails

/** Los datos de la ficha, en la forma que espera la pestaña de detalles. */
val FormatDetail.facts: FichaFacts
    get() = FichaFacts(
        description = description,
        channelTitle = channelTitle,
        productionYear = productionYear,
        genre = genre,
        category = category,
        ageRating = ageRating,
        originalTitle = originalTitle,
        tags = tags,
        languages = languages,
        contentWarnings = contentWarnings,
    )

/** Si la fila ya ha cargado y trae algo. */
val HomeSection.hasItems: Boolean
    get() = (state as? SectionState.Loaded)?.items?.isNotEmpty() == true

/** Las filas de la ficha que no son el reparto. */
fun List<HomeSection>.videos(): List<HomeSection> = filterNot { it.row.isCast }

/** La fila del reparto, si la ficha la publica. */
fun List<HomeSection>.cast(): HomeSection? = firstOrNull { it.row.isCast }

/** La fila de capítulos de la ficha de un capítulo: los demás de su serie. */
fun List<HomeSection>.chapters(): HomeSection? = firstOrNull { it.row.type.uppercase() == "EPISODE" }

/** Los capítulos ya cargados de esa fila. */
fun List<HomeSection>.chapterItems(): List<CatalogItem> =
    (chapters()?.state as? SectionState.Loaded)?.items.orEmpty()

/** Las filas que no son ni los capítulos ni el reparto. */
fun List<HomeSection>.otherVideos(): List<HomeSection> =
    filterNot { it.row.isCast || it.row.type.uppercase() == "EPISODE" }

/** Los personajes ya cargados, en orden. */
fun List<HomeSection>.castItems(): List<CatalogItem> =
    (cast()?.state as? SectionState.Loaded)?.items.orEmpty()

internal const val MAX_TABS = 4

/**
 * Los datos de la pestaña de detalles, iguales para la ficha de un formato y la de
 * un capítulo: así las dos enseñan lo mismo donde el usuario lo espera.
 */
data class FichaFacts(
    val description: String? = null,
    val channelTitle: String? = null,
    val productionYear: String? = null,
    val genre: String? = null,
    val category: String? = null,
    val ageRating: String? = null,
    val originalTitle: String? = null,
    val tags: List<ExploreEntry> = emptyList(),
    /** Versiones (`VE`, `VO`, `SUBTITLES`), ya en el orden de la API. */
    val languages: List<String> = emptyList(),
    /** Descriptores de contenido que acompañan a la edad. */
    val contentWarnings: List<String> = emptyList(),
) {
    /** Sin nada que contar no se enseña nada. */
    val isEmpty: Boolean
        get() = listOfNotNull(description, channelTitle, productionYear, genre, category, ageRating, originalTitle)
            .none { it.isNotBlank() } && tags.isEmpty() && languages.isEmpty() && contentWarnings.isEmpty()

    /**
     * Si la pestaña de detalles tiene algo que enseñar. La sinopsis no cuenta: va en
     * la cabecera, plegada, que es donde se lee antes de decidir.
     */
    val hasDetails: Boolean
        get() = rows.isNotEmpty() || tags.isNotEmpty()

    /**
     * Las filas etiqueta/valor, sin la sinopsis ni las etiquetas.
     *
     * El género se omite si ya viene en las etiquetas: si no, se lee dos veces, una
     * como texto y otra como chips, cuando son lo mismo.
     */
    val rows: List<Pair<Int, String>> = buildList {
        channelTitle?.takeIf { it.isNotBlank() }?.let { add(R.string.detail_channel to it) }
        productionYear?.takeIf { it.isNotBlank() }?.let { add(R.string.detail_year to it) }
        genre?.takeIf { it.isNotBlank() && !tagsContainGenre }?.let { add(R.string.detail_genre to it) }
        category?.takeIf { it.isNotBlank() }?.let { add(R.string.detail_category to it) }
        ageRating?.takeIf { it.isNotBlank() }?.let { add(R.string.detail_age to it.ageRatingLabel()) }
        // Lo que la app oficial enseña junto a la edad al empezar a reproducir.
        contentWarnings.takeIf { it.isNotEmpty() }?.let { add(R.string.detail_warnings to it.joinToString(", ")) }
        languages.takeIf { it.isNotEmpty() }?.let { add(R.string.detail_languages to languageLabel(it)) }
        originalTitle?.takeIf { it.isNotBlank() }?.let { add(R.string.detail_original_title to it) }
    }

    /** Las etiquetas ya son los géneros, con enlace. */
    private val tagsContainGenre: Boolean
        get() = tags.any { tag -> tag.kind == ContentKind.GENRE }
}

/**
 * «Versión española · Subtítulos»: los códigos de `languages` en palabras. La app
 * oficial pone siglas (VE, VO, SUB); escritas se entienden sin conocerlas. Un código
 * desconocido se enseña tal cual, mejor que perderlo.
 */
internal fun languageLabel(codes: List<String>): String = codes.distinct().joinToString(" · ") { code ->
    when (code.uppercase()) {
        "VE" -> "Versión española"
        "VO" -> "Versión original"
        "VOS", "VOSE" -> "Versión original subtitulada"
        "SUBTITLES", "SUB" -> "Subtítulos"
        "AD" -> "Audiodescripción"
        else -> code
    }
}

