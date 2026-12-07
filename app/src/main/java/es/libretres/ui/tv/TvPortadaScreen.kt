package es.libretres.ui.tv

import es.libretres.ui.portadaTitle
import es.libretres.ui.labelRes
import es.libretres.domain.SortOrder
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
import es.libretres.ui.RootReselectionEffect
import es.libretres.data.Favorites
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState

/**
 * Portada de TV: carrusel destacado arriba y filas horizontales con foco
 * recuperable. El foco inicial va a la primera fila con contenido y, al volver
 * atrás, a la tarjeta en la que estaba el usuario.
 */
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
    /** "Seguir viendo": continuar al pulsar; con pulsación larga, empezar de nuevo, ficha o quitar. */
    onResume: (CatalogItem) -> Unit = onOpenItem,
    onRestart: (CatalogItem) -> Unit = onResume,
    onRemoveFromHistory: (CatalogItem) -> Unit = {},
    reselectRequest: Int = 0,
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
        onSort = screen.viewModel::setSort,
        onResume = onResume,
        onRestart = onRestart,
        onRemoveFromHistory = onRemoveFromHistory,
        reselectRequest = reselectRequest,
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
    onSort: (SortOrder) -> Unit = {},
    onResume: (CatalogItem) -> Unit = onOpenItem,
    onRestart: (CatalogItem) -> Unit = onResume,
    onRemoveFromHistory: (CatalogItem) -> Unit = {},
    reselectRequest: Int = 0,
) {
    val context = LocalContext.current
    val progressById = remember(resumable) { resumable.associateBy { it.item.key } }
    // Las filas cargan en paralelo: el foco se coloca una sola vez por entrada en la
    // pantalla (al abrirla o al volver atrás) y nunca se mueve mientras el usuario
    // ya navega. Vuelve a la tarjeta donde estaba; si ya no existe, a su fila; si
    // tampoco, a la primera fila con contenido.
    var focusedRowId by rememberSaveable { mutableStateOf<Int?>(null) }
    var focusedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusPlaced by remember { mutableStateOf(false) }
    val restoreFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val focusTarget = focusedRowId?.takeIf { id ->
        id == CONTINUE_ROW_ID && resumable.isNotEmpty() || state.sections.any { it.row.id == id && it.isFocusable }
    } ?: state.sections.firstOrNull { it.isFocusable }?.row?.id
    val itemTarget = focusedItemKey?.takeIf { key ->
        focusTarget == focusedRowId && key in focusKeys(focusTarget, state.sections, resumable)
    }
    LaunchedEffect(focusTarget, itemTarget) {
        if (focusTarget != null && state.gridRow == null) requestFocusUntilGranted(restoreFocus) { focusPlaced }
    }
    fun rowModifier(rowId: Int): Modifier = Modifier
        .onFocusChanged {
            if (it.hasFocus) {
                focusedRowId = rowId
                focusPlaced = true
            }
        }
        .then(if (rowId == focusTarget && itemTarget == null) Modifier.focusRequester(restoreFocus) else Modifier)
    fun itemModifier(rowId: Int, key: String): Modifier = Modifier
        .onFocusChanged { if (it.hasFocus) focusedItemKey = key }
        .then(if (rowId == focusTarget && key == itemTarget) Modifier.focusRequester(restoreFocus) else Modifier)

    // Repetir Inicio en el menú vuelve arriba y a la primera fila.
    RootReselectionEffect(reselectRequest) {
        focusedRowId = null
        focusedItemKey = null
        focusPlaced = false
        if (state.gridRow != null) {
            gridState.scrollToItem(0)
            return@RootReselectionEffect
        }
        listState.scrollToItem(0)
        if (state.sections.any { it.isFocusable }) requestFocusUntilGranted(restoreFocus) { focusPlaced }
    }

    val screenTitle = portadaTitle(title, state.title)
    // Otro orden es otra lista: se empieza por arriba.
    LaunchedEffect(state.gridSort) { if (state.gridSort != null) gridState.scrollToItem(0) }
    when {
        state.isLoading && state.sections.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
        state.sections.isEmpty() -> TvCenterMessage(
            state.error?.text(context) ?: stringResource(R.string.state_empty_home),
            onRetry,
        )
        state.gridRow != null -> Column(Modifier.fillMaxSize()) {
            if (screenTitle.isNotBlank()) TvScreenTitle(screenTitle)
            // El orden de una categoría completa, como «Filtrar» en la app oficial;
            // el foco empieza en la rejilla y se sube a él con el mando.
            if (state.sortOptions.isNotEmpty()) {
                TvLazyRow(
                    contentPadding = TvRowPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .focusRestorer(),
                ) {
                    items(state.sortOptions, key = { it.name }) { order ->
                        TvChoiceButton(stringResource(order.labelRes()), order == state.currentSort) { onSort(order) }
                    }
                }
            }
            TvItemGrid(
                items = state.gridItems,
                layout = state.gridRow.layout,
                onOpen = onOpenItem,
                progressById = { progressFor(it, progressById) },
                hasMore = state.gridHasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                gridState = gridState,
            )
        }
        else -> {
            val firstId = state.sections.first().row.id
            val continueWatching: @Composable () -> Unit = {
                TvContinueWatching(
                    entries = resumable,
                    onResume = onResume,
                    onRestart = onRestart,
                    onOpenDetails = onOpenItem,
                    onRemove = onRemoveFromHistory,
                    modifier = rowModifier(CONTINUE_ROW_ID),
                    itemModifier = { itemModifier(CONTINUE_ROW_ID, it) },
                )
            }
            // Google TV: la fila enfocada sube arriba con su título entero (ver TvScrolling).
            ProvideTvVerticalScroll { LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = TvVerticalMargin),
                verticalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.fillMaxSize().tvTopFade(),
            ) {
                if (screenTitle.isNotBlank()) {
                    item(key = "title") { TvScreenTitle(screenTitle) }
                } else {
                    item(key = "top") { Spacer(Modifier.height(TvVerticalMargin)) }
                }
                items(state.sections, key = { it.row.id }, contentType = { it.row.layout }) { section ->
                    if (resumable.isNotEmpty() && section.row.id == firstId && section.row.layout != RowLayout.HERO) {
                        continueWatching()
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
                        // Las filas se recolocan con animación si otra cambia de alto.
                        modifier = Modifier.animateItem(),
                        rowModifier = rowModifier(section.row.id),
                        itemModifier = { key -> itemModifier(section.row.id, key) },
                    )
                    if (resumable.isNotEmpty() && section.row.id == firstId && section.row.layout == RowLayout.HERO) {
                        Spacer(Modifier.height(28.dp))
                        continueWatching()
                    }
                }
            } }
        }
    }
}

