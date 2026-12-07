package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.ExploreEntry
import es.libretres.domain.ExploreSectionKind
import es.libretres.ui.rememberExploreScreen
import es.libretres.ui.text
import es.libretres.ui.RootReselectionEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.grid.rememberLazyGridState

/** Explorar en TV: rejilla adaptativa agrupada por canales, categorías y últimos 7 días. */
@Composable
fun TvExploreScreen(
    repository: CatalogRepository,
    onOpenEntry: (ExploreEntry) -> Unit,
    reselectRequest: Int = 0,
) {
    val screen = rememberExploreScreen(repository)
    val state = screen.state
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    // Repetir Explorar en el menú vuelve arriba y a la primera entrada.
    val firstTile = remember { FocusRequester() }
    var firstTileFocused by remember { mutableStateOf(false) }
    RootReselectionEffect(reselectRequest) {
        gridState.scrollToItem(0)
        if (state.sections.any { it.entries.isNotEmpty() }) {
            firstTileFocused = false
            requestFocusUntilGranted(firstTile) { firstTileFocused }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.tab_explore))
        when {
            state.isLoading && state.sections.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
            state.sections.isEmpty() -> TvCenterMessage(
                state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                screen.viewModel::retry,
            )
            // La fila enfocada sube con aire para su título de sección encima (ver TvScrolling).
            else -> ProvideTvVerticalScroll(top = 56.dp) { LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 180.dp),
                contentPadding = PaddingValues(
                    start = TvHorizontalMargin,
                    end = TvHorizontalMargin,
                    top = TvFocusScaleRoom,
                    bottom = TvVerticalMargin,
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .tvTopFade(TvFocusScaleRoom)
                    .focusRestorer(),
            ) {
                val firstSection = state.sections.indexOfFirst { it.entries.isNotEmpty() }
                state.sections.forEachIndexed { sectionIndex, section ->
                    if (section.entries.isEmpty()) return@forEachIndexed
                    item(key = "header-$sectionIndex-${section.title}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = if (sectionIndex == 0) 0.dp else 12.dp),
                        )
                    }
                    itemsIndexed(
                        items = section.entries,
                        key = { _, entry -> "$sectionIndex/${entry.id}" },
                    ) { index, entry ->
                        val focus = if (sectionIndex == firstSection && index == 0) {
                            Modifier
                                .initialFocus()
                                .focusRequester(firstTile)
                                .onFocusChanged { if (it.hasFocus) firstTileFocused = true }
                        } else {
                            Modifier
                        }
                        if (section.kind == ExploreSectionKind.CHANNELS) {
                            TvChannelCard(
                                title = entry.title,
                                channel = state.channels[entry.id],
                                onClick = { onOpenEntry(entry) },
                                modifier = focus.fillMaxWidth(),
                            )
                        } else {
                            val container = when (index % 3) {
                                0 -> MaterialTheme.colorScheme.secondaryContainer
                                1 -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            TvFocusSurface(
                                onClick = { onOpenEntry(entry) },
                                containerColor = container,
                                modifier = focus
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f),
                            ) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        } }
    }
}
