package es.libretres.ui

import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem

/** Qué debe hacer el botón grande de una ficha de formato. */
sealed interface PlaySuggestion {
    val item: CatalogItem

    data class Play(override val item: CatalogItem) : PlaySuggestion
    data class Continue(override val item: CatalogItem, val entry: WatchEntry) : PlaySuggestion
    data class Next(override val item: CatalogItem) : PlaySuggestion
}

/**
 * Los episodios llegan en el orden que publica la API (del más nuevo al más
 * antiguo). Sin historial, el botón abre el primero de la lista; a medias,
 * continúa; terminado, el siguiente cronológico —el anterior en la lista—, o el
 * primero si ya era el más antiguo conocido.
 */
fun suggestPlay(
    history: WatchHistory,
    formatId: String,
    episodes: List<CatalogItem>,
): PlaySuggestion? {
    val last = history.lastWatchedOf(formatId)
    val start = episodes.firstOrNull()
    return when {
        last == null -> start?.let { PlaySuggestion.Play(it) }
        last.inProgress -> PlaySuggestion.Continue(last.item, last)
        else -> {
            val index = episodes.indexOfFirst { it.key == last.item.key }
            val following = if (index <= 0) -1 else index - 1
            when {
                following in episodes.indices -> PlaySuggestion.Next(episodes[following])
                else -> start?.let { PlaySuggestion.Play(it) }
            }
        }
    }
}
