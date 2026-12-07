package es.libretres.ui.tv

import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.ExploreEntry
import es.libretres.domain.FormatDetail
import es.libretres.domain.programEntry
import es.libretres.ui.SectionState
import es.libretres.ui.castItems
import es.libretres.ui.detailMetaLine
import es.libretres.ui.fichaTitle
import es.libretres.ui.mobile.progressFor
import es.libretres.ui.otherVideos
import es.libretres.ui.programTitle
import es.libretres.ui.rememberVideoScreen
import es.libretres.ui.text
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.data.Favorites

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
    val background = MaterialTheme.colorScheme.background
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    if (state.isLoading && state.detail == null && state.item.images.isEmpty()) {
        TvCenterMessage(stringResource(R.string.state_loading))
        return
    }
    Box(Modifier.fillMaxSize()) {
        val backdrop = state.item.backdropUrl()
        if (backdrop != null) {
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to background,
                            0.55f to background.copy(alpha = 0.88f),
                            1f to background.copy(alpha = 0.3f),
                        ),
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to background)),
            )
        }
        // Más margen que en la portada: sobre los capítulos van su título y las temporadas.
        ProvideTvVerticalScroll(top = TvFichaFocusedRowTop) { LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = TvVerticalMargin, bottom = TvVerticalMargin),
            modifier = Modifier.fillMaxSize().tvTopFade(),
        ) {
            item(key = "header") {
                // Con el foco en la cabecera, la página entera vuelve arriba: el título
                // no puede quedar cortado por haber bajado antes a una fila.
                Box(Modifier.onFocusChanged { if (it.hasFocus) scope.launch { listState.animateScrollToItem(0) } }) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.65f)
                            .padding(horizontal = TvHorizontalMargin),
                    ) {
                        Text(
                            text = state.item.fichaTitle,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.item.programTitle != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        state.item.detailMetaLine(context)?.let { meta ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            )
                        }
                        if (state.item.requiresAccount && !signedIn) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.blocked_login),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        state.facts.description?.takeIf { it.isNotBlank() }?.let { synopsis ->
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = synopsis,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                    }
                }
            }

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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = TvHorizontalMargin, top = TvRowGap),
                    ) {
                        Text(state.chaptersError.text(context), style = MaterialTheme.typography.titleMedium)
                        Button(onClick = screen.viewModel::retryChapters) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }

            state.related.otherVideos().forEach { section ->
                val loaded = section.state as? SectionState.Loaded ?: return@forEach
                if (loaded.items.isEmpty()) return@forEach
                item(key = "row-${section.row.id}") {
                    TvRow(
                        title = section.title,
                        items = loaded.items,
                        key = { _, related -> related.id },
                    ) { _, related ->
                        TvItemCard(
                            item = related,
                            layout = section.row.layout,
                            size = section.row.size,
                            onClick = { onOpenItem(related) },
                            progress = progressFor(related, screen.entriesById),
                        )
                    }
                }
            }

            if (!state.facts.isEmpty || state.related.castItems().isNotEmpty()) {
                item(key = "details") {
                    TvDetailsPanel(
                        format = FormatDetail(
                            id = state.item.id,
                            title = state.item.title,
                            description = state.facts.description,
                            channelTitle = state.facts.channelTitle,
                            productionYear = state.facts.productionYear,
                            genre = state.facts.genre,
                            category = state.facts.category,
                            ageRating = state.facts.ageRating,
                            originalTitle = state.facts.originalTitle,
                            tags = state.facts.tags,
                            languages = state.facts.languages,
                            contentWarnings = state.facts.contentWarnings,
                        ),
                        channel = state.channel,
                        cast = state.related.castItems(),
                        onOpenTag = onOpenTag,
                        onOpenPerson = onOpenItem,
                    )
                }
            }
        } }
    }
}
