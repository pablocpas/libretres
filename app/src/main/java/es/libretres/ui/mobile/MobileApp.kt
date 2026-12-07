package es.libretres.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import es.libretres.ui.UiMessage
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import es.libretres.AppContainer
import es.libretres.R
import es.libretres.data.SessionState
import es.libretres.domain.AtresplayerUrls
import es.libretres.ui.Destination
import es.libretres.ui.DestinationHost
import es.libretres.ui.GlobalDestination
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.NavigationViewModel
import es.libretres.ui.Tab
import es.libretres.ui.rememberCatalogActions
import es.libretres.ui.rememberNowMillis
import es.libretres.ui.shareLink
import es.libretres.ui.text
import es.libretres.ui.toItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Pestañas de la barra inferior, con su icono y su etiqueta. */
private data class TabSpec(val tab: Tab, val icon: ImageVector, val labelRes: Int)

/**
 * Cuatro, como recomienda Material 3 para que los rótulos respiren. Explorar no tiene
 * pestaña: va dentro de Buscar mientras no se escribe, como en la app oficial (su
 * Buscador enseña canales y categorías y cambia a resultados al escribir).
 */
private val TABS = listOf(
    TabSpec(Tab.HOME, Icons.Filled.Home, R.string.tab_home),
    TabSpec(Tab.LIVE, Icons.Filled.PlayArrow, R.string.tab_live),
    TabSpec(Tab.SEARCH, Icons.Filled.Search, R.string.tab_search),
    TabSpec(Tab.MY_LIST, Icons.Filled.Star, R.string.tab_my_list),
)

