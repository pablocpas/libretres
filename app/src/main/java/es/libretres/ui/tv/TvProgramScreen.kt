package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.Favorites
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.ExploreEntry
import es.libretres.domain.FormatDetail
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.FavoriteToggle
import es.libretres.ui.FichaFacts
import es.libretres.ui.LoadMoreOnScrollEnd
import es.libretres.ui.PlaySuggestion
import es.libretres.ui.ageRatingLabel
import es.libretres.ui.castItems
import es.libretres.ui.facts
import es.libretres.ui.favoriteItem
import es.libretres.ui.isSingleVideoOf
import es.libretres.ui.metaLine
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.ui.rememberProgramScreen
import es.libretres.ui.text
import es.libretres.ui.videos

/** Ficha de formato en TV: fondo a sangre con degradado, sinopsis, temporadas y episodios enfocables. */
@Composable
fun TvProgramScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    onPlay: (CatalogItem, Boolean, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenTag: (ExploreEntry) -> Unit,
    onError: (String) -> Unit,
    favorites: Favorites? = null,
) {
    val screen = rememberProgramScreen(repository, history, item, onError)
    val state = screen.state
    val favorite = favorites?.let { rememberFavoriteToggle(it, state.favoriteItem(item)) }
    val context = LocalContext.current

    if (state.isLoading && state.detail == null && state.episodes.isEmpty()) {
        TvCenterMessage(stringResource(R.string.state_loading))
        return
    }
    TvDetailsScaffold(
        backdrop = state.detail?.backdropUrl() ?: item.backdropUrl(),
        header = {
            TvProgramHeader(
                title = state.title,
                detail = state.detail,
                suggestion = screen.suggestion,
                onPlay = { target, restart -> onPlay(target, restart, false) },
                favorite = favorite,
            )
        },
    ) {
        state.detail?.takeIf { it.seasons.size > 1 && !it.monoChapter }?.seasons?.let { seasons ->
            item(key = "seasons") {
                val choices = listOf(SeasonChoice(null, stringResource(R.string.program_all_seasons))) +
                    seasons.map { SeasonChoice(it.id, it.title) }
                TvLazyRow(
                    contentPadding = TvRowPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .focusRestorer(),
                ) {
                    items(choices, key = { it.id ?: "all" }) { choice ->
                        TvChoiceButton(choice.title, choice.id == state.selectedSeasonId) {
                            screen.viewModel.selectSeason(choice.id)
                        }
                    }
                }
            }
        }
        // Una película no se lista a sí misma: su vídeo ya está en la cabecera.
        val showEpisodes = !state.episodes.isSingleVideoOf(state.formatId, state.detail?.monoChapter == true)
        if (showEpisodes) {
            item(key = "episodes") {
                when {
                    state.isLoading && state.episodes.isEmpty() -> TvSectionMessage(stringResource(R.string.state_loading))
                    state.episodes.isEmpty() -> TvSectionMessage(
                        message = state.error?.text(context) ?: stringResource(R.string.program_no_episodes),
                        onRetry = screen.viewModel::retry,
                    )
                    else -> TvEpisodeRow(
                        title = stringResource(R.string.program_episodes),
                        episodes = state.episodes,
                        entriesById = screen.entriesById,
                        nextEpisodeId = (screen.suggestion as? PlaySuggestion.Next)?.item?.id,
                        hasMore = state.hasMore,
                        isLoadingMore = state.isLoadingMore,
                        onLoadMore = screen.viewModel::loadMore,
                        onClick = onOpenItem,
                    )
                }
            }
        }
        tvDetailsRows(state.related.videos(), screen.entriesById, onOpenItem)
        tvDetailsPanel(
            facts = state.detail?.facts ?: FichaFacts(),
            channel = state.channel,
            cast = state.related.castItems(),
            onOpenTag = onOpenTag,
            onOpenPerson = onOpenItem,
        )
    }
}

private data class SeasonChoice(val id: String?, val title: String)

