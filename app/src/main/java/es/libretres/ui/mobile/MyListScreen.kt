package es.libretres.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.Favorites
import es.libretres.domain.CatalogItem
import es.libretres.ui.RootReselectionEffect

/**
 * Pestaña "Mi lista": lo guardado con "+" desde las fichas, lo último primero.
 * Al tocar se abre la ficha; el menú de cada tarjeta lo quita (con deshacer).
 */
@Composable
fun MyListScreen(
    favorites: Favorites,
    onOpenItem: (CatalogItem) -> Unit,
    onRemove: (CatalogItem) -> Unit,
    reselectRequest: Int = 0,
) {
    val items by favorites.items.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    RootReselectionEffect(reselectRequest) { gridState.animateScrollToItem(0) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // Título grande dentro del contenido, como en Explorar.
        Text(
            text = stringResource(R.string.favorites_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 16.dp, bottom = 8.dp),
        )
        if (items.isEmpty()) {
            EmptyPanel(stringResource(R.string.favorites_empty))
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.key }, contentType = { "favorite" }) { item ->
                    MyListCard(item, onOpen = { onOpenItem(item) }, onRemove = { onRemove(item) }, Modifier.animateItem())
                }
            }
        }
    }
}

/** Como la tarjeta de "Seguir viendo": imagen y título abren la ficha; el "⋮" lleva el menú. */
@Composable
private fun MyListCard(item: CatalogItem, onOpen: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.continue_open_details)
    Column(modifier) {
        Artwork(
            url = item.imageUrl,
            aspectRatio = 16f / 9f,
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .clickable(onClickLabel = open, role = Role.Button, onClick = onOpen),
        )
        Row(verticalAlignment = Alignment.Top) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(top = 8.dp)
                    .clickable(onClickLabel = open, onClick = onOpen),
            ) {
                Text(
                    text = item.title,
                    style = CardTitleStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                (item.formatTitle?.takeIf { it != item.title } ?: item.subtitle)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CardMenu(listOf(CardMenuAction(stringResource(R.string.favorites_remove), Icons.Filled.Delete, onRemove)))
        }
    }
}
