package es.libretres.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.ExploreEntry
import es.libretres.domain.FormatDetail
import es.libretres.domain.HomeRow
import es.libretres.ui.LoadMoreOnScrollEnd
import es.libretres.ui.PlaySuggestion
import es.libretres.ui.ProgramBody
import es.libretres.ui.ProgramTab
import es.libretres.ui.ProgramUiState
import es.libretres.ui.SectionState
import es.libretres.ui.ageRatingLabel
import es.libretres.ui.castItems
import es.libretres.ui.durationLabel
import es.libretres.ui.facts
import es.libretres.ui.programBody
import es.libretres.ui.programTabs
import es.libretres.ui.rememberProgramScreen
import es.libretres.ui.text
import es.libretres.ui.videos
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.ui.favoriteItem
import es.libretres.ui.FavoriteToggle
import es.libretres.data.Favorites

/**
 * Ficha de formato: cabecera con imagen, botón grande (Reproducir, Continuar o
 * Siguiente según el historial) y sinopsis; debajo, pestañas de capítulos por
 * temporada, más vídeos y detalles. Sigue la plantilla de [FichaLayout].
 */
@Composable
fun ProgramScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    onBack: () -> Unit,
    onPlay: (CatalogItem, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onShare: (String, String) -> Unit,
    onError: (String) -> Unit,
    onOpenTag: (ExploreEntry) -> Unit,
    favorites: Favorites? = null,
) {
    val screen = rememberProgramScreen(repository, history, item, onError)
    val favorite = favorites?.let { rememberFavoriteToggle(it, screen.state.favoriteItem(item)) }
    ProgramContent(
        state = screen.state,
        entriesById = screen.entriesById,
        suggestion = screen.suggestion,
        onBack = onBack,
        onPlay = onPlay,
        onOpenItem = onOpenItem,
        onShare = onShare,
        onSelectSeason = screen.viewModel::selectSeason,
        onLoadMore = screen.viewModel::loadMore,
        onRetry = screen.viewModel::retry,
        onRetrySection = screen.viewModel::retrySection,
        onOpenTag = onOpenTag,
        channel = screen.state.channel,
        favorite = favorite,
    )
}

