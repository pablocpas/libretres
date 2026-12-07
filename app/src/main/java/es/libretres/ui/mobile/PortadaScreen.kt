package es.libretres.ui.mobile

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import es.libretres.ui.portadaTitle
import es.libretres.ui.labelRes
import es.libretres.domain.SortOrder
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.HomeSection
import es.libretres.ui.PortadaUiState
import es.libretres.ui.SectionState
import es.libretres.ui.rememberPortadaScreen
import es.libretres.ui.text
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import es.libretres.ui.RootReselectionEffect

/**
 * Portada de una página con filas: la principal, la de un canal, una categoría o
 * los últimos 7 días. Cada fila se pinta según su presentación editorial.
 */
@Composable
fun PortadaScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    url: String,
    title: String,
    /** "Seguir viendo" es local: solo se pinta en la portada raíz, no en cada subpágina. */
    showLocalHistory: Boolean = false,
    /** Portada raíz: el destacado va a sangre por debajo de la barra de estado. */
    immersive: Boolean = false,
    /** Para refrescar cuando cambia la sesión (aparecen las filas de la cuenta). */
    session: es.libretres.data.SessionRepository? = null,
    onBack: (() -> Unit)?,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit,
    onOpenLive: (channelId: String, title: String) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onError: (String) -> Unit,
    reselectRequest: Int = 0,
    /** Menú de "Seguir viendo": continuar, desde el inicio y quitar. */
    onResume: (CatalogItem) -> Unit = onOpenItem,
    onRestart: (CatalogItem) -> Unit = onResume,
    onRemoveFromHistory: (CatalogItem) -> Unit = {},
) {
    val screen = rememberPortadaScreen(
        repository = repository,
        url = url,
        history = history.takeIf { showLocalHistory },
        onError = onError,
        session = session,
    )
    PortadaContent(
        state = screen.state,
        resumable = if (showLocalHistory) screen.resumable else emptyList(),
        title = title,
        immersive = immersive,
        onBack = onBack,
        onOpenItem = onOpenItem,
        onOpenRow = onOpenRow,
        onOpenLive = onOpenLive,
        onOpenSettings = onOpenSettings,
        onRetrySection = screen.viewModel::retrySection,
        onRetry = screen.viewModel::refresh,
        onLoadMore = screen.viewModel::loadMore,
        onSort = screen.viewModel::setSort,
        reselectRequest = reselectRequest,
        onResume = onResume,
        onRestart = onRestart,
        onRemoveFromHistory = onRemoveFromHistory,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PortadaContent(
    state: PortadaUiState,
    resumable: List<WatchEntry>,
    title: String,
    immersive: Boolean = false,
    onBack: (() -> Unit)?,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit,
    onOpenLive: (channelId: String, title: String) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onRetrySection: (es.libretres.domain.HomeRow) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit = {},
    onSort: (SortOrder) -> Unit = {},
    reselectRequest: Int = 0,
    onResume: (CatalogItem) -> Unit = onOpenItem,
    onRestart: (CatalogItem) -> Unit = onResume,
    onRemoveFromHistory: (CatalogItem) -> Unit = {},
) {
    val context = LocalContext.current
    // La portada raíz publica como título el nombre del servicio ("atresplayer");
    // aquí se enseña el de la app. En un canal o una categoría, el nombre que se tocó.
    val screenTitle = if (immersive) stringResource(R.string.app_name) else portadaTitle(title, state.title)
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    RootReselectionEffect(reselectRequest) {
        if (state.gridRow != null) gridState.animateScrollToItem(0) else listState.animateScrollToItem(0)
    }
    // Otro orden es otra lista: se empieza por arriba.
    LaunchedEffect(state.gridSort) { if (state.gridSort != null) gridState.scrollToItem(0) }
    val showBrand by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 200 }
    }

    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection)) {
        if (!immersive) {
            ScreenTopBar(
                title = screenTitle,
                onBack = onBack,
                scrollBehavior = topBarScroll,
                actions = { onOpenSettings?.let { SettingsIconButton(it) } },
            )
        }
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRetry,
            modifier = Modifier.fillMaxSize(),
        ) {
            val gridRow = state.gridRow
            when {
                state.isLoading && state.sections.isEmpty() -> LoadingPanel()
                state.sections.isEmpty() -> EmptyPanel(
                    message = state.error?.text(context) ?: stringResource(R.string.state_empty_home),
                    onRetry = onRetry,
                )
                // Una página con una sola fila (una categoría, un género) se ve mucho mejor
                // como rejilla que como un carrusel de un único elemento que hay que arrastrar.
                gridRow != null -> Column(Modifier.fillMaxSize()) {
                    if (state.sortOptions.isNotEmpty()) {
                        SortChips(state.sortOptions, state.currentSort, onSort)
                    }
                    val gridSection = state.sections.firstOrNull { it.row.id == gridRow.id }?.state
                    when {
                        gridSection is SectionState.Failed -> EmptyPanel(
                            message = gridSection.error.text(context),
                            onRetry = { onRetrySection(gridRow) },
                        )
                        gridSection is SectionState.Loading -> LoadingPanel()
                        // Una lista vacía desaparece de `sections`: se dice en vez de cargar sin fin.
                        state.gridItems.isEmpty() -> EmptyPanel(
                            message = stringResource(R.string.state_empty_module),
                            onRetry = onRetry,
                        )
                        else -> CatalogGrid(
                            items = state.gridItems,
                            layout = gridRow.layout.gridLayout,
                            onOpen = onOpenItem,
                            isLoadingMore = state.isLoadingMore,
                            hasMore = state.gridHasMore,
                            onLoadMore = onLoadMore,
                            gridState = gridState,
                        )
                    }
                }
                else -> {
                    val hero = state.sections.firstOrNull { it.row.layout == RowLayout.HERO }
                        ?.takeIf { it.state !is SectionState.Failed }
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        // El destacado de cabecera llega hasta los bordes, bajo la barra de estado.
                        // Mientras carga se reserva su sitio: si no, las filas de debajo subían
                        // y, al llegar el destacado, saltaban una pantalla.
                        if (hero != null) {
                            item(key = "hero-${hero.row.id}") {
                                when (val heroState = hero.state) {
                                    is SectionState.Loaded -> HeroPager(
                                        items = heroState.items,
                                        onClick = onOpenItem,
                                        fullBleed = immersive,
                                    )
                                    else -> HeroPlaceholder(fullBleed = immersive)
                                }
                            }
                        } else if (immersive) {
                            item(key = "top-space") { Spacer(Modifier.statusBarsPadding().height(48.dp)) }
                        }
                        if (state.isStale) {
                            item(key = "stale") { StaleBanner() }
                        }
                        if (resumable.isNotEmpty()) {
                            item(key = "continue") {
                                ContinueWatchingRow(
                                    entries = resumable,
                                    onResume = onResume,
                                    onRestart = onRestart,
                                    onOpenDetails = onOpenItem,
                                    onRemove = onRemoveFromHistory,
                                    // Aparece sin fundido: llega al volver del reproductor.
                                    modifier = Modifier.animateItem(fadeInSpec = null),
                                )
                            }
                        }
                        state.sections.forEach { section ->
                            if (section.row.layout == RowLayout.HERO) return@forEach
                            val key = "row-${section.row.id}-${section.row.contentUrl}"
                            // Cuando una tarjeta pasa de una a dos líneas de título, la fila cambia
                            // de alto: animar la recolocación evita el salto de todo lo de abajo.
                            item(key = key, contentType = section.row.layout) {
                                SectionBlock(
                                    section = section,
                                    channels = state.channels,
                                    onOpenItem = onOpenItem,
                                    onOpenRow = onOpenRow,
                                    onOpenLive = onOpenLive,
                                    onRetrySection = onRetrySection,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
            // La marca y el acceso a Ajustes flotan sobre el destacado y siguen visibles
            // en carga o fallo para que Ajustes no desaparezca nunca.
            if (immersive) {
                val brandVisible = showBrand || state.isLoading || state.sections.isEmpty()
                androidx.compose.animation.AnimatedVisibility(
                    visible = brandVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    ImmersiveBrandBar(title = screenTitle, onOpenSettings = onOpenSettings)
                }
                // Sin la marca, la hora y los iconos quedaban encima de las carátulas: la
                // barra de estado lleva fondo en cuanto el destacado se va.
                androidx.compose.animation.AnimatedVisibility(
                    visible = !brandVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)),
                    )
                }
            }
        }
    }
}

