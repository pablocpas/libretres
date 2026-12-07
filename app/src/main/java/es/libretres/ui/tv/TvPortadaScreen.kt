package es.libretres.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import es.libretres.data.SessionRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.HomeRow
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.HomeSection
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.PortadaUiState
import es.libretres.ui.SectionState
import es.libretres.ui.mobile.progressFor
import es.libretres.ui.rememberPortadaScreen
import es.libretres.ui.text

/** Portada de TV: carrusel destacado arriba y filas horizontales con foco recuperable. */
@Composable
fun TvPortadaScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    url: String,
    title: String,
    /** "Seguir viendo" es local: solo se pinta en la portada raíz. */
    showLocalHistory: Boolean = false,
    /** Para refrescar cuando cambia la sesión (aparecen las filas de la cuenta). */
    session: SessionRepository? = null,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit = { _, _, _, _ -> },
    onOpenLive: (channelId: String, title: String) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberPortadaScreen(
        repository = repository,
        url = url,
        history = history.takeIf { showLocalHistory },
        onError = onError,
        session = session,
    )
    TvPortadaContent(
        state = screen.state,
        resumable = if (showLocalHistory) screen.resumable else emptyList(),
        title = title,
        onOpenItem = onOpenItem,
        onOpenRow = onOpenRow,
        onOpenLive = onOpenLive,
        onRetrySection = screen.viewModel::retrySection,
        onRetry = screen.viewModel::refresh,
        onLoadMore = screen.viewModel::loadMore,
    )
}

