package es.libretres.ui.tv

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import es.libretres.ui.RootReselectionEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.Alignment
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.tv.material3.Text

/** Búsqueda en TV: campo arriba, pestañas por tipo en una fila y rejilla paginada debajo. */
@Composable
fun TvSearchScreen(
    repository: CatalogRepository,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
    reselectRequest: Int = 0,
) {
    val screen = rememberSearchScreen(repository, onError)
    val viewModel = screen.viewModel
    val state = screen.state
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    RootReselectionEffect(reselectRequest) { gridState.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.tab_search))
        Box(Modifier.padding(start = TvHorizontalMargin)) {
            TvSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                // "Buscar" en el teclado lleva a los filtros y resultados, como abajo en el mando.
                onSearch = { focusManager.moveFocus(FocusDirection.Down) },
                reselectRequest = reselectRequest,
            )
        }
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
                gridState = gridState,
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

/**
 * Barra de búsqueda de TV, como la de Google TV: un botón enfocable que muestra lo
 * escrito y que solo al pulsarlo abre el campo y el teclado. Un campo de texto
 * enfocado sin más abría el teclado de la TV al entrar en Buscar y se quedaba
 * con todas las flechas del mando.
 */
@Composable
private fun TvSearchBar(query: String, onQueryChange: (String) -> Unit, onSearch: () -> Unit, reselectRequest: Int) {
    var editing by remember { mutableStateOf(false) }
    RootReselectionEffect(reselectRequest) { editing = true }
    /** Al cerrar el campo: `null` si no se ha editado aún, si no, si hay que bajar a los resultados. */
    var closedGoingDown by remember { mutableStateOf<Boolean?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val hint = stringResource(R.string.search_hint)
    if (!editing) {
        TvFocusSurface(
            onClick = { editing = true },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(56.dp)
                .focusRequester(bar)
                .initialFocus(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
            ) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(16.dp))
                Text(
                    text = query.ifEmpty { hint },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (query.isEmpty()) 0.6f else 1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        // Al terminar (Buscar en el teclado, atrás o abajo) vuelve a ser la barra.
        var fieldFocused by remember { mutableStateOf(false) }
        fun finish(moveDown: Boolean) {
            if (!editing) return
            keyboard?.hide()
            closedGoingDown = moveDown
            editing = false
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = { androidx.compose.material3.Text(hint) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { finish(moveDown = true) }),
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(56.dp)
                .focusRequester(field)
                // Se cierra al perder el foco que ya tenía (atrás, o el foco se fue a otra parte).
                .onFocusChanged {
                    if (it.isFocused) fieldFocused = true else if (fieldFocused) finish(moveDown = false)
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                        finish(moveDown = true)
                        true
                    } else {
                        false
                    }
                },
        )
        LaunchedEffect(Unit) {
            field.requestFocus()
            keyboard?.show()
        }
    }
    // Al cerrar el campo el foco vuelve a la barra y, si se buscó, baja a los resultados.
    LaunchedEffect(editing) {
        val goDown = closedGoingDown ?: return@LaunchedEffect
        if (editing) return@LaunchedEffect
        withFrameNanos { }
        runCatching { bar.requestFocus() }
        if (goDown) onSearch()
        closedGoingDown = null
    }
}
