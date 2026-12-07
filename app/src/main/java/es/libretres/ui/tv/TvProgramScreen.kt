package es.libretres.ui.tv

import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.ExploreEntry
import es.libretres.domain.FormatDetail
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.LoadMoreOnScrollEnd
import es.libretres.ui.PlaySuggestion
import es.libretres.ui.SectionState
import es.libretres.ui.ageRatingLabel
import es.libretres.ui.castItems
import es.libretres.ui.hasDetails
import es.libretres.ui.isSingleVideoOf
import es.libretres.ui.metaLine
import es.libretres.ui.mobile.progressFor
import es.libretres.ui.rememberProgramScreen
import es.libretres.ui.text
import es.libretres.ui.videos
import es.libretres.ui.rememberFavoriteToggle
import es.libretres.ui.favoriteItem
import es.libretres.ui.FavoriteToggle
import es.libretres.data.Favorites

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
    val background = MaterialTheme.colorScheme.background
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    if (state.isLoading && state.detail == null && state.episodes.isEmpty()) {
        TvCenterMessage(stringResource(R.string.state_loading))
        return
    }
    Box(Modifier.fillMaxSize()) {
        val backdrop = state.detail?.backdropUrl() ?: item.backdropUrl()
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
                    TvProgramHeader(
                        title = state.title,
                        detail = state.detail,
                        suggestion = screen.suggestion,
                        onPlay = { target, restart -> onPlay(target, restart, false) },
                        favorite = favorite,
                    )
                }
            }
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
                        state.isLoading && state.episodes.isEmpty() -> Text(
                            text = stringResource(R.string.state_loading),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = TvHorizontalMargin, top = TvRowGap),
                        )
                        state.episodes.isEmpty() -> Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = TvHorizontalMargin, top = TvRowGap),
                        ) {
                            Text(
                                text = state.error?.text(context) ?: stringResource(R.string.program_no_episodes),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Button(onClick = screen.viewModel::retry) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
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

            // En televisión no se esconden cosas tras pestañas: todo va en secciones y se
            // recorre con el mando, que es lo que recomienda la guía de Android TV.
            state.related.videos().forEach { section ->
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

            state.detail?.takeIf { it.hasDetails }?.let { format ->
                item(key = "details") {
                    TvDetailsPanel(
                        format = format,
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

/** Detalles de la ficha en televisión: filas etiqueta/valor, etiquetas y reparto. */
@Composable
internal fun TvDetailsPanel(
    format: FormatDetail,
    channel: Channel?,
    cast: List<CatalogItem>,
    onOpenTag: (ExploreEntry) -> Unit,
    onOpenPerson: (CatalogItem) -> Unit,
) {
    Column(Modifier.padding(start = TvHorizontalMargin, end = TvHorizontalMargin, top = TvRowGap)) {
        Text(
            text = stringResource(R.string.tab_details),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        listOfNotNull(
            (channel?.title ?: format.channelTitle)?.let { stringResource(R.string.detail_channel) to it },
            format.productionYear?.let { stringResource(R.string.detail_year) to it },
            format.genre?.let { stringResource(R.string.detail_genre) to it },
            format.category?.let { stringResource(R.string.detail_category) to it },
            format.ageRating?.let { stringResource(R.string.detail_age) to it.ageRatingLabel() },
            format.contentWarnings.takeIf { it.isNotEmpty() }
                ?.let { stringResource(R.string.detail_warnings) to it.joinToString(", ") },
            format.languages.takeIf { it.isNotEmpty() }
                ?.let { stringResource(R.string.detail_languages) to es.libretres.ui.languageLabel(it) },
            format.originalTitle?.let { stringResource(R.string.detail_original_title) to it },
        ).forEach { (label, value) ->
            Row(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.width(160.dp),
                )
                Text(text = value, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (format.tags.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            TvLazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(format.tags, key = { it.contentUrl }) { tag ->
                    TvChoiceButton(label = tag.title, selected = false) { onOpenTag(tag) }
                }
            }
        }
        // En televisión el reparto va en su fila: se recorre con el mando y no hace
        // falta esconder nada tras un "ver todos".
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(TvRowGap))
            Text(
                text = stringResource(R.string.detail_cast),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            TvLazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(cast, key = { it.id }) { person ->
                    TvCastMember(person) { onOpenPerson(person) }
                }
            }
        }
    }
}

/** Personaje del reparto en televisión: retrato circular enfocable y su nombre debajo. */
@Composable
private fun TvCastMember(person: CatalogItem, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(112.dp),
    ) {
        TvFocusSurface(
            onClick = onClick,
            shape = CircleShape,
            modifier = Modifier.size(96.dp),
        ) {
            TvArtwork(person.characterUrl, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = person.title,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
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
    Column(
        Modifier
            .fillMaxWidth(0.65f)
            .padding(horizontal = TvHorizontalMargin),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val meta = listOfNotNull(
            detail?.channelTitle,
            detail?.genre,
            detail?.productionYear,
            detail?.ageRating?.ageRatingLabel(),
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
            )
        }
        detail?.claim?.takeIf { it.isNotBlank() }?.let { claim ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = claim,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        detail?.description?.takeIf { it.isNotBlank() }?.let { synopsis ->
            Spacer(Modifier.height(12.dp))
            Text(
                text = synopsis,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(16.dp))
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
        if (suggestion == null && favorite != null) {
            // Sin nada que reproducir, "Mi lista" va sola y se lleva el foco.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TvFavoriteButton(favorite, Modifier.initialFocus())
                extras()
            }
            Spacer(Modifier.height(16.dp))
        } else if (suggestion == null && (detail?.trailer != null || detail?.firstMinutes != null)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                extras()
            }
            Spacer(Modifier.height(16.dp))
        }
        suggestion?.let { target ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onPlay(target.item, false) },
                    modifier = Modifier.initialFocus(),
                ) {
                    Text(
                        text = when (target) {
                            is PlaySuggestion.Continue -> stringResource(R.string.program_continue_episode, target.item.title)
                            is PlaySuggestion.Next -> stringResource(R.string.program_next_episode, target.item.title)
                            is PlaySuggestion.Play -> stringResource(R.string.program_play_episode, target.item.title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (target is PlaySuggestion.Continue) {
                    Button(onClick = { onPlay(target.item, true) }) {
                        Text(stringResource(R.string.action_restart))
                    }
                }
                favorite?.let { TvFavoriteButton(it) }
                extras()
            }
            Spacer(Modifier.height(16.dp))
        }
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