@Composable
internal fun TvPortadaContent(
    state: PortadaUiState,
    resumable: List<WatchEntry>,
    title: String,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit = { _, _, _, _ -> },
    onOpenLive: (channelId: String, title: String) -> Unit,
    onRetrySection: (HomeRow) -> Unit = {},
    onRetry: () -> Unit = {},
    onLoadMore: () -> Unit = {},
) {
    val context = LocalContext.current
    val progressById = remember(resumable) { resumable.associateBy { it.item.key } }
    val firstRowFocus = remember { FocusRequester() }
    val firstLoadedId = state.sections.firstOrNull { it.state is SectionState.Loaded }?.row?.id
    LaunchedEffect(firstLoadedId) {
        if (firstLoadedId != null) runCatching { firstRowFocus.requestFocus() }
    }

    val screenTitle = state.title.ifBlank { title }
    when {
        state.isLoading && state.sections.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
        state.sections.isEmpty() -> TvCenterMessage(
            state.error?.text(context) ?: stringResource(R.string.state_empty_home),
            onRetry,
        )
        state.gridRow != null -> Column(Modifier.fillMaxSize()) {
            if (screenTitle.isNotBlank()) TvScreenTitle(screenTitle)
            TvItemGrid(
                items = state.gridItems,
                layout = state.gridRow.layout,
                onOpen = onOpenItem,
                progressById = { progressFor(it, progressById) },
                hasMore = state.gridHasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
            )
        }
        else -> {
            val firstId = state.sections.first().row.id
            LazyColumn(
                contentPadding = PaddingValues(bottom = TvVerticalMargin),
                verticalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (screenTitle.isNotBlank()) {
                    item(key = "title") { TvScreenTitle(screenTitle) }
                } else {
                    item(key = "top") { Spacer(Modifier.height(TvVerticalMargin)) }
                }
                items(state.sections, key = { it.row.id }, contentType = { it.row.layout }) { section ->
                    if (resumable.isNotEmpty() && section.row.id == firstId && section.row.layout != RowLayout.HERO) {
                        TvContinueWatching(resumable, onOpenItem)
                        Spacer(Modifier.height(28.dp))
                    }
                    TvSectionBlock(
                        section = section,
                        channels = state.channels,
                        progressById = progressById,
                        onOpenItem = onOpenItem,
                        onOpenRow = onOpenRow,
                        onOpenLive = onOpenLive,
                        onRetry = { onRetrySection(section.row) },
                        modifier = Modifier.animateItem(),
                        rowFocusRequester = firstRowFocus.takeIf { section.row.id == firstLoadedId },
                    )
                    if (resumable.isNotEmpty() && section.row.id == firstId && section.row.layout == RowLayout.HERO) {
                        Spacer(Modifier.height(28.dp))
                        TvContinueWatching(resumable, onOpenItem)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvContinueWatching(entries: List<WatchEntry>, onOpenItem: (CatalogItem) -> Unit) {
    TvRow(
        title = stringResource(R.string.continue_watching),
        items = entries,
        topPadding = 0.dp,
        key = { _, entry -> entry.item.key },
    ) { _, entry ->
        TvItemCard(
            item = entry.item,
            layout = RowLayout.LANDSCAPE,
            size = RowSize.L,
            onClick = { onOpenItem(entry.item) },
            progress = entry.progress,
        )
    }
}

@Composable
private fun TvSectionBlock(
    section: HomeSection,
    channels: Map<String, Channel>,
    progressById: Map<String, WatchEntry>,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit,
    onOpenLive: (channelId: String, title: String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    rowFocusRequester: FocusRequester? = null,
) {
    val context = LocalContext.current
    val layout = section.row.layout
    val contentUrl = section.row.contentUrl
    val rowModifier = rowFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
    Column(modifier) {
        when (val state = section.state) {
            SectionState.Loading -> {
                if (layout != RowLayout.HERO && section.title.isNotBlank() && !section.row.hideTitle) {
                    TvSectionTitle(section.title)
                    Spacer(Modifier.height(12.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.padding(TvRowPadding),
                ) {
                    val cardWidth = layout.tvCardWidth().takeIf { it > 0.dp } ?: TvLandscapeWidth
                    repeat(if (layout == RowLayout.HERO) 2 else 4) {
                        Box(
                            modifier = Modifier
                                .width(cardWidth)
                                .aspectRatio(layout.aspectRatio.takeIf { it > 0f } ?: (16f / 9f))
                                .clip(TvCardShape)
                                .background(MaterialTheme.colorScheme.surface),
                        )
                    }
                }
            }
            is SectionState.Failed -> {
                if (section.title.isNotBlank() && !section.row.hideTitle) {
                    TvSectionTitle(section.title)
                    Spacer(Modifier.height(12.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(TvRowPadding),
                ) {
                    Text(state.error.text(context), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
            }
            is SectionState.Loaded -> {
                if (state.items.isEmpty()) return
                when (layout) {
                    RowLayout.HERO -> TvHeroRow(state.items, onOpenItem, rowModifier)
                    RowLayout.CHANNEL -> TvRow(
                        title = section.title,
                        items = state.items,
                        rowModifier = rowModifier,
                        hideTitle = section.row.hideTitle,
                        topPadding = 0.dp,
                        key = { _, item -> item.id },
                    ) { _, item ->
                        TvChannelCard(
                            title = item.title,
                            channel = channels[item.id],
                            fallbackLogoUrl = item.channelLogoUrl,
                            onClick = { onOpenLive(item.id, item.title) },
                        )
                    }
                    RowLayout.CATEGORY -> TvRow(
                        title = section.title,
                        items = state.items,
                        rowModifier = rowModifier,
                        hideTitle = section.row.hideTitle,
                        topPadding = 0.dp,
                        key = { _, item -> item.id },
                    ) { _, item ->
                        TvChoiceButton(item.title, selected = false) { onOpenItem(item) }
                    }
                    else -> TvRow(
                        title = section.title,
                        items = state.items,
                        rowModifier = rowModifier,
                        hideTitle = section.row.hideTitle,
                        topPadding = 0.dp,
                        key = { _, item -> item.id },
                        trailing = contentUrl?.let { url ->
                            {
                                item(key = "see-all") {
                                    TvSeeAllCard(layout) {
                                        onOpenRow(url, section.title, layout, section.row.size)
                                    }
                                }
                            }
                        },
                    ) { index, item ->
                        TvItemCard(
                            item = item,
                            layout = layout,
                            size = section.row.size,
                            onClick = { onOpenItem(item) },
                            progress = progressFor(item, progressById),
                            rank = (index + 1).takeIf { layout == RowLayout.RANKED },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Destacados como fila de tarjetas anchas con el título superpuesto, al estilo
 * de OpenRTVE: sin banner a pantalla completa, así se ven varias filas de golpe.
 */
@Composable
private fun TvHeroRow(items: List<CatalogItem>, onOpenItem: (CatalogItem) -> Unit, modifier: Modifier) {
    LazyRow(
        contentPadding = TvRowPadding,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier.focusRestorer(),
    ) {
        items(items, key = { it.id }) { item ->
            TvHeroCard(item, onClick = { onOpenItem(item) })
        }
    }
}

@Composable
private fun TvHeroCard(item: CatalogItem, onClick: () -> Unit) {
    val live = item.live
    TvFocusSurface(onClick = onClick, modifier = Modifier.width(TvHeroWidth).aspectRatio(16f / 9f)) {
        TvArtwork(item.imageFor(RowLayout.HERO, RowSize.XL), Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))),
        )
        item.channelLogoUrl?.let { TvChannelLogo(it, Modifier.align(Alignment.TopStart)) }
        if (live != null) {
            val now = LocalNowMillis.current
            live.takeIf { it.isOnAirAt(now) }?.progressAt(now)?.let {
                TvProgressStrip(it, Modifier.align(Alignment.BottomCenter))
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
        ) {
            if (live != null && live.isOnAirAt(LocalNowMillis.current)) {
                TvLiveDot(Modifier.padding(bottom = 4.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            (item.subtitle ?: item.claim)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
