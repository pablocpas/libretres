package es.libretres.ui.tv

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.Favorites
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.ui.RootReselectionEffect

/**
 * "Mi lista" en TV: lo guardado, lo último primero, en rejilla. Al pulsar se abre
 * la ficha; manteniendo OK, el menú de la tarjeta permite quitarlo.
 *
 * Al quitar la tarjeta que tenía el foco, este pasa a la que ocupa ahora su sitio
 * (o a la anterior, si era la última): sin esto se quedaba en el aire y el mando
 * no movía nada hasta la siguiente pulsación.
 */
@Composable
fun TvMyListScreen(favorites: Favorites, onOpenItem: (CatalogItem) -> Unit, reselectRequest: Int = 0) {
    val items by favorites.items.collectAsStateWithLifecycle()
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var focusedIndex by remember { mutableIntStateOf(0) }
    var targetKey by remember { mutableStateOf<String?>(null) }
    val refocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    LaunchedEffect(items) {
        val lost = focusedKey ?: return@LaunchedEffect
        if (items.isEmpty() || items.any { it.key == lost }) return@LaunchedEffect
        val target = items[focusedIndex.coerceAtMost(items.lastIndex)].key
        targetKey = target
        requestFocusUntilGranted(refocus) { focusedKey == target }
        targetKey = null
    }
    // Repetir la sección vuelve arriba, a la primera tarjeta.
    RootReselectionEffect(reselectRequest) {
        val first = items.firstOrNull()?.key ?: return@RootReselectionEffect
        gridState.scrollToItem(0)
        targetKey = first
        requestFocusUntilGranted(refocus) { focusedKey == first }
        targetKey = null
    }

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.favorites_title))
        if (items.isEmpty()) {
            TvCenterMessage(stringResource(R.string.favorites_empty_tv))
        } else {
            TvItemGrid(
                items = items,
                layout = RowLayout.LANDSCAPE,
                onOpen = onOpenItem,
                gridState = gridState,
                itemModifier = { index, item ->
                    Modifier
                        .onFocusChanged {
                            if (it.hasFocus) {
                                focusedKey = item.key
                                focusedIndex = index
                            }
                        }
                        .then(if (item.key == targetKey) Modifier.focusRequester(refocus) else Modifier)
                },
            )
        }
    }
}
