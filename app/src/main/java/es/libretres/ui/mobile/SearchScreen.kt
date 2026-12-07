package es.libretres.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.ui.ResultsState
import es.libretres.ui.SearchUiState
import es.libretres.ui.rememberSearchScreen
import es.libretres.ui.text
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import es.libretres.ui.RootReselectionEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.withFrameNanos

/** Buscador: campo de texto, pestañas por tipo y resultados en rejilla. */
@Composable
fun SearchScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
    reselectRequest: Int = 0,
    /** Lo que se ve antes de escribir: en el móvil, canales y categorías (Explorar). */
    browse: (@Composable (reselectRequest: Int) -> Unit)? = null,
) {
    val screen = rememberSearchScreen(repository, onError)
    SearchContent(
        state = screen.state,
        history = history,
        onQueryChange = screen.viewModel::setQuery,
        onClear = screen.viewModel::clearQuery,
        onSelectEntity = screen.viewModel::selectEntity,
        onRetry = screen.viewModel::retry,
        onLoadMore = screen.viewModel::loadMore,
        onOpenItem = onOpenItem,
        reselectRequest = reselectRequest,
        browse = browse,
    )
}

@Composable
internal fun SearchContent(
    state: SearchUiState,
    history: WatchHistory,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSelectEntity: (es.libretres.domain.SearchEntity) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    reselectRequest: Int = 0,
    browse: (@Composable (reselectRequest: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Repetir Buscar enfoca el campo y abre el teclado, conservando la consulta.
    val field = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    RootReselectionEffect(reselectRequest) {
        gridState.scrollToItem(0)
        field.requestFocus()
        withFrameNanos { }
        keyboard?.show()
    }
    val entries by history.entries.collectAsStateWithLifecycle()
    val progressById = remember(entries) { entries.associateBy { it.item.key } }
    // Con algo escrito, Atrás borra la búsqueda y vuelve a explorar, como en la app oficial
    // al vaciar el campo; sin nada escrito, Atrás hace lo de siempre.
    BackHandler(enabled = browse != null && state.query.isNotEmpty()) { onClear() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear))
                    }
                }
            },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenPadding, vertical = 12.dp)
                .focusRequester(field),
        )
        // Las pestañas de tipo (Formatos, Capítulos…) son de los resultados: sin búsqueda
        // no filtran nada, y la app oficial también las esconde.
        if (state.isTextSearch && state.entities.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // La API publica dos pestañas con el mismo `entityType` ("Formatos" y
                // "Pódcast" son ambas ATPFormat): usar el tipo como clave duplicaba
                // claves y tumbaba la pantalla. La URL de la fila sí es única.
                items(state.entities, key = { it.contentUrl }) { entity ->
                    FilterChip(
                        selected = entity == state.selectedEntity,
                        onClick = { onSelectEntity(entity) },
                        label = { Text(entity.title) },
                    )
                }
            }
        }
        if (state.results is ResultsState.Loading && state.items.isNotEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        when {
            !state.isTextSearch && browse != null && state.query.isEmpty() -> browse(reselectRequest)
            !state.isTextSearch -> EmptyPanel(
                message = stringResource(R.string.search_prompt, SearchUiState.MIN_QUERY_LENGTH),
            )
            state.results is ResultsState.Loading -> LoadingPanel()
            state.results is ResultsState.Failed -> EmptyPanel(
                message = state.results.error.text(context),
                onRetry = onRetry,
            )
            state.items.isEmpty() -> EmptyPanel(message = stringResource(R.string.search_empty))
            else -> CatalogGrid(
                items = state.items,
                layout = rowLayoutFor(state),
                onOpen = onOpenItem,
                progressById = { progressFor(it, progressById) },
                isLoadingMore = state.isLoadingMore,
                hasMore = state.hasMore,
                onLoadMore = onLoadMore,
                gridState = gridState,
            )
        }
    }
}

/** Los capítulos y los clips se ven apaisados; los formatos y las caras, en vertical/cuadrado. */
private fun rowLayoutFor(state: SearchUiState): RowLayout = when (state.selectedEntity?.entityType) {
    "ATPFormat" -> RowLayout.POSTER
    "ATPCharacter" -> RowLayout.SQUARE
    else -> RowLayout.LANDSCAPE
}
