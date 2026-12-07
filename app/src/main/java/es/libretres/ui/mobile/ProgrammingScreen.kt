@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package es.libretres.ui.mobile

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.ProgrammingEntry
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.ProgrammingUiState
import es.libretres.ui.dayLabel
import es.libretres.ui.rememberProgrammingScreen
import es.libretres.ui.text
import es.libretres.ui.timeRangeLabel

/** Parrilla de un canal: la EPG del día, con navegación por días. */
@Composable
fun ProgrammingScreen(
    repository: CatalogRepository,
    channelId: String,
    title: String,
    onBack: () -> Unit,
    onPlayLive: (channelId: String, title: String) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onError: (String) -> Unit,
) {
    val screen = rememberProgrammingScreen(repository, channelId, title, onError)
    ProgrammingContent(
        state = screen.state,
        onBack = onBack,
        onPlayLive = { onPlayLive(channelId, title) },
        onOpenItem = onOpenItem,
        onSelectDay = screen.viewModel::selectDay,
        onRetry = screen.viewModel::retry,
    )
}

@Composable
internal fun ProgrammingContent(
    state: ProgrammingUiState,
    onBack: () -> Unit,
    onPlayLive: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onSelectDay: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val now = LocalNowMillis.current
    val listState = rememberLazyListState()
    LaunchedEffect(state.dayOffset, state.entries) {
        if (state.dayOffset == 0 && state.entries.isNotEmpty()) {
            val currentIndex = state.entries.indexOfFirst { now in it.startsAtMillis until it.endsAtMillis }
            if (currentIndex > 0) listState.scrollToItem(currentIndex)
        }
    }
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection)) {
        ScreenTopBar(title = stringResource(R.string.programming_title, state.title), onBack = onBack, scrollBehavior = topBarScroll)
        LazyRow(
            contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(listOf(-1, 0, 1), key = { it }) { offset ->
                FilterChip(
                    selected = offset == state.dayOffset,
                    onClick = { onSelectDay(offset) },
                    label = { Text(dayLabel(context, now, offset)) },
                )
            }
        }
        when {
            state.isLoading && state.entries.isEmpty() -> LoadingPanel()
            state.entries.isEmpty() -> EmptyPanel(
                message = state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                onRetry = onRetry,
            )
            else -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.entries, key = { "${it.startsAtMillis}-${it.item.id}" }) { entry ->
                    ProgrammingRow(
                        entry = entry,
                        nowMillis = now,
                        onWatch = onPlayLive,
                        onOpen = { onOpenItem(entry.item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgrammingRow(
    entry: ProgrammingEntry,
    nowMillis: Long,
    onWatch: () -> Unit,
    onOpen: () -> Unit,
) {
    val onAir = nowMillis in entry.startsAtMillis until entry.endsAtMillis
    val past = nowMillis >= entry.endsAtMillis
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = if (onAir) onWatch else onOpen)
            .then(if (onAir) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
            .padding(horizontal = ScreenPadding, vertical = 12.dp),
    ) {
        Text(
            text = timeRangeLabel(entry.startsAtMillis, entry.endsAtMillis),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (onAir) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.width(96.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onAir) LiveDot()
                Text(
                    text = entry.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (onAir) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            entry.item.description?.takeIf { onAir }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onAir) {
            Text(
                text = stringResource(R.string.programming_now),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (past) {
            Text(
                text = stringResource(R.string.explore_u7d),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
