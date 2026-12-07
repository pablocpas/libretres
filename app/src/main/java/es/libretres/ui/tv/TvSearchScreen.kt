package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.ui.ResultsState
import es.libretres.ui.SearchUiState
import es.libretres.ui.rememberSearchScreen
import es.libretres.ui.text

/** Búsqueda en TV: campo arriba, pestañas por tipo en una fila y rejilla paginada debajo. */
@Composable
fun TvSearchScreen(
    repository: CatalogRepository,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberSearchScreen(repository, onError)
    val viewModel = screen.viewModel
    val state = screen.state
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.tab_search))
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            singleLine = true,
            placeholder = { androidx.compose.material3.Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .padding(start = TvHorizontalMargin)
                .initialFocus(),
        )
        Spacer(Modifier.height(16.dp))
        if (state.entities.isNotEmpty()) {
            // Fila desplazable: un Row normal aplasta el último filtro.
            LazyRow(
                contentPadding = TvRowPadding,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(state.entities, key = { it.contentUrl }) { entity ->
                    TvChoiceButton(entity.title, entity == state.selectedEntity) { viewModel.selectEntity(entity) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        when {
            !state.isTextSearch -> TvCenterMessage(
                stringResource(R.string.search_prompt, SearchUiState.MIN_QUERY_LENGTH),
            )
            state.results is ResultsState.Loading -> TvCenterMessage(stringResource(R.string.state_loading))
            state.results is ResultsState.Failed -> TvCenterMessage(
                state.results.error.text(context),
                viewModel::retry,
            )
            state.items.isEmpty() -> TvCenterMessage(stringResource(R.string.search_empty))
            else -> TvItemGrid(
                items = state.items,
                layout = rowLayoutFor(state.selectedEntity?.entityType),
                onOpen = onOpenItem,
                hasMore = state.hasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = viewModel::loadMore,
                focusFirstItem = false,
            )
        }
    }
}

/** Los capítulos y los clips se ven apaisados; los formatos, en vertical; las caras, cuadradas. */
private fun rowLayoutFor(entityType: String?): RowLayout = when (entityType) {
    "ATPFormat" -> RowLayout.POSTER
    "ATPCharacter" -> RowLayout.SQUARE
    else -> RowLayout.LANDSCAPE
}
