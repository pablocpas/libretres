package es.libretres.ui

import es.libretres.domain.CatalogItem

/**
 * Qué enseña el cuerpo de la ficha de un formato.
 *
 * Estaba decidido con condiciones sueltas dentro del composable y tenía un agujero:
 * si la lista de capítulos llegaba vacía —por un fallo de red, o porque el formato
 * todavía no tiene capítulos—, la pantalla se quedaba con la cabecera y **nada
 * debajo**. Y como el botón de continuar sale del historial, no de la lista, el
 * botón seguía ahí: un botón de reproducir flotando entre dos huecos, sin una sola
 * palabra que explicara qué pasaba.
 *
 * Al ser una decisión pura se puede comprobar con tests, sin emulador de por medio.
 */
sealed interface ProgramBody {
    /** Primerísima carga, todavía sin nada que enseñar. */
    data object Loading : ProgramBody

    /** Hay capítulos: cabecera, temporadas y lista. */
    data object Episodes : ProgramBody

    /**
     * El formato es un **único vídeo** (una película): su único "episodio" es la
     * propia película, así que no hay lista que enseñar. Listarlo hacía que la ficha
     * pareciera una carpeta con dos niveles: "Pagafantas" y, debajo, otra vez
     * "Pagafantas", con botón de reproducir en los dos.
     */
    data object SingleVideo : ProgramBody

    /**
     * La ficha se ve, pero no hay capítulos que listar. Se enseña igualmente la
     * cabecera y, debajo, el motivo: [error] si la petición falló, o el aviso de
     * que aún no hay capítulos.
     */
    data class NoEpisodes(val error: LoadError?) : ProgramBody

    /** No se pudo cargar ni la ficha: no hay nada que enseñar. */
    data class Failed(val error: LoadError) : ProgramBody
}

/** Decisión del cuerpo de la ficha, a partir del estado. */
fun programBody(state: ProgramUiState): ProgramBody = when {
    state.isLoading && state.episodes.isEmpty() -> ProgramBody.Loading
    state.episodes.isNotEmpty() ->
        if (state.episodes.isSingleVideoOf(state.formatId, state.detail?.monoChapter == true)) {
            ProgramBody.SingleVideo
        } else {
            ProgramBody.Episodes
        }
    // Sin ficha y con error no hay ni cabecera: paño entero con el motivo.
    state.detail == null && state.error != null -> ProgramBody.Failed(state.error)
    else -> ProgramBody.NoEpisodes(state.error)
}

/**
 * Una película publica su propio vídeo como el único "episodio" del formato: un solo
 * elemento, marcado `monoChapter` (en el propio episodio o en la ficha del formato)
 * y perteneciente a este formato.
 *
 * La lista se usa tal cual para decidir qué reproduce el botón grande —una película
 * sin historial sigue teniendo "Reproducir"—, pero no se pinta.
 */
fun List<CatalogItem>.isSingleVideoOf(formatId: String, formatMonoChapter: Boolean = false): Boolean =
    size == 1 &&
        (first().monoChapter || formatMonoChapter) &&
        (first().formatId == null || first().formatId == formatId)