@Composable
private fun TvContinueWatching(
    entries: List<WatchEntry>,
    onResume: (CatalogItem) -> Unit,
    onRestart: (CatalogItem) -> Unit,
    onOpenDetails: (CatalogItem) -> Unit,
    onRemove: (CatalogItem) -> Unit,
    modifier: Modifier,
    itemModifier: (key: String) -> Modifier,
) {
    var options by remember { mutableStateOf<CatalogItem?>(null) }
    TvRow(
        title = stringResource(R.string.continue_watching),
        items = entries,
        rowModifier = modifier,
        topPadding = 0.dp,
        key = { _, entry -> entry.item.key },
    ) { _, entry ->
        TvItemCard(
            item = entry.item,
            layout = RowLayout.LANDSCAPE,
            size = RowSize.L,
            onClick = { onResume(entry.item) },
            progress = entry.progress,
            onLongClick = { options = entry.item },
            modifier = itemModifier(entry.item.key),
        )
    }
    options?.let { item ->
        // Con el menú general disponible, aquí también se puede guardar en "Mi lista".
        val favorites = LocalTvItemMenu.current?.favorites
        val listed = favorites?.isListed(item)
        TvOptionsDialog(
            title = item.title,
            options = listOfNotNull(
                TvOption(stringResource(R.string.action_continue)) { options = null; onResume(item) },
                TvOption(stringResource(R.string.action_restart)) { options = null; onRestart(item) },
                TvOption(stringResource(R.string.continue_open_details)) { options = null; onOpenDetails(item) },
                favorites?.takeIf { Favorites.canAdd(item) }?.let {
                    TvOption(stringResource(if (listed == true) R.string.favorites_remove else R.string.favorites_add)) {
                        options = null
                        it.toggle(item)
                    }
                },
                TvOption(stringResource(R.string.continue_remove)) { options = null; onRemove(item) },
            ),
            onDismiss = { options = null },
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
    /** Recuerda si el foco está en esta fila y la recupera al volver (ver TvPortadaContent). */
    rowModifier: Modifier = Modifier,
    itemModifier: (key: String) -> Modifier = { Modifier },
) {
    val context = LocalContext.current
    val layout = section.row.layout
    val contentUrl = section.row.contentUrl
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
                    RowLayout.HERO -> TvHeroRow(state.items, onOpenItem, rowModifier, itemModifier)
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
                            modifier = itemModifier(item.id),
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
                        TvChoiceButton(item.title, selected = false, modifier = itemModifier(item.id)) { onOpenItem(item) }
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
                            modifier = itemModifier(item.id),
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
private fun TvHeroRow(
    items: List<CatalogItem>,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier,
    itemModifier: (key: String) -> Modifier,
) {
    TvLazyRow(
        contentPadding = TvRowPadding,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier.focusRestorer(),
    ) {
        items(items, key = { it.id }) { item ->
            TvHeroCard(item, onClick = { onOpenItem(item) }, modifier = itemModifier(item.id))
        }
    }
}

@Composable
private fun TvHeroCard(item: CatalogItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val live = item.live
    TvFocusSurface(
        onClick = onClick,
        modifier = modifier.width(TvHeroWidth).aspectRatio(16f / 9f),
        onLongClick = itemMenuLongClick(item),
    ) {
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

/** Claves de las tarjetas de una fila, para saber si la que tenía el foco sigue ahí. */
private fun focusKeys(rowId: Int?, sections: List<HomeSection>, resumable: List<WatchEntry>): Set<String> = when (rowId) {
    null -> emptySet()
    CONTINUE_ROW_ID -> resumable.mapTo(mutableSetOf()) { it.item.key }
    else -> when (val state = sections.firstOrNull { it.row.id == rowId }?.state) {
        is SectionState.Loaded -> state.items.mapTo(mutableSetOf()) { it.id }
        else -> emptySet()
    }
}

/** Las filas que ya pintan algo enfocable. */
private val HomeSection.isFocusable: Boolean
    get() = (state as? SectionState.Loaded)?.items?.isNotEmpty() == true

/** "Seguir viendo" no es una fila de la portada: id propio fuera del rango de las filas. */
private const val CONTINUE_ROW_ID = -2
