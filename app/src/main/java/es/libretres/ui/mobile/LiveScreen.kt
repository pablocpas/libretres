package es.libretres.ui.mobile

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.channelName
import es.libretres.ui.LiveUiState
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.rememberLiveScreen
import es.libretres.ui.text
import es.libretres.ui.timeLabel
import es.libretres.ui.timeRangeLabel
import androidx.compose.foundation.lazy.rememberLazyListState
import es.libretres.ui.RootReselectionEffect

/** Directos: qué se emite ahora en cada canal, con su progreso y acceso a la parrilla. */
@Composable
fun LiveScreen(
    repository: CatalogRepository,
    onPlay: (CatalogItem) -> Unit,
    onOpenProgramming: (channelId: String, title: String) -> Unit,
    onError: (String) -> Unit,
    reselectRequest: Int = 0,
) {
    val screen = rememberLiveScreen(repository, onError)
    LiveContent(
        state = screen.state,
        onPlay = onPlay,
        onOpenProgramming = onOpenProgramming,
        onRetry = screen.viewModel::refresh,
        reselectRequest = reselectRequest,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveContent(
    state: LiveUiState,
    onPlay: (CatalogItem) -> Unit,
    onOpenProgramming: (channelId: String, title: String) -> Unit,
    onRetry: () -> Unit,
    reselectRequest: Int = 0,
) {
    val context = LocalContext.current
    val now = LocalNowMillis.current
    val listState = rememberLazyListState()
    RootReselectionEffect(reselectRequest) { listState.animateScrollToItem(0) }
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection)) {
        ScreenTopBar(title = stringResource(R.string.tab_live), scrollBehavior = topBarScroll)
        if (state.isStale) StaleBanner()
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRetry,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                state.isLoading && state.items.isEmpty() -> LoadingPanel()
                state.items.isEmpty() -> EmptyPanel(
                    message = state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                    onRetry = onRetry,
                )
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                    items(state.items, key = { it.id }) { item ->
                        LiveChannelRow(
                            item = item,
                            channel = state.channels[item.id],
                            onWatch = { onPlay(item) },
                            onProgramming = { onOpenProgramming(item.id, item.channelName(state.channels[item.id])) },
                            nowMillis = now,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelRow(
    item: CatalogItem,
    channel: Channel?,
    onWatch: () -> Unit,
    onProgramming: () -> Unit,
    nowMillis: Long,
) {
    val onAir = item.live?.isOnAirAt(nowMillis) == true
    // La fila de directos no trae el nombre del canal, solo su id: sale de las propiedades.
    val channelName = item.channelTitle ?: channel?.title
    val logoUrl = channel?.whiteLogoUrl ?: channel?.logoUrl ?: item.channelLogoUrl
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onWatch)
            .padding(horizontal = ScreenPadding, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colorFromHex(channel?.color) ?: MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (logoUrl != null) {
                    AsyncImage(
                        model = logoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onAir) LiveDot()
                    Text(
                        text = channelName ?: item.liveFormatTitle ?: item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // La API da el programa y el episodio por separado; su `title` viene
                // concatenado, así que se enseña cada cosa en su línea.
                if (channelName != null) {
                    Text(
                        text = item.liveFormatTitle ?: item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.episodeTitle?.takeIf { it != item.title }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val schedule = item.live?.let { live ->
                    val start = live.startsAtMillis
                    val end = live.endsAtMillis
                    when {
                        onAir && start != null && end != null -> timeRangeLabel(start, end)
                        start != null -> timeLabel(start)
                        else -> null
                    }
                }
                schedule?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(onClick = onProgramming) {
                Text(stringResource(R.string.explore_programming))
            }
        }
        item.live?.progressAt(nowMillis)?.takeIf { onAir }?.let { progress ->
            Spacer(Modifier.height(8.dp))
            ProgressStrip(progress, Modifier.clip(RoundedCornerShape(2.dp)))
        }
    }
}
