package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.dayLabel
import es.libretres.ui.rememberProgrammingScreen
import es.libretres.ui.text
import es.libretres.ui.timeRangeLabel

/** Parrilla de un canal en TV: día seleccionable y lista enfocable de emisiones. */
@Composable
fun TvProgrammingScreen(
    repository: CatalogRepository,
    channelId: String,
    title: String,
    onPlayLive: (channelId: String, title: String) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberProgrammingScreen(repository, channelId, title, onError)
    val state = screen.state
    val now = LocalNowMillis.current
    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(state.dayOffset, state.entries) {
        if (state.dayOffset == 0 && state.entries.isNotEmpty()) {
            val currentIndex = state.entries.indexOfFirst { now in it.startsAtMillis until it.endsAtMillis }
            if (currentIndex > 0) listState.scrollToItem(currentIndex)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.programming_title, state.title))
        LazyRow(
            contentPadding = TvRowPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.focusRestorer(),
        ) {
            items(listOf(-1, 0, 1), key = { it }) { offset ->
                TvChoiceButton(
                    label = dayLabel(context, now, offset),
                    selected = offset == state.dayOffset,
                    modifier = if (offset == state.dayOffset) Modifier.initialFocus() else Modifier,
                ) {
                    screen.viewModel.selectDay(offset)
                }
            }
        }
        when {
            state.isLoading && state.entries.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
            state.entries.isEmpty() -> TvCenterMessage(
                state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                screen.viewModel::retry,
            )
            else -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 16.dp, bottom = TvVerticalMargin),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRestorer(),
            ) {
                items(state.entries, key = { "${it.startsAtMillis}-${it.item.id}" }) { entry ->
                    val onAir = now in entry.startsAtMillis until entry.endsAtMillis
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(horizontal = TvHorizontalMargin, vertical = 8.dp),
                    ) {
                        Text(
                            text = timeRangeLabel(entry.startsAtMillis, entry.endsAtMillis),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (onAir) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            modifier = Modifier.width(120.dp),
                        )
                        if (onAir) TvLiveDot()
                        TvChoiceButton(
                            label = entry.item.title,
                            selected = onAir,
                            onClick = {
                                if (onAir) onPlayLive(channelId, title) else onOpenItem(entry.item)
                            },
                        )
                    }
                }
            }
        }
    }
}
