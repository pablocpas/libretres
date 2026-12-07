package es.libretres.ui.mobile

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.ExploreEntry
import es.libretres.domain.programEntry
import es.libretres.ui.LoadMoreOnScrollEnd
import es.libretres.ui.ProgramTab
import es.libretres.ui.SectionState
import es.libretres.ui.VideoUiState
import es.libretres.ui.castItems
import es.libretres.ui.detailMetaLine
import es.libretres.ui.fichaTitle
import es.libretres.ui.otherVideos
import es.libretres.ui.programTitle
import es.libretres.ui.rememberVideoScreen
import es.libretres.ui.text
import es.libretres.ui.videoTabs
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.ui.FavoriteToggle
import es.libretres.data.Favorites

/** Ficha de un vídeo, clip o grabación: cabecera, pestañas y contenido relacionado. */
@Composable
fun VideoScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    /** Con sesión iniciada, el contenido que pide cuenta deja de avisar. */
    signedIn: Boolean,
    onBack: () -> Unit,
    onPlay: (CatalogItem, Boolean, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onShare: (String, String) -> Unit,
    onError: (String) -> Unit,
    onOpenTag: (ExploreEntry) -> Unit = {},
    favorites: Favorites? = null,
) {
    val screen = rememberVideoScreen(repository, history, item, onError)
    val favorite = favorites?.let { rememberFavoriteToggle(it, screen.state.item) }
    VideoContent(
        state = screen.state,
        resume = screen.resume,
        entryById = screen.entriesById,
        signedIn = signedIn,
        onBack = onBack,
        onPlay = onPlay,
        onOpenItem = onOpenItem,
        onShare = onShare,
        onRetry = screen.viewModel::retry,
        onOpenTag = onOpenTag,
        onLoadMoreChapters = screen.viewModel::loadMoreChapters,
        onRetryChapters = screen.viewModel::retryChapters,
        favorite = favorite,
    )
}

