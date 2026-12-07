package es.libretres.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import es.libretres.data.CatalogRepository
import es.libretres.data.WatchEntry
import es.libretres.data.WatchHistory
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import kotlinx.coroutines.delay
import es.libretres.data.SessionState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter

/*
 * Estado de cada pantalla, común a móvil y TV: crear el ViewModel, observar su
 * estado, cruzarlo con el historial y entregar los errores una vez. Las
 * pantallas solo pintan.
 */

/** Un error de carga se muestra una sola vez (snackbar o aviso) y se descarta. */
@Composable
fun ErrorEffect(error: LoadError?, onError: (String) -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    if (error != null) {
        val text = error.text(context)
        LaunchedEffect(error) {
            onError(text)
            dismiss()
        }
    }
}

class PortadaScreenState(
    val viewModel: PortadaViewModel,
    val state: PortadaUiState,
    /** "Seguir viendo", vacío si el historial no tiene nada a medias. */
    val resumable: List<WatchEntry>,
)

/** Refresco como la app oficial: al volver a primer plano y, para los directos, cada minuto en pantalla. */
@Composable
fun rememberPortadaScreen(
    repository: CatalogRepository,
    url: String,
    history: WatchHistory? = null,
    onError: (String) -> Unit,
    session: es.libretres.data.SessionRepository? = null,
): PortadaScreenState {
    val viewModel: PortadaViewModel = viewModel(
        key = "portada-$url",
        factory = viewModelFactory { initializer { PortadaViewModel(repository, url) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // "Fully drawn" del arranque: la portada ya pinta contenido en su primera fila.
    ReportDrawnWhen { !state.isLoading && state.sections.firstOrNull()?.state !is SectionState.Loading }
    val resumable = if (history != null) {
        val historyEntries by history.entries.collectAsStateWithLifecycle()
        remember(historyEntries) { history.resumable }
    } else {
        emptyList()
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(LIVE_REFRESH_MS)
                viewModel.refreshLiveSections()
            }
        }
    }
    // Con sesión, las categorías ofrecen también «Recomendados».
    LaunchedEffect(session, viewModel) {
        session?.state
            ?.map { it is SessionState.SignedIn }
            ?.distinctUntilChanged()
            ?.collect(viewModel::setSignedIn)
    }
    // Al entrar o salir de la cuenta aparecen o desaparecen filas ("Seguir viendo",
    // "Mi lista"): hay que volver a pedir la portada sin que el usuario haga nada.
    LaunchedEffect(session, viewModel) {
        session?.state
            ?.map { it is SessionState.SignedIn }
            ?.distinctUntilChanged()
            ?.drop(1)
            ?.collect { viewModel.refresh() }
    }
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return PortadaScreenState(viewModel, state, resumable)
}

class ModuleScreenState(val viewModel: ModuleViewModel, val state: ModuleUiState)

@Composable
fun rememberModuleScreen(
    repository: CatalogRepository,
    url: String,
    title: String,
    layout: RowLayout,
    size: RowSize,
    onError: (String) -> Unit,
): ModuleScreenState {
    val viewModel: ModuleViewModel = viewModel(
        key = "module-$url-${layout.name}-${size.name}",
        factory = viewModelFactory { initializer { ModuleViewModel(repository, url, title, layout, size) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return ModuleScreenState(viewModel, state)
}

class ProgramScreenState(
    val viewModel: ProgramViewModel,
    val state: ProgramUiState,
    /** Historial por id de episodio: progreso y "visto". */
    val entriesById: Map<String, WatchEntry>,
    /** Qué reproduce el botón grande. */
    val suggestion: PlaySuggestion?,
)

@Composable
fun rememberProgramScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    onError: (String) -> Unit,
): ProgramScreenState {
    // Se navega por el recurso del ítem (`href`), que no siempre es su `contentId`.
    val programId = item.resourceId.ifBlank { item.id }
    val viewModel: ProgramViewModel = viewModel(
        key = "program-$programId",
        factory = viewModelFactory {
            initializer { ProgramViewModel(repository, programId, item.title, openedFrom = item) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val historyEntries by history.entries.collectAsStateWithLifecycle()
    val entriesById = remember(historyEntries) { historyEntries.associateBy { it.item.key } }
    val suggestion = remember(historyEntries, state.episodes) { suggestPlay(history, programId, state.episodes) }
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return ProgramScreenState(viewModel, state, entriesById, suggestion)
}

/**
 * Paginación infinita: pide más cuando el último visible está a menos de
 * [threshold] del final. Se reevalúa también cuando cambia el total, así una
 * página corta que no saca al usuario de la zona final encadena la siguiente.
 */
@Composable
fun LoadMoreOnScrollEnd(listState: LazyListState, threshold: Int, enabled: Boolean, loadMore: () -> Unit) {
    LaunchedEffect(listState, enabled) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .filter { (last, total) -> total > 0 && last >= total - threshold }
            .collect { loadMore() }
    }
}

class VideoScreenState(
    val viewModel: VideoViewModel,
    val state: VideoUiState,
    /** Entrada a medias del historial, si la hay. */
    val resume: WatchEntry?,
    /** Historial por clave de recurso, para el progreso de los capítulos relacionados. */
    val entriesById: Map<String, WatchEntry>,
)

@Composable
fun rememberVideoScreen(
    repository: CatalogRepository,
    history: WatchHistory,
    item: CatalogItem,
    onError: (String) -> Unit,
): VideoScreenState {
    val viewModel: VideoViewModel = viewModel(
        key = "video-${item.id}",
        factory = viewModelFactory { initializer { VideoViewModel(repository, item) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val historyEntries by history.entries.collectAsStateWithLifecycle()
    val entriesById = remember(historyEntries) { historyEntries.associateBy { it.item.key } }
    val resume = remember(historyEntries, state.item.key) { history.entryFor(state.item.key)?.takeIf { it.inProgress } }
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return VideoScreenState(viewModel, state, resume, entriesById)
}

class SearchScreenState(val viewModel: SearchViewModel, val state: SearchUiState)

@Composable
fun rememberSearchScreen(repository: CatalogRepository, onError: (String) -> Unit): SearchScreenState {
    val viewModel: SearchViewModel = viewModel(factory = viewModelFactory { initializer { SearchViewModel(repository) } })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return SearchScreenState(viewModel, state)
}

/** "+" / "✓" de "Mi lista" en una ficha. */
class FavoriteToggle(val isFavorite: Boolean, val toggle: () -> Unit)

/** `null` si el item no se puede guardar (un directo, un canal). */
@Composable
fun rememberFavoriteToggle(favorites: es.libretres.data.Favorites, item: CatalogItem): FavoriteToggle? {
    val items by favorites.items.collectAsStateWithLifecycle()
    if (!es.libretres.data.Favorites.canAdd(item)) return null
    val isFavorite = remember(items, item.key) { items.any { it.key == item.key } }
    return FavoriteToggle(isFavorite) { favorites.toggle(item) }
}

/** Lo que se guarda en "Mi lista" desde la ficha de un formato: la tarjeta, completada con la ficha. */
fun ProgramUiState.favoriteItem(program: CatalogItem): CatalogItem {
    val detail = detail ?: return program
    return program.copy(
        title = detail.title.ifBlank { program.title },
        images = program.images.ifEmpty { detail.images },
        webPath = program.webPath ?: detail.webPath,
        monoChapter = program.monoChapter || detail.monoChapter,
    )
}

class ExploreScreenState(val viewModel: ExploreViewModel, val state: ExploreUiState)

/**
 * Acción de una raíz al volver a pulsar su sección (subir al principio, enfocar
 * la búsqueda). Cada petición se consume una sola vez, aunque la raíz salga de
 * la composición y vuelva, así que cambiar de sección conserva su scroll.
 */
@Composable
fun RootReselectionEffect(request: Int, onReselect: suspend () -> Unit) {
    var handled by rememberSaveable { mutableIntStateOf(request) }
    val action by rememberUpdatedState(onReselect)
    LaunchedEffect(request) {
        if (request > handled) {
            handled = request
            action()
        }
    }
}

@Composable
fun rememberExploreScreen(repository: CatalogRepository): ExploreScreenState {
    val viewModel: ExploreViewModel = viewModel(factory = viewModelFactory { initializer { ExploreViewModel(repository) } })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return ExploreScreenState(viewModel, state)
}

class LiveScreenState(val viewModel: LiveViewModel, val state: LiveUiState)

@Composable
fun rememberLiveScreen(repository: CatalogRepository, onError: (String) -> Unit): LiveScreenState {
    val viewModel: LiveViewModel = viewModel(factory = viewModelFactory { initializer { LiveViewModel(repository) } })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return LiveScreenState(viewModel, state)
}

class ProgrammingScreenState(val viewModel: ProgrammingViewModel, val state: ProgrammingUiState)

@Composable
fun rememberProgrammingScreen(
    repository: CatalogRepository,
    channelId: String,
    title: String,
    onError: (String) -> Unit,
): ProgrammingScreenState {
    val viewModel: ProgrammingViewModel = viewModel(
        key = "programming-$channelId",
        factory = viewModelFactory { initializer { ProgrammingViewModel(repository, channelId, title) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ErrorEffect(state.error, onError, viewModel::dismissError)
    return ProgrammingScreenState(viewModel, state)
}

class SettingsScreenState(val viewModel: SettingsViewModel, val account: AccountUiState)

@Composable
fun rememberSettingsScreen(app: es.libretres.AppContainer): SettingsScreenState {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    appSettings = app.settings,
                    documentCache = app.documentCache,
                    sessionRepository = app.session,
                    appContext = context.applicationContext,
                )
            }
        },
    )
    val account by viewModel.account.collectAsStateWithLifecycle()
    return SettingsScreenState(viewModel, account)
}

private const val LIVE_REFRESH_MS = 60_000L
