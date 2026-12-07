package es.libretres.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.Favorites
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.ExploreEntry
import es.libretres.domain.programEntry
import es.libretres.ui.castItems
import es.libretres.ui.detailMetaLine
import es.libretres.ui.fichaTitle
import es.libretres.ui.otherVideos
import es.libretres.ui.programTitle
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.ui.rememberVideoScreen
import es.libretres.ui.text

/** Ficha de vídeo en TV: fondo a sangre con degradado, botones grandes, capítulos y contenido relacionado. */
@Composable
fun TvVideoScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    signedIn: Boolean,
    onPlay: (CatalogItem, Boolean, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenTag: (ExploreEntry) -> Unit = {},
    onError: (String) -> Unit,
    favorites: Favorites? = null,
) {
    val screen = rememberVideoScreen(repository, history, item, onError)
    val state = screen.state
    val favorite = favorites?.let { rememberFavoriteToggle(it, state.item) }
    val context = LocalContext.current

    if (state.isLoading && state.detail == null && state.item.images.isEmpty()) {
        TvCenterMessage(stringResource(R.string.state_loading))
        return
    }
    TvDetailsScaffold(
        backdrop = state.item.backdropUrl(),
        header = {
            TvDetailsHeaderText(
                title = state.item.fichaTitle,
                subtitle = state.item.title.takeIf { state.item.programTitle != null },
                meta = state.item.detailMetaLine(context),
                notice = stringResource(R.string.blocked_login).takeIf { state.item.requiresAccount && !signedIn },
                synopsis = state.facts.description,
                synopsisLines = 4,
            )
            TvDetailsActions {
                Button(
                    onClick = { onPlay(state.item, false, false) },
                    modifier = Modifier.initialFocus(),
                ) {
                    Text(
                        when {
                            screen.resume != null -> stringResource(R.string.action_continue)
                            state.item.live != null -> stringResource(R.string.action_go_live)
                            else -> stringResource(R.string.action_play)
                        },
                    )
                }
                if (screen.resume != null) {
                    Button(onClick = { onPlay(state.item, true, false) }) {
                        Text(stringResource(R.string.action_restart))
                    }
                }
                if (state.item.live?.let { !it.isRecording } == true) {
                    Button(onClick = { onPlay(state.item, false, true) }) {
                        Text(stringResource(R.string.action_start_over))
                    }
                }
                // Subir a la serie desde el capítulo, con el mando.
                state.item.programEntry()?.let { program ->
                    TvChoiceButton(
                        label = stringResource(R.string.action_see_all_chapters),
                        selected = false,
                    ) { onOpenItem(program) }
                }
                favorite?.let { TvFavoriteButton(it) }
                // Desde un clip, el capítulo del que sale; y el tráiler.
                state.fullEpisode?.let { episode ->
                    TvChoiceButton(stringResource(R.string.action_full_episode), selected = false) {
                        onOpenItem(episode)
                    }
                }
                state.trailer?.let { clip ->
                    val trailer = stringResource(R.string.action_trailer)
                    TvChoiceButton(trailer, selected = false) { onPlay(clip.copy(title = trailer), false, false) }
                }
            }
        },
    ) {
        // Capítulos de la temporada del episodio, con paginación.
        if (state.chapters.isNotEmpty()) {
            item(key = "chapters") {
                TvEpisodeRow(
                    title = stringResource(R.string.tab_episodes),
                    episodes = state.chapters,
                    entriesById = screen.entriesById,
                    playingEpisodeId = state.item.id,
                    hasMore = state.chaptersHasMore,
                    isLoadingMore = state.isLoadingMoreChapters,
                    onLoadMore = screen.viewModel::loadMoreChapters,
                    onClick = onOpenItem,
                )
            }
        } else if (state.chaptersError != null) {
            item(key = "chapters-error") {
                TvSectionMessage(state.chaptersError.text(context), onRetry = screen.viewModel::retryChapters)
            }
        }
        tvDetailsRows(state.related.otherVideos(), screen.entriesById, onOpenItem)
        tvDetailsPanel(
            facts = state.facts,
            channel = state.channel,
            cast = state.related.castItems(),
            onOpenTag = onOpenTag,
            onOpenPerson = onOpenItem,
        )
    }
}