@Composable
private fun TvProgramHeader(
    title: String,
    detail: FormatDetail?,
    suggestion: PlaySuggestion?,
    onPlay: (CatalogItem, Boolean) -> Unit,
    favorite: FavoriteToggle? = null,
) {
    TvDetailsHeaderText(
        title = title,
        meta = listOfNotNull(
            detail?.channelTitle,
            detail?.genre,
            detail?.productionYear,
            detail?.ageRating?.ageRatingLabel(),
        ).joinToString(" · "),
        claim = detail?.claim,
        synopsis = detail?.description,
    )
    val trailerLabel = stringResource(R.string.action_trailer)
    val firstMinutesLabel = stringResource(R.string.action_first_minutes)
    // Primeros minutos y tráiler, junto a los botones como en la app oficial.
    val extras: @Composable () -> Unit = {
        detail?.firstMinutes?.let { clip ->
            TvChoiceButton(firstMinutesLabel, selected = false) { onPlay(clip.copy(title = firstMinutesLabel), false) }
        }
        detail?.trailer?.let { clip ->
            TvChoiceButton(trailerLabel, selected = false) { onPlay(clip.copy(title = trailerLabel), false) }
        }
    }
    when {
        suggestion != null -> TvDetailsActions {
            Button(
                onClick = { onPlay(suggestion.item, false) },
                modifier = Modifier.initialFocus(),
            ) {
                Text(
                    text = when (suggestion) {
                        is PlaySuggestion.Continue -> stringResource(R.string.program_continue_episode, suggestion.item.title)
                        is PlaySuggestion.Next -> stringResource(R.string.program_next_episode, suggestion.item.title)
                        is PlaySuggestion.Play -> stringResource(R.string.program_play_episode, suggestion.item.title)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (suggestion is PlaySuggestion.Continue) {
                Button(onClick = { onPlay(suggestion.item, true) }) {
                    Text(stringResource(R.string.action_restart))
                }
            }
            favorite?.let { TvFavoriteButton(it) }
            extras()
        }
        // Sin nada que reproducir, "Mi lista" va sola y se lleva el foco.
        favorite != null -> TvDetailsActions {
            TvFavoriteButton(favorite, Modifier.initialFocus())
            extras()
        }
        detail?.trailer != null || detail?.firstMinutes != null -> TvDetailsActions { extras() }
    }
}

/** Fila de episodios en TV: tarjetas apaisadas con progreso, distintivos y paginación. */
@Composable
internal fun TvEpisodeRow(
    title: String,
    episodes: List<CatalogItem>,
    entriesById: Map<String, WatchEntry> = emptyMap(),
    nextEpisodeId: String? = null,
    playingEpisodeId: String? = null,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onClick: (CatalogItem) -> Unit,
) {
    if (episodes.isEmpty()) return
    val listState = rememberLazyListState()
    LoadMoreOnScrollEnd(listState, threshold = 3, enabled = hasMore, loadMore = onLoadMore)
    Column(Modifier.padding(top = TvRowGap)) {
        if (title.isNotBlank()) {
            TvSectionTitle(title)
            Spacer(Modifier.height(12.dp))
        }
        TvLazyRow(
            state = listState,
            contentPadding = TvRowPadding,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.focusRestorer(),
        ) {
            items(episodes, key = { it.id }) { episode ->
                val entry = entriesById[episode.key] ?: entriesById[episode.id]
                TvEpisodeCard(
                    item = episode,
                    onClick = { onClick(episode) },
                    progress = entry?.takeIf { it.inProgress }?.progress ?: episode.progress,
                    badge = when {
                        playingEpisodeId != null && episode.id == playingEpisodeId -> stringResource(R.string.episode_playing)
                        entry?.finished == true -> stringResource(R.string.episode_watched)
                        nextEpisodeId != null && episode.id == nextEpisodeId -> stringResource(R.string.episode_next)
                        else -> null
                    },
                )
            }
            if (hasMore) {
                item(key = "load-more") {
                    Column(Modifier.width(EpisodeWidth)) {
                        TvFocusSurface(
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        ) {
                            Text(
                                text = stringResource(if (isLoadingMore) R.string.state_loading else R.string.action_load_more),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeCard(
    item: CatalogItem,
    onClick: () -> Unit,
    progress: Float? = null,
    badge: String? = null,
) {
    val context = LocalContext.current
    Column(Modifier.width(EpisodeWidth)) {
        TvFocusSurface(onClick = onClick, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            TvArtwork(item.imageFor(RowLayout.LANDSCAPE, RowSize.L), Modifier.fillMaxSize())
            progress?.let { TvProgressStrip(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Spacer(Modifier.height(12.dp))
        badge?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        item.metaLine(context)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val EpisodeWidth = 280.dp