@Composable
fun MobileApp(
    container: AppContainer,
    /** Enlaces recibidos por la actividad (VIEW o Compartir). */
    incomingLinks: Flow<String> = emptyFlow(),
) {
    val repository = container.catalogRepository
    val navigation: NavigationViewModel = viewModel()
    val nav by navigation.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val actions = rememberCatalogActions(container, navigation)

    BackHandler(enabled = nav.canGoBack, onBack = { navigation.back() })

    val undoLabel = stringResource(R.string.action_undo)
    nav.message?.let { message ->
        val text = message.text(context)
        LaunchedEffect(message) {
            val undo = undoLabel.takeIf { message is UiMessage.RemovedFromHistory || message is UiMessage.RemovedFromMyList }
            // Con acción ("Deshacer") el aviso dura más: cuatro segundos no dan para pulsarla.
            val duration = when {
                message == UiMessage.OpeningLink -> SnackbarDuration.Indefinite
                undo != null -> SnackbarDuration.Long
                else -> SnackbarDuration.Short
            }
            val result = snackbarHostState.showSnackbar(text, actionLabel = undo, duration = duration)
            if (result == SnackbarResult.ActionPerformed) {
                when (message) {
                    is UiMessage.RemovedFromHistory -> actions.undoRemoveFromHistory(message)
                    is UiMessage.RemovedFromMyList -> actions.undoRemoveFromMyList(message)
                    else -> Unit
                }
            }
            navigation.dismissMessage(message)
        }
    }

    LaunchedEffect(incomingLinks, actions) {
        incomingLinks.collect(actions::openIncomingLink)
    }

    val session by container.session.state.collectAsStateWithLifecycle()
    val nowMillis = rememberNowMillis()
    // Explorar dejó de ser pestaña en el móvil: quien la tuviera abierta pasa a Buscar.
    LaunchedEffect(nav.tab) { if (nav.tab == Tab.EXPLORE) navigation.selectTab(Tab.SEARCH) }
    CompositionLocalProvider(LocalNowMillis provides nowMillis) {
        UpdatePrompt(container.updates, onMessage = actions.showMessage)
        // Material 3 adaptativo: barra inferior en compacto, rail a partir del ancho
        // medio (rotación, multiventana, plegables). El propio armazón consume los
        // insets de la barra o del rail, así el contenido no los repite.
        NavigationSuiteScaffold(
            navigationSuiteItems = { appNavigationItems(nav.tab, navigation::selectTab) },
            modifier = Modifier.fillMaxSize(),
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                // Sin el inset superior: cada pantalla lo gestiona (la barra de
                // aplicación lo lleva dentro; la portada raíz y las fichas van a
                // sangre bajo la barra de estado).
                contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    DestinationHost(nav, navigation) { destination ->
                        when (destination) {
                            is Destination.Portada -> PortadaScreen(
                                repository = repository,
                                history = container.watchHistory,
                                url = destination.url,
                                title = destination.title,
                                session = container.session,
                                onBack = navigation::pop,
                                onOpenItem = actions.openItem,
                                onOpenRow = actions.openRow,
                                onOpenLive = actions.openLive,
                                onError = actions.showMessage,
                            )
                            is Destination.Module -> ModuleScreen(
                                repository = repository,
                                history = container.watchHistory,
                                url = destination.url,
                                title = destination.title,
                                layout = destination.layout,
                                size = destination.size,
                                onBack = navigation::pop,
                                onOpenItem = actions.openItem,
                                onError = actions.showMessage,
                            )
                            is Destination.Program -> ProgramScreen(
                                repository = repository,
                                history = container.watchHistory,
                                item = destination.item,
                                onBack = navigation::pop,
                                onPlay = { item, restart -> actions.play(item, restart = restart) },
                                onOpenItem = actions.openItem,
                                onShare = context::shareLink,
                                onError = actions.showMessage,
                                onOpenTag = { tag -> actions.openItem(tag.toItem()) },
                                favorites = container.favorites,
                            )
                            is Destination.Video -> VideoScreen(
                                repository = repository,
                                history = container.watchHistory,
                                item = destination.item,
                                signedIn = session is SessionState.SignedIn,
                                onBack = navigation::pop,
                                onPlay = { item, restart, startOver -> actions.play(item, restart = restart, startOver = startOver) },
                                onOpenTag = { tag -> actions.openItem(tag.toItem()) },
                                onOpenItem = actions.openItem,
                                onShare = context::shareLink,
                                onError = actions.showMessage,
                                favorites = container.favorites,
                            )
                            is Destination.Programming -> ProgrammingScreen(
                                repository = repository,
                                channelId = destination.channelId,
                                title = destination.title,
                                onBack = navigation::pop,
                                onPlayLive = actions.openLive,
                                onOpenItem = actions.openItem,
                                onError = actions.showMessage,
                            )
                            GlobalDestination.Settings -> SettingsScreen(
                                app = container,
                                onBack = navigation::pop,
                                onMessage = actions.showMessage,
                            )
                            null -> TabRoot(
                                tab = nav.tab,
                                container = container,
                                actions = actions,
                                onOpenProgramming = actions.openProgramming,
                                rootRequests = nav.rootRequests,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Raíz de cada pestaña, cuando no hay ningún destino apilado. */
@Composable
private fun TabRoot(
    tab: Tab,
    container: AppContainer,
    actions: es.libretres.ui.CatalogActions,
    onOpenProgramming: (String, String) -> Unit,
    rootRequests: Map<Tab, Int>,
) {
    when (tab) {
        Tab.HOME -> PortadaScreen(
            repository = container.catalogRepository,
            history = container.watchHistory,
            url = AtresplayerUrls.HOME,
            title = stringResource(R.string.tab_home),
            showLocalHistory = true,
            immersive = true,
            session = container.session,
            onOpenSettings = actions.openSettings,
            onBack = null,
            onOpenItem = actions.openItem,
            onOpenRow = actions.openRow,
            onOpenLive = actions.openLive,
            onError = actions.showMessage,
            reselectRequest = rootRequests.getValue(Tab.HOME),
            onResume = actions.playItem,
            onRestart = actions.restartItem,
            onRemoveFromHistory = actions.removeFromHistory,
        )
        Tab.LIVE -> LiveScreen(
            repository = container.catalogRepository,
            onPlay = actions.playItem,
            onOpenProgramming = onOpenProgramming,
            onError = actions.showMessage,
            reselectRequest = rootRequests.getValue(Tab.LIVE),
        )
        // Explorar ya no tiene pestaña en el móvil (ver TABS): un estado guardado de antes
        // que la tuviera abierta cae en Buscar, que la contiene.
        Tab.SEARCH, Tab.EXPLORE -> SearchScreen(
            repository = container.catalogRepository,
            history = container.watchHistory,
            onOpenItem = actions.openItem,
            onError = actions.showMessage,
            reselectRequest = rootRequests.getValue(Tab.SEARCH),
            browse = { reselect ->
                ExploreBrowse(
                    repository = container.catalogRepository,
                    onOpenEntry = { entry ->
                        if (entry.kind == es.libretres.domain.ContentKind.CHANNEL) {
                            actions.openLive(entry.id, entry.title)
                        } else {
                            actions.open(entry.toItem())
                        }
                    },
                    reselectRequest = reselect,
                )
            },
        )
        Tab.MY_LIST -> MyListScreen(
            favorites = container.favorites,
            onOpenItem = actions.openItem,
            onRemove = actions.removeFromMyList,
            reselectRequest = rootRequests.getValue(Tab.MY_LIST),
        )
    }
}


private fun NavigationSuiteScope.appNavigationItems(selected: Tab, onSelect: (Tab) -> Unit) {
    TABS.forEach { spec ->
        item(
            selected = selected == spec.tab,
            onClick = { onSelect(spec.tab) },
            icon = { Icon(spec.icon, contentDescription = null) },
            label = { Text(stringResource(spec.labelRes)) },
        )
    }
}
