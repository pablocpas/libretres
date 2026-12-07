package es.libretres.ui.tv

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.mobile.progressFor
import es.libretres.ui.rememberModuleScreen
import es.libretres.ui.text

/** Lista completa de una fila ("Ver todo") en TV: rejilla enfocable con paginación. */
@Composable
fun TvModuleScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    url: String,
    title: String,
    layout: RowLayout,
    size: RowSize,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberModuleScreen(repository, url, title, layout, size, onError)
    val state = screen.state
    val context = LocalContext.current
    val entries by history.entries.collectAsStateWithLifecycle()
    val progressById = remember(entries) { entries.associateBy { it.item.key } }

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(state.title.ifBlank { title })
        when {
            state.isLoading && state.items.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
            state.items.isEmpty() -> TvCenterMessage(
                state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                screen.viewModel::refresh,
            )
            else -> TvItemGrid(
                items = state.items,
                layout = layout,
                onOpen = onOpenItem,
                progressById = { progressFor(it, progressById) },
                hasMore = state.hasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = screen.viewModel::loadMore,
            )
        }
    }
}
