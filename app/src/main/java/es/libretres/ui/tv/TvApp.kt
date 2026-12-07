package es.libretres.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.NavigationDrawerScope
import androidx.tv.material3.Text
import es.libretres.AppContainer
import es.libretres.R
import es.libretres.domain.AtresplayerUrls
import es.libretres.ui.Destination
import es.libretres.ui.DestinationHost
import es.libretres.ui.GlobalDestination
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.NavigationViewModel
import es.libretres.ui.Tab
import es.libretres.ui.rememberCatalogActions
import es.libretres.ui.rememberNowMillis
import es.libretres.ui.text
import es.libretres.ui.toItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Raíz de TV según las guías de Compose for TV: `NavigationDrawer` en el borde
 * izquierdo (rail de iconos que se expande al enfocar) y el contenido a la
 * derecha. Atrás lo maneja el mando; no hay botones de "Atrás" en pantalla.
 */
@Composable
fun TvApp(container: AppContainer, incomingLinks: Flow<String> = emptyFlow()) {
    val repository = container.catalogRepository
    val navigation: NavigationViewModel = viewModel()
    val nav by navigation.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val actions = rememberCatalogActions(container, navigation)

    BackHandler(enabled = nav.canGoBack, onBack = { navigation.back() })

    val message = nav.message?.text(context)
    if (message != null) {
        LaunchedEffect(message) {
            delay(MESSAGE_VISIBLE_MS)
            navigation.dismissMessage()
        }
    }

    LaunchedEffect(incomingLinks, actions) {
        incomingLinks.collect(actions::openIncomingLink)
    }

    val session by container.session.state.collectAsStateWithLifecycle()
    val nowMillis = rememberNowMillis()
    CompositionLocalProvider(LocalNowMillis provides nowMillis) {
        NavigationDrawer(
            drawerContent = {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(12.dp),
                ) {
                    Spacer(Modifier.height(TvVerticalMargin))
                    DrawerEntry(Icons.Filled.Home, stringResource(R.string.tab_home), nav.global == null && nav.tab == Tab.HOME) {
                        navigation.selectTab(Tab.HOME)
                    }
                    DrawerEntry(Icons.Filled.PlayArrow, stringResource(R.string.tab_live), nav.global == null && nav.tab == Tab.LIVE) {
                        navigation.selectTab(Tab.LIVE)
                    }
                    DrawerEntry(Icons.Filled.Search, stringResource(R.string.tab_search), nav.global == null && nav.tab == Tab.SEARCH) {
                        navigation.selectTab(Tab.SEARCH)
                    }
                    DrawerEntry(Icons.AutoMirrored.Filled.List, stringResource(R.string.tab_explore), nav.global == null && nav.tab == Tab.EXPLORE) {
                        navigation.selectTab(Tab.EXPLORE)
                    }
                    DrawerEntry(Icons.Filled.Settings, stringResource(R.string.settings_title), nav.global == GlobalDestination.Settings) {
                        actions.openSettings()
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Box(Modifier.fillMaxSize()) {
                DestinationHost(nav, navigation) { current ->
                    when (current) {
                        is Destination.Portada -> TvPortadaScreen(
                            repository = repository,
                            history = container.watchHistory,
                            url = current.url,
                            title = current.title,
                            session = container.session,
                            onOpenItem = actions.openItem,
                            onOpenRow = actions.openRow,
                            onOpenLive = actions.openLive,
                            onError = actions.showMessage,
                        )
                        is Destination.Module -> TvModuleScreen(
                            repository = repository,
                            history = container.watchHistory,
                            url = current.url,
                            title = current.title,
                            layout = current.layout,
                            size = current.size,
                            onOpenItem = actions.openItem,
                            onError = actions.showMessage,
                        )
                        is Destination.Program -> TvProgramScreen(
                            repository = repository,
                            history = container.watchHistory,
                            item = current.item,
                            onPlay = { item, restart, startOver -> actions.play(item, restart = restart, startOver = startOver) },
                            onOpenItem = actions.openItem,
                            onOpenTag = { tag -> actions.openItem(tag.toItem()) },
                            onError = actions.showMessage,
                        )
                        is Destination.Video -> TvVideoScreen(
                            repository = repository,
                            history = container.watchHistory,
                            item = current.item,
                            onOpenTag = { tag -> actions.openItem(tag.toItem()) },
                            signedIn = session is es.libretres.data.SessionState.SignedIn,
                            onPlay = { item, restart, startOver -> actions.play(item, restart = restart, startOver = startOver) },
                            onOpenItem = actions.openItem,
                            onError = actions.showMessage,
                        )
                        is Destination.Programming -> TvProgrammingScreen(
                            repository = repository,
                            channelId = current.channelId,
                            title = current.title,
                            onPlayLive = actions.openLive,
                            onOpenItem = actions.openItem,
                            onError = actions.showMessage,
                        )
                        GlobalDestination.Settings -> TvSettingsScreen(container, onMessage = actions.showMessage)
                        null -> when (nav.tab) {
                            Tab.HOME -> TvPortadaScreen(
                                repository = repository,
                                history = container.watchHistory,
                                url = AtresplayerUrls.HOME,
                                title = "",
                                showLocalHistory = true,
                                session = container.session,
                                onOpenItem = actions.openItem,
                                onOpenRow = actions.openRow,
                                onOpenLive = actions.openLive,
                                onError = actions.showMessage,
                            )
                            Tab.LIVE -> TvLiveScreen(
                                repository = repository,
                                onPlay = actions.playItem,
                                onOpenProgramming = actions.openProgramming,
                                onError = actions.showMessage,
                            )
                            Tab.SEARCH -> TvSearchScreen(repository, actions.openItem, actions.showMessage)
                            Tab.EXPLORE -> TvExploreScreen(
                                repository = repository,
                                onOpenEntry = { entry ->
                                    if (entry.kind == es.libretres.domain.ContentKind.CHANNEL) {
                                        actions.openLive(entry.id, entry.title)
                                    } else {
                                        actions.open(entry.toItem())
                                    }
                                },
                            )
                        }
                    }
                }
                if (message != null) TvMessage(message)
            }
        }
    }
}

@Composable
private fun NavigationDrawerScope.DrawerEntry(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        selected = selected,
        onClick = onClick,
        leadingContent = { Icon(icon, contentDescription = null) },
    ) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

private const val MESSAGE_VISIBLE_MS = 4_000L
