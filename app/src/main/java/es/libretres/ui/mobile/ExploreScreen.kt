package es.libretres.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.Channel
import es.libretres.domain.ExploreEntry
import es.libretres.domain.ExploreSectionKind
import es.libretres.ui.ExploreUiState
import es.libretres.ui.rememberExploreScreen
import es.libretres.ui.text
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import es.libretres.ui.RootReselectionEffect

/**
 * Explorar como el menú de la app oficial, en rejilla adaptativa: dos columnas en
 * móvil compacto y más en tablet o apaisado.
 *
 * - **Canales**: tarjeta del color de marca con el logo en blanco.
 * - **Categorías y últimos 7 días**: accesos con el nombre; las categorías no
 *   publican imagen, así que se pintan con colores del tema en vez de dejar huecos.
 */
@Composable
fun ExploreScreen(
    repository: CatalogRepository,
    onOpenEntry: (ExploreEntry) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    reselectRequest: Int = 0,
) {
    val screen = rememberExploreScreen(repository)
    ExploreContent(
        state = screen.state,
        onOpenEntry = onOpenEntry,
        onRetry = screen.viewModel::retry,
        onOpenSettings = onOpenSettings,
        reselectRequest = reselectRequest,
    )
}

@Composable
internal fun ExploreContent(
    state: ExploreUiState,
    onOpenEntry: (ExploreEntry) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    reselectRequest: Int = 0,
) {
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    RootReselectionEffect(reselectRequest) { gridState.animateScrollToItem(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = ScreenPadding, end = 4.dp, top = 16.dp, bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.tab_explore),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            onOpenSettings?.let { SettingsIconButton(it) }
        }
        when {
            state.isLoading && state.sections.isEmpty() -> LoadingPanel()
            state.sections.isEmpty() -> EmptyPanel(
                message = state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                onRetry = onRetry,
            )
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                state.sections.forEachIndexed { sectionIndex, section ->
                    if (section.entries.isEmpty()) return@forEachIndexed
                    item(key = "header-$sectionIndex-${section.title}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = if (sectionIndex == 0) 4.dp else 12.dp, bottom = 4.dp),
                        )
                    }
                    when (section.kind) {
                        ExploreSectionKind.CHANNELS -> itemsIndexed(
                            items = section.entries,
                            key = { _, entry -> "$sectionIndex/ch/${entry.id}" },
                            contentType = { _, _ -> "channel" },
                        ) { _, entry ->
                            ChannelTile(
                                title = entry.title,
                                channel = state.channels[entry.id],
                                onClick = { onOpenEntry(entry) },
                            )
                        }
                        ExploreSectionKind.CATEGORIES -> itemsIndexed(
                            items = section.entries,
                            key = { _, entry -> "$sectionIndex/cat/${entry.id}" },
                            contentType = { _, _ -> "category" },
                        ) { index, entry ->
                            CategoryTile(entry.title, tone = index) { onOpenEntry(entry) }
                        }
                        // "Últimos 7 días" son muchos canales: en pastillas ocupa menos
                        // y se lee mejor que en tarjetas grandes.
                        ExploreSectionKind.U7D -> item(
                            key = "chips-$sectionIndex-${section.title}",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            ChipRow(section.entries, onOpenEntry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelTile(title: String, channel: Channel?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            color = colorFromHex(channel?.color) ?: MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                val logo = channel?.whiteLogoUrl ?: channel?.logoUrl
                if (logo != null) {
                    AsyncImage(
                        model = logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Acceso a una categoría. La API no publica imagen para ellas, así que en vez de
 * dejar el hueco vacío se pinta una tarjeta con los colores del tema: el menú se ve
 * terminado y agrupa mejor que una fila de pastillas.
 */
@Composable
private fun CategoryTile(title: String, tone: Int, onClick: () -> Unit) {
    val container = when (tone % 3) {
        0 -> MaterialTheme.colorScheme.secondaryContainer
        1 -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when (tone % 3) {
        0 -> MaterialTheme.colorScheme.onSecondaryContainer
        1 -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun ChipRow(entries: List<ExploreEntry>, onOpenEntry: (ExploreEntry) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(entries, key = { it.contentUrl }) { entry ->
            TagChip(label = entry.title, onClick = { onOpenEntry(entry) })
        }
    }
}
