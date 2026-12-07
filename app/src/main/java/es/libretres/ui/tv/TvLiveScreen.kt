package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.domain.channelName
import es.libretres.ui.mobile.colorFromHex
import es.libretres.ui.rememberLiveScreen
import es.libretres.ui.text
import es.libretres.ui.RootReselectionEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.rememberLazyListState

/** Directos en TV: fila de canales con lo que se está emitiendo y acceso a su parrilla. */
@Composable
fun TvLiveScreen(
    repository: CatalogRepository,
    onPlay: (CatalogItem) -> Unit,
    onOpenProgramming: (channelId: String, title: String) -> Unit,
    onError: (String) -> Unit,
    reselectRequest: Int = 0,
) {
    val screen = rememberLiveScreen(repository, onError)
    val state = screen.state
    val context = LocalContext.current
    val listState = rememberLazyListState()
    // Repetir Directos vuelve arriba y al primer canal.
    val firstChannel = remember { FocusRequester() }
    var firstChannelFocused by remember { mutableStateOf(false) }
    RootReselectionEffect(reselectRequest) {
        listState.scrollToItem(0)
        if (state.items.isNotEmpty()) {
            firstChannelFocused = false
            requestFocusUntilGranted(firstChannel) { firstChannelFocused }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TvScreenTitle(stringResource(R.string.tab_live))
        when {
            state.isLoading && state.items.isEmpty() -> TvCenterMessage(stringResource(R.string.state_loading))
            state.items.isEmpty() -> TvCenterMessage(
                state.error?.text(context) ?: stringResource(R.string.state_empty_module),
                screen.viewModel::retry,
            )
            else -> ProvideTvVerticalScroll { LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = TvVerticalMargin),
                verticalArrangement = Arrangement.spacedBy(TvRowGap),
                modifier = Modifier.fillMaxSize().tvTopFade(),
            ) {
                item(key = "channels") {
                    TvRow(
                        title = stringResource(R.string.explore_live_channels),
                        items = state.items,
                        topPadding = 0.dp,
                        key = { _, item -> item.id },
                    ) { index, item ->
                        val channel = state.channels[item.id]
                        val enriched = if (item.channelLogoUrl == null && channel != null) {
                            item.copy(channelLogoUrl = channel.whiteLogoUrl ?: channel.logoUrl)
                        } else {
                            item
                        }
                        TvItemCard(
                            item = enriched,
                            layout = RowLayout.LANDSCAPE,
                            size = RowSize.L,
                            onClick = { onPlay(item) },
                            modifier = if (index == 0) {
                                Modifier
                                    .initialFocus()
                                    .focusRequester(firstChannel)
                                    .onFocusChanged { if (it.hasFocus) firstChannelFocused = true }
                            } else {
                                Modifier
                            },
                        )
                    }
                }
                item(key = "programming") {
                    TvRow(
                        title = stringResource(R.string.explore_programming),
                        items = state.items,
                        topPadding = 0.dp,
                        key = { _, item -> "epg-${item.id}" },
                    ) { _, item ->
                        val channel = state.channels[item.id]
                        val logo = channel?.whiteLogoUrl ?: channel?.logoUrl ?: item.channelLogoUrl
                        val bg = colorFromHex(channel?.color) ?: MaterialTheme.colorScheme.surface
                        TvFocusSurface(
                            onClick = { onOpenProgramming(item.id, item.channelName(channel)) },
                            containerColor = bg,
                            modifier = Modifier
                                .width(TvSquareWidth)
                                .aspectRatio(16f / 9f),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(12.dp),
                            ) {
                                if (logo != null) {
                                    AsyncImage(
                                        model = logo,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.height(28.dp).width(96.dp),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                } else {
                                    Text(
                                        text = item.channelName(channel),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.explore_programming),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        } }
    }
}