/** Aviso de que se enseña la última copia guardada porque la red no responde. */
@Composable
internal fun StaleBanner() {
    Text(
        text = stringResource(R.string.state_stale),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp),
    )
}

/** Fila en carga: su rótulo y tres tarjetas vacías del tamaño que tendrán las de verdad. */
@Composable
private fun PlaceholderRow(section: HomeSection, modifier: Modifier = Modifier) {
    val layout = section.row.layout
    val width = when (layout) {
        RowLayout.CHANNEL -> cardWidth(RowLayout.CHANNEL, RowSize.L)
        RowLayout.CATEGORY -> cardWidth(RowLayout.CATEGORY, RowSize.L)
        else -> cardWidth(layout, section.row.size)
    }
    if (width <= 0.dp) return
    Column(modifier) {
        if (section.title.isNotBlank() && !section.row.hideTitle) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = ScreenPadding, end = 4.dp, bottom = 12.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = ScreenPadding),
        ) {
            repeat(3) {
                Box(
                    Modifier
                        .width(width)
                        .aspectRatio(if (layout == RowLayout.CATEGORY) RowLayout.CATEGORY.aspectRatio else layout.artworkAspectRatio)
                        .clip(CardShape)
                        .background(MaterialTheme.colorScheme.surface),
                )
            }
        }
    }
}