@Composable
internal fun VideoContent(
    state: VideoUiState,
    resume: WatchEntry?,
    entryById: Map<String, WatchEntry>,
    signedIn: Boolean = false,
    onBack: () -> Unit,
    onPlay: (CatalogItem, Boolean, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onShare: (String, String) -> Unit,
    onRetry: () -> Unit,
    onOpenTag: (ExploreEntry) -> Unit = {},
    onLoadMoreChapters: () -> Unit = {},
    onRetryChapters: () -> Unit = {},
    favorite: FavoriteToggle? = null,
) {
    val item = state.item
    val context = LocalContext.current
    // La ficha de un capítulo lleva las mismas pestañas que la de su serie: desde
    // aquí se salta a otro capítulo sin volver atrás.
    val tabs = remember(state.chapters, state.related, state.facts) { videoTabs(state) }
    val (current, selectTab) = rememberSelectedTab(tabs)
    var expandedCast by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // Una temporada tiene muchos capítulos: se piden de página en página.
    LoadMoreOnScrollEnd(listState, LOAD_MORE_THRESHOLD, current == ProgramTab.EPISODES && state.chaptersHasMore) {
        onLoadMoreChapters()
    }

    FichaLayout(
        // El encabezado dice el programa: el título del episodio, solo, no sitúa.
        title = item.fichaTitle,
        listState = listState,
        onBack = onBack,
        onShare = item.webPath?.let { path -> { onShare(item.title, "https://www.atresplayer.com$path") } },
        header = { scrollOffset ->
            FichaHeader(
                backdropUrl = item.backdropUrl(),
                title = item.fichaTitle,
                scrollOffset = scrollOffset,
                // Debajo, el título del episodio o del clip.
                subtitle = item.title.takeIf { item.programTitle != null },
                meta = item.detailMetaLine(context),
                notice = stringResource(R.string.blocked_login).takeIf { item.requiresAccount && !signedIn },
                synopsis = state.facts.description?.let(::AnnotatedString),
                progress = resume?.progress,
                actions = {
                    VideoPlayButton(item, resume, onPlay, onOpenItem, favorite)
                    // Desde un clip, el capítulo del que sale; y el tráiler, si lo hay.
                    val fullEpisode = stringResource(R.string.action_full_episode)
                    val trailer = stringResource(R.string.action_trailer)
                    FichaLinks(
                        listOfNotNull(
                            state.fullEpisode?.let { episode -> FichaLink(fullEpisode) { onOpenItem(episode) } },
                            state.trailer?.let { clip -> FichaLink(trailer) { onPlay(clip.copy(title = trailer), false, false) } },
                        ),
                    )
                },
            )
        },
        tabs = if (tabs.size > 1) {
            { FichaTabs(tabs, current, selectTab) }
        } else {
            null
        },
    ) {
        if (state.isLoading && tabs.isEmpty()) {
            item(key = "loading") { LoadingMoreRow() }
            return@FichaLayout
        }
        if (state.error != null && tabs.isEmpty()) {
            item(key = "error") { EmptyPanel(message = state.error.text(context), onRetry = onRetry) }
            return@FichaLayout
        }
        when (current) {
            ProgramTab.EPISODES -> {
                item(key = "chapters-header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = ScreenPadding, end = 4.dp, top = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tab_episodes),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        // Lo que se busca al llegar desde un capítulo: los demás
                        // capítulos y las demás temporadas. Están en la ficha de la
                        // serie, con su selector de temporadas.
                        item.programEntry()?.let { program ->
                            TextButton(onClick = { onOpenItem(program) }) {
                                Text(stringResource(R.string.action_see_all_chapters))
                            }
                        }
                    }
                }
                items(state.chapters, key = { "ch-${it.id}" }, contentType = { "episode" }) { episode ->
                    EpisodeRow(
                        item = episode,
                        entry = entryById[episode.key] ?: entryById[episode.id],
                        onClick = { onOpenItem(episode) },
                        // El capítulo que estás viendo, marcado.
                        badge = stringResource(R.string.episode_playing).takeIf { episode.id == item.id },
                        highlighted = episode.id == item.id,
                    )
                }
                if (state.chapters.isEmpty() && state.chaptersError != null) {
                    item(key = "chapters-error") {
                        EmptyPanel(message = state.chaptersError.text(context), onRetry = onRetryChapters)
                    }
                }
                if (state.isLoadingMoreChapters) {
                    item(key = "chapters-loading") { LoadingMoreRow() }
                }
            }

            ProgramTab.MORE_VIDEOS -> state.related.otherVideos().forEach { section ->
                val loaded = section.state as? SectionState.Loaded ?: return@forEach
                item(key = "row-${section.row.id}") {
                    SectionRow(
                        title = section.title,
                        items = loaded.items,
                        onSeeAll = null,
                        key = { _, related -> related.id },
                    ) { _, related ->
                        ContentCard(
                            item = related,
                            layout = section.row.layout,
                            size = section.row.size,
                            onClick = { onOpenItem(related) },
                            progress = progressFor(related, entryById),
                        )
                    }
                }
            }

            ProgramTab.DETAILS -> item(key = "details") {
                FormatDetailsPanel(
                    facts = state.facts,
                    channel = state.channel,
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

/**
 * Botón grande de la ficha de un vídeo: Continuar, Ver en directo o Reproducir, y
 * al lado "desde el inicio" cuando se está a medias o el directo permite empezar
 * de cero.
 */
@Composable
private fun VideoPlayButton(
    item: CatalogItem,
    resume: WatchEntry?,
    onPlay: (CatalogItem, Boolean, Boolean) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    favorite: FavoriteToggle?,
) {
    val label = stringResource(
        when {
            resume != null -> R.string.action_continue
            item.live != null -> R.string.action_go_live
            else -> R.string.action_play
        },
    )
    val restart = stringResource(R.string.action_restart)
    val startOver = stringResource(R.string.action_start_over)
    val openProgram = stringResource(R.string.action_open_program)
    val program = item.programEntry()
    PlayActions(
        label = label,
        onPlay = { onPlay(item, false, false) },
        secondary = listOfNotNull(
            SecondaryAction(Icons.Filled.Refresh, restart) { onPlay(item, true, false) }.takeIf { resume != null },
            SecondaryAction(Icons.Filled.Refresh, startOver) { onPlay(item, false, true) }
                .takeIf { item.live?.let { !it.isRecording } == true },
            program?.let { SecondaryAction(Icons.AutoMirrored.Filled.List, openProgram) { onOpenItem(it) } },
            favorite?.asSecondaryAction(),
        ),
    )
}

private const val LOAD_MORE_THRESHOLD = 5