@Composable
internal fun ProgramContent(
    state: ProgramUiState,
    entriesById: Map<String, WatchEntry>,
    suggestion: PlaySuggestion?,
    onBack: () -> Unit,
    onPlay: (CatalogItem, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onShare: (String, String) -> Unit,
    onSelectSeason: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRetrySection: (HomeRow) -> Unit,
    onOpenTag: (ExploreEntry) -> Unit,
    channel: Channel? = null,
    favorite: FavoriteToggle? = null,
) {
    val detail = state.detail
    val context = LocalContext.current
    val body = programBody(state)
    // Sin nada que enseñar todavía, ni la cabecera: paño entero cargando. Con la
    // cabecera ya conocida (por la tarjeta o por la ficha) se pinta, y el cuerpo carga debajo.
    if (body == ProgramBody.Loading && detail == null) {
        FichaPanel(state.title, onBack) { LoadingPanel() }
        return
    }
    // Sin ficha no hay ni cabecera: el motivo, en el centro y con reintento.
    if (body is ProgramBody.Failed) {
        FichaPanel(state.title, onBack) { EmptyPanel(message = body.error.text(context), onRetry = onRetry) }
        return
    }
    // Mientras se cargan los capítulos no hay pestañas: se sabría a medias y cambiarían.
    val tabs = remember(body, state.related, detail) { if (body == ProgramBody.Loading) emptyList() else programTabs(body, state) }
    val (current, selectTab) = rememberSelectedTab(tabs)
    // El reparto se pliega y se despliega en el sitio, sin salir de la ficha.
    var expandedCast by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // Sólo la pestaña de capítulos pagina.
    LoadMoreOnScrollEnd(listState, LOAD_MORE_THRESHOLD, state.hasMore && current == ProgramTab.EPISODES, onLoadMore)

    FichaLayout(
        title = state.title,
        listState = listState,
        onBack = onBack,
        onShare = detail?.webPath?.let { path -> { onShare(state.title, "https://www.atresplayer.com$path") } },
        header = { scrollOffset ->
            FichaHeader(
                backdropUrl = detail?.backdropUrl(),
                title = detail?.title ?: state.title,
                scrollOffset = scrollOffset,
                meta = detail?.metaLine(durationMs = state.episodes.singleOrNull()?.durationMs.takeIf { body == ProgramBody.SingleVideo }),
                claim = detail?.claim,
                synopsis = detail?.description?.let(::AnnotatedString),
                progress = (suggestion as? PlaySuggestion.Continue)?.entry?.progress,
                actions = run {
                    val links = formatLinks(detail) { onPlay(it, false) }
                    when {
                        suggestion != null -> {
                            {
                                PrimaryPlayButton(suggestion, onPlay, favorite)
                                FichaLinks(links)
                            }
                        }
                        favorite != null -> {
                            {
                                FavoriteButton(favorite)
                                FichaLinks(links)
                            }
                        }
                        links.isNotEmpty() -> {
                            { FichaLinks(links) }
                        }
                        else -> null
                    }
                },
            )
        },
        tabs = if (tabs.size > 1) {
            { FichaTabs(tabs, current, selectTab) }
        } else {
            null
        },
    ) {
        if (body == ProgramBody.Loading) {
            item(key = "loading") { LoadingMoreRow() }
            return@FichaLayout
        }
        when (current) {
            ProgramTab.EPISODES -> {
                // Una película tiene un solo capítulo: elegir temporada no aporta.
                if (detail != null && detail.seasons.size > 1 && !detail.monoChapter) {
                    item(key = "seasons") { SeasonChips(detail, state.selectedSeasonId, onSelectSeason) }
                }
                items(state.episodes, key = { it.id }, contentType = { "episode" }) { episode ->
                    EpisodeRow(
                        item = episode,
                        entry = entriesById[episode.key] ?: entriesById[episode.id],
                        onClick = { onOpenItem(episode) },
                        badge = stringResource(R.string.episode_next)
                            .takeIf { suggestion is PlaySuggestion.Next && suggestion.item.id == episode.id },
                        highlighted = suggestion?.item?.id == episode.id,
                    )
                }
                if (state.isLoadingMore) {
                    item(key = "loading") { LoadingMoreRow() }
                } else if (state.hasMore && state.episodes.isNotEmpty()) {
                    item(key = "load-more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            TextButton(onClick = onLoadMore) { Text(stringResource(R.string.action_load_more)) }
                        }
                    }
                }
                // El hueco se explica: o falló la petición, o el formato aún no
                // tiene capítulos. Nunca una pantalla vacía sin decir por qué.
                if (body is ProgramBody.NoEpisodes) {
                    item(key = "no-episodes") {
                        EmptyPanel(
                            message = body.error?.text(context) ?: stringResource(R.string.program_no_episodes),
                            onRetry = onRetry,
                        )
                    }
                }
            }

            ProgramTab.MORE_VIDEOS -> state.related.videos().forEach { section ->
                item(key = "row-${section.row.id}") {
                    when (val sectionState = section.state) {
                        is SectionState.Loaded -> SectionRow(
                            title = section.title,
                            items = sectionState.items,
                            onSeeAll = null,
                            key = { _, related -> related.id },
                        ) { _, related ->
                            ContentCard(
                                item = related,
                                layout = section.row.layout,
                                size = section.row.size,
                                onClick = { onOpenItem(related) },
                                progress = progressFor(related, entriesById),
                            )
                        }
                        is SectionState.Failed -> SectionRetry(section.title, sectionState) { onRetrySection(section.row) }
                        SectionState.Loading -> Unit
                    }
                }
            }

            ProgramTab.DETAILS -> item(key = "details") {
                FormatDetailsPanel(
                    facts = detail?.facts ?: es.libretres.ui.FichaFacts(),
                    channel = channel,
                    cast = state.related.castItems(),
                    expandedCast = expandedCast,
                    onExpandCast = { expandedCast = true },
                    onCollapseCast = { expandedCast = false },
                    onOpenTag = onOpenTag,
                    onOpenPerson = onOpenItem,
                )
            }

            null -> Unit
        }
    }
}

/** "Canal 1 · Drama · 2023 · 1 h 48 min · +12": lo que sitúa el formato de un vistazo. */
@Composable
private fun FormatDetail.metaLine(durationMs: Long? = null): String? = listOfNotNull(
    channelTitle?.takeUnless { it.equals("atresplayer", ignoreCase = true) },
    genre,
    productionYear,
    durationMs?.let(::durationLabel),
    ageRating?.ageRatingLabel(),
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** Botón grande de la ficha de formato, con "desde el inicio" si se está a medias. */
@Composable
internal fun PrimaryPlayButton(suggestion: PlaySuggestion, onPlay: (CatalogItem, Boolean) -> Unit, favorite: FavoriteToggle? = null) {
    val label = when (suggestion) {
        is PlaySuggestion.Continue -> stringResource(R.string.program_continue_episode, suggestion.item.title)
        is PlaySuggestion.Next -> stringResource(R.string.program_next_episode, suggestion.item.title)
        is PlaySuggestion.Play -> stringResource(R.string.program_play_episode, suggestion.item.title)
    }
    val restart = stringResource(R.string.action_restart)
    PlayActions(
        label = label,
        onPlay = { onPlay(suggestion.item, false) },
        secondary = listOfNotNull(
            SecondaryAction(Icons.Filled.Refresh, restart) { onPlay(suggestion.item, true) }
                .takeIf { suggestion is PlaySuggestion.Continue },
            favorite?.asSecondaryAction(),
        ),
    )
}

@Composable
internal fun LoadingMoreRow() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { CircularProgressIndicator() }
}

@Composable
private fun SeasonChips(detail: FormatDetail, selectedSeasonId: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = selectedSeasonId == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.program_all_seasons)) },
            )
        }
        items(detail.seasons, key = { it.id }) { season ->
            FilterChip(
                selected = season.id == selectedSeasonId,
                onClick = { onSelect(season.id) },
                label = { Text(season.title) },
            )
        }
    }
}

private const val LOAD_MORE_THRESHOLD = 5