/** Sitio del destacado mientras carga: mismo alto que el carrusel, sin nada dentro. */
@Composable
private fun HeroPlaceholder(fullBleed: Boolean = true) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(if (fullBleed) 4f / 3f else 16f / 9f)
            .background(MaterialTheme.colorScheme.surface),
    )
}

/**
 * Nombre de la app y ajustes sobre el destacado, con un velo para que se lean sobre
 * cualquier imagen. Lleva el inset de la barra de estado: el destacado va debajo.
 */
@Composable
private fun ImmersiveBrandBar(title: String, onOpenSettings: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent))
            .statusBarsPadding()
            .padding(start = ScreenPadding, end = 4.dp)
            .height(48.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        if (onOpenSettings != null) SettingsIconButton(onOpenSettings, tint = Color.White)
    }
}

@Composable
private fun SectionBlock(
    section: HomeSection,
    channels: Map<String, Channel>,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenRow: (url: String, title: String, layout: RowLayout, size: RowSize) -> Unit,
    onOpenLive: (channelId: String, title: String) -> Unit,
    onRetrySection: (es.libretres.domain.HomeRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val url = section.row.contentUrl ?: return
    val seeAll: (() -> Unit)? = { onOpenRow(url, section.title, section.row.layout, section.row.size) }
    when (val state = section.state) {
        // Mientras carga, la fila ya ocupa su sitio: la portada tiene su forma desde el
        // primer instante y las tarjetas aparecen donde van, sin empujar nada.
        SectionState.Loading -> PlaceholderRow(section, modifier)
        is SectionState.Failed -> SectionRetry(section.title, state, topPadding = 0.dp) { onRetrySection(section.row) }
        is SectionState.Loaded -> when (section.row.layout) {
            RowLayout.CHANNEL -> SectionRow(
                title = section.title,
                items = state.items,
                onSeeAll = null,
                modifier = modifier,
                hideTitle = section.row.hideTitle,
                topPadding = 0.dp,
                key = { _, item -> item.id },
            ) { _, item ->
                val channel = channels[item.id]
                ChannelCard(
                    title = item.title,
                    logoUrl = channel?.logoUrl ?: item.channelLogoUrl,
                    whiteLogoUrl = channel?.whiteLogoUrl,
                    color = channel?.color,
                    onClick = { onOpenLive(item.id, item.title) },
                )
            }
            RowLayout.CATEGORY -> SectionRow(
                title = section.title,
                items = state.items,
                onSeeAll = null,
                modifier = modifier,
                hideTitle = section.row.hideTitle,
                topPadding = 0.dp,
                key = { _, item -> item.id },
            ) { _, item ->
                TagChip(label = item.title, onClick = { onOpenItem(item) })
            }
            else -> SectionRow(
                title = section.title,
                items = state.items,
                onSeeAll = seeAll,
                modifier = modifier,
                hideTitle = section.row.hideTitle,
                topPadding = 0.dp,
                key = { _, item -> item.id },
            ) { index, item ->
                ContentCard(
                    item = item,
                    layout = section.row.layout,
                    size = section.row.size,
                    onClick = { onOpenItem(item) },
                    rank = (index + 1).takeIf { section.row.layout == RowLayout.RANKED },
                )
            }
        }
    }
}

@Composable
internal fun SectionRetry(
    title: String,
    state: SectionState.Failed,
    topPadding: Dp = 16.dp,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.padding(top = topPadding, start = ScreenPadding, end = ScreenPadding)) {
        if (title.isNotBlank()) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.error.text(context),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

/**
 * Orden de una categoría completa, con las opciones del botón «Filtrar» de la app
 * oficial; aquí, a la vista, como pastillas de una sola elección.
 */
@Composable
private fun SortChips(options: List<SortOrder>, selected: SortOrder, onSelect: (SortOrder) -> Unit) {
    val label = stringResource(R.string.sort_label)
    LazyRow(
        contentPadding = PaddingValues(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label },
    ) {
        items(options, key = { it.name }) { order ->
            FilterChip(
                selected = order == selected,
                onClick = { onSelect(order) },
                label = { Text(stringResource(order.labelRes())) },
            )
        }
    }
}

