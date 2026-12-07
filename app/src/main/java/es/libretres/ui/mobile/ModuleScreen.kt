package es.libretres.ui.mobile

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.rememberModuleScreen
import es.libretres.ui.text

/** Lista completa de una fila ("Ver todo"), con rejilla adaptativa y paginación. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    url: String,
    title: String,
    layout: RowLayout,
    size: RowSize,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberModuleScreen(repository, url, title, layout, size, onError)
    val state = screen.state
    val context = LocalContext.current
    val entries by history.entries.collectAsStateWithLifecycle()
    val progressById = remember(entries) { entries.associateBy { it.item.key } }

    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection)) {
        ScreenTopBar(title = state.title.ifBlank { title }, onBack = onBack, scrollBehavior = topBarScroll)
        if (state.isStale) StaleBanner()
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = screen.viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                state.isLoading && state.items.isEmpty() -> LoadingPanel()
                state.items.isEmpty() -> EmptyPanel(
                    message = state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                    onRetry = screen.viewModel::refresh,
                )
                else -> CatalogGrid(
                    items = state.items,
                    layout = layout.gridLayout,
                    onOpen = onOpenItem,
                    progressById = { progressFor(it, progressById) },
                    isLoadingMore = state.isLoadingMore,
                    hasMore = state.hasMore,
                    onLoadMore = screen.viewModel::loadMore,
                )
            }
        }
    }
}

/**
 * Rejilla con paginación: pide más cuando el último visible está a menos de
 * [LOAD_MORE_THRESHOLD] del final.
 */
@Composable
internal fun CatalogGrid(
    items: List<CatalogItem>,
    layout: RowLayout,
    onOpen: (CatalogItem) -> Unit,
    progressById: (CatalogItem) -> Float? = { null },
    isLoadingMore: Boolean = false,
    hasMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
) {
    LoadMoreOnGridScrollEnd(gridState, LOAD_MORE_THRESHOLD, hasMore, onLoadMore)
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = if (layout == RowLayout.POSTER) 110.dp else 160.dp),
        contentPadding = PaddingValues(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            ContentCard(
                item = item,
                layout = layout,
                size = RowSize.L,
                onClick = { onOpen(item) },
                rank = (index + 1).takeIf { layout == RowLayout.RANKED },
                progress = progressById(item),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (isLoadingMore) {
            item(key = "loading-more", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

private const val LOAD_MORE_THRESHOLD = 6
