package es.libretres.ui

import es.libretres.domain.SortOrder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.HomeRow
import es.libretres.domain.RowLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface SectionState {
    data object Loading : SectionState
    data class Loaded(val items: List<CatalogItem>, val isStale: Boolean) : SectionState
    data class Failed(val error: LoadError) : SectionState
}

/** Una fila de la portada con lo que ya se ha cargado de ella. */
data class HomeSection(
    val row: HomeRow,
    val state: SectionState,
    /** Título de la fila o, si la portada no lo trae, el de la propia lista. */
    val title: String = row.title,
)

data class PortadaUiState(
    val title: String = "",
    /** Color y logo por id de canal, para las filas `CHANNELS`. */
    val channels: Map<String, Channel> = emptyMap(),
    /**
     * Página de una sola fila de contenido (una categoría, un género): en vez de un
     * carrusel con un único elemento que hay que arrastrar en horizontal, se pinta
     * una rejilla con el mismo scroll infinito que "Ver todo".
     */
    val gridRow: HomeRow? = null,
    /** Orden elegido para la rejilla; `null` es el que publica la API. */
    val gridSort: SortOrder? = null,
    /** Con sesión, la categoría ofrece también sus «Recomendados». */
    val signedIn: Boolean = false,
    val gridPage: Int = 0,
    val gridTotalPages: Int = 0,
    val isLoadingMore: Boolean = false,
    val sections: List<HomeSection> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isFeedStale: Boolean = false,
    val error: LoadError? = null,
) {
    val isStale: Boolean
        get() = isFeedStale || sections.any { (it.state as? SectionState.Loaded)?.isStale == true }

    /** Items de la rejilla, cuando la página es de una sola fila. */
    val gridItems: List<CatalogItem>
        get() = gridRow?.let { row -> sections.firstOrNull { it.row.id == row.id }?.state }
            ?.let { (it as? SectionState.Loaded)?.items }
            .orEmpty()

    val gridHasMore: Boolean get() = gridTotalPages > 0 && gridPage < gridTotalPages

    /**
     * Órdenes que admite la rejilla: los de «Filtrar» en una categoría completa, o
     * ninguno. Recomendados, sólo si la categoría lo publica y hay sesión: sin ella
     * la API devuelve la lista vacía.
     */
    val sortOptions: List<SortOrder>
        get() {
            val row = gridRow?.takeIf { it.sortable } ?: return emptyList()
            return SortOrder.entries.filter { it != SortOrder.RECOMMENDED || (signedIn && row.recommendedUrl != null) }
        }

    /** El orden que se ve ahora: el elegido o, si no, el de la API (más vistos). */
    val currentSort: SortOrder
        get() = gridSort ?: gridRow?.defaultSort ?: SortOrder.POPULAR

    /** URL de la rejilla en el orden elegido; en el de la API, la suya tal cual. */
    val gridUrl: String?
        get() = gridRow?.let { row ->
            gridSort?.takeIf { it != row.defaultSort }?.let(row::sortedUrl) ?: row.contentUrl
        }
}

/**
 * Una página con `rows`: la portada principal, la de un canal, una categoría o
 * los últimos 7 días. Cada fila se carga por separado para que una lenta no
 * bloquee al resto; las vacías desaparecen.
 */
class PortadaViewModel(
    private val repository: CatalogRepository,
    private val url: String,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(PortadaUiState())
    val uiState: StateFlow<PortadaUiState> = mutableUiState.asStateFlow()

    private var feedJob: Job? = null
    /** Ámbito de las cargas de fila del feed actual; un refresh las cancela en bloque. */
    /** Ámbito de las filas: hijo del ViewModel y cancelado al limpiarlo. */
    private val rowScope = SectionsScope(viewModelScope)
    private val sectionLoads = Semaphore(MAX_PARALLEL_SECTION_LOADS)
    private var lastLoadedAtMillis = 0L

    /** Fila que se pinta como rejilla; `null` si la página es una portada normal. */
    private var gridRowUrl: String? = null

    override fun onCleared() {
        // El ámbito de filas es hijo del ViewModel, pero se apaga aquí de forma
        // explícita: no se deja al azar de la propagación.
        rowScope.cancel()
        super.onCleared()
    }

    init {
        load(forceRefresh = false)
    }

    fun refresh() = load(forceRefresh = true)

    /** Al volver a primer plano: si la portada tiene más de [REFRESH_AFTER_MS] se recarga. */
    fun onResumed() {
        if (System.currentTimeMillis() - lastLoadedAtMillis > REFRESH_AFTER_MS && !mutableUiState.value.isLoading) {
            load(forceRefresh = false)
        }
    }

    /** Las filas de directos cambian cada pocos minutos: se recargan solas mientras la pantalla está visible. */
    fun refreshLiveSections() {
        val scope = rowScope.current ?: return
        mutableUiState.value.sections
            .filter { it.row.isLive && it.state !is SectionState.Loading }
            .forEach { section -> scope.launch { loadSection(section.row, forceRefresh = true) } }
    }

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    fun retrySection(row: HomeRow) {
        val alreadyLoading = mutableUiState.value.sections.any { it.row.id == row.id && it.state is SectionState.Loading }
        if (alreadyLoading) return
        val scope = rowScope.current ?: return
        updateSection(row.id, SectionState.Loading)
        scope.launch { loadSection(row, forceRefresh = true) }
    }

    private fun load(forceRefresh: Boolean) {
        feedJob?.cancel()
        val scope = rowScope.restart()
        feedJob = viewModelScope.launch {
            // Primero la copia local, aunque esté caducada: la portada aparece al
            // instante y la red solo la revalida (con ETag, un 304 si no cambió).
            if (mutableUiState.value.sections.isEmpty()) showCachedCopy(scope)
            val hadSections = mutableUiState.value.sections.isNotEmpty()
            mutableUiState.update { it.copy(isLoading = !hadSections, isRefreshing = hadSections, error = null) }
            val feed = try {
                repository.loadPortada(url, forceRefresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { ui ->
                    ui.copy(
                        isLoading = false,
                        isRefreshing = false,
                        // Con copia local mostrada, un fallo de red solo la marca como antigua.
                        isFeedStale = hadSections,
                        error = if (hadSections) null else error.toLoadError(),
                    )
                }
                return@launch
            }

            val rows = feed.value.rows.filter { it.isRenderable }
            gridRowUrl = rows.singleOrNull()?.takeIf { it.isFlatCandidate && it.layout.isContent }?.contentUrl
            lastLoadedAtMillis = System.currentTimeMillis()
            mutableUiState.update { ui ->
                // Las filas que ya estaban conservan su contenido mientras se revalidan.
                val previous = ui.sections.associateBy { it.row.contentUrl }
                ui.copy(
                    title = feed.value.title.trim(),
                    sections = rows.map { row -> previous[row.contentUrl]?.copy(row = row) ?: HomeSection(row, SectionState.Loading) },
                    isLoading = false,
                    isRefreshing = false,
                    isFeedStale = feed.isStale,
                    gridRow = rows.singleOrNull()?.takeIf { it.isFlatCandidate && it.layout.isContent },
                    gridPage = 0,
                    gridTotalPages = if (gridRowUrl != null) ui.gridTotalPages else 0,
                )
            }
            rows.forEach { row -> scope.launch { loadSection(row, forceRefresh) } }
            // Los logos de canal son un extra: si fallan, la tarjeta se pinta con el color.
            scope.launch {
                val channels = try {
                    repository.loadChannels().value
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                } ?: return@launch
                mutableUiState.update { it.copy(channels = channels) }
            }
        }
    }

    private suspend fun showCachedCopy(scope: CoroutineScope) {
        val cached = try {
            repository.loadPortada(url, cachedOnly = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        val rows = cached.value.rows.filter { it.isRenderable }
        val cachedGridRow = rows.singleOrNull()?.takeIf { it.isFlatCandidate && it.layout.isContent }
        gridRowUrl = cachedGridRow?.contentUrl
        mutableUiState.update {
            it.copy(
                title = cached.value.title.trim(),
                sections = rows.map { row -> HomeSection(row, SectionState.Loading) },
                gridRow = cachedGridRow,
                isLoading = false,
            )
        }
        rows.forEach { row ->
            scope.launch {
                val module = try {
                    repository.loadModule(row.contentUrl.orEmpty(), row.title, cachedOnly = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@launch
                }
                // Solo si la fila sigue pendiente: la revalidación puede haber llegado antes.
                mutableUiState.update { ui ->
                    ui.copy(
                        sections = ui.sections.map { section ->
                            if (section.row.id == row.id && section.state is SectionState.Loading) {
                                section.copy(
                                    state = SectionState.Loaded(module.value.items, isStale = false),
                                    title = module.value.title.ifBlank { section.title },
                                )
                            } else {
                                section
                            }
                        },
                    )
                }
            }
        }
    }

    /** Al entrar o salir de la cuenta: sin sesión, Recomendados vuelve al orden de la API. */
    fun setSignedIn(signedIn: Boolean) {
        val state = mutableUiState.value
        if (state.signedIn == signedIn) return
        mutableUiState.update { it.copy(signedIn = signedIn) }
        if (!signedIn && state.gridSort == SortOrder.RECOMMENDED) {
            setSort(state.gridRow?.defaultSort ?: SortOrder.POPULAR)
        }
    }

    /**
     * Cambia el orden de la rejilla: vuelve a la primera página en el orden nuevo. Lo
     * que llegue tarde del orden anterior se descarta (ver [loadSection] y [loadMore]).
     */
    fun setSort(order: SortOrder) {
        val state = mutableUiState.value
        val row = state.gridRow ?: return
        if (!row.sortable || order == state.currentSort) return
        val scope = rowScope.current ?: return
        mutableUiState.update { ui ->
            ui.copy(
                gridSort = order,
                gridPage = 0,
                gridTotalPages = 0,
                isLoadingMore = false,
                sections = ui.sections.map { if (it.row.id == row.id) it.copy(state = SectionState.Loading) else it },
            )
        }
        scope.launch { loadSection(row, forceRefresh = false) }
    }

    /** Siguiente página de la rejilla (páginas de una sola fila). */
    fun loadMore() {
        val state = mutableUiState.value
        val url = state.gridUrl ?: return
        if (!state.gridHasMore || state.isLoadingMore) return
        val scope = rowScope.current ?: return
        mutableUiState.update { it.copy(isLoadingMore = true) }
        scope.launch {
            try {
                val page = repository.loadModulePage(url, state.gridPage + 1)
                // Si entretanto se cambió el orden, esta página es de otra lista.
                if (mutableUiState.value.gridUrl != url) return@launch
                mutableUiState.update { ui ->
                    val rowId = ui.gridRow?.id
                    ui.copy(
                        sections = ui.sections.map { section ->
                            if (section.row.id != rowId) {
                                section
                            } else {
                                val loaded = section.state as? SectionState.Loaded ?: return@map section
                                section.copy(
                                    state = loaded.copy(
                                        items = (loaded.items + page.value.items).distinctBy(CatalogItem::id),
                                    ),
                                )
                            }
                        },
                        gridPage = page.value.page,
                        gridTotalPages = page.value.totalPages,
                        isLoadingMore = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableUiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    private suspend fun loadSection(row: HomeRow, forceRefresh: Boolean) {
        var title: String? = null
        val state = sectionLoads.withPermit {
            try {
                if (row.contentUrl != null && row.contentUrl == gridRowUrl) {
                    // La primera página se pide paginada para conocer el total, y en el
                    // orden elegido; si cambia mientras llega, esta respuesta sobra.
                    val url = mutableUiState.value.gridUrl ?: row.contentUrl
                    val page = repository.loadModulePage(url, 0, forceRefresh)
                    if (mutableUiState.value.gridUrl != url) return
                    title = row.title
                    mutableUiState.update {
                        it.copy(gridPage = page.value.page, gridTotalPages = page.value.totalPages)
                    }
                    return@withPermit SectionState.Loaded(
                        page.value.items.distinctBy(CatalogItem::id),
                        page.isStale,
                    )
                }
                val module = repository.loadModule(row.contentUrl.orEmpty(), row.title, forceRefresh)
                title = module.value.title
                SectionState.Loaded(module.value.items, module.isStale)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                SectionState.Failed(error.toLoadError())
            }
        }
        // Una fila vacía desaparece en vez de dejar un hueco.
        if (state is SectionState.Loaded && state.items.isEmpty()) {
            mutableUiState.update { ui -> ui.copy(sections = ui.sections.filterNot { it.row.id == row.id }) }
        } else {
            updateSection(row.id, state, title)
        }
    }

    private fun updateSection(rowId: Int, state: SectionState, title: String? = null) {
        mutableUiState.update { ui ->
            ui.copy(
                sections = ui.sections.map { section ->
                    if (section.row.id != rowId) {
                        section
                    } else {
                        section.copy(state = state, title = title?.ifBlank { null } ?: section.title)
                    }
                },
            )
        }
    }

    /** Presentaciones que se pueden reordenar en una rejilla sin perder sentido. */
    private val RowLayout.isContent: Boolean
        get() = this == RowLayout.POSTER || this == RowLayout.LANDSCAPE ||
            this == RowLayout.SQUARE || this == RowLayout.MOSAIC || this == RowLayout.RANKED

    private companion object {
        const val MAX_PARALLEL_SECTION_LOADS = 6
        const val REFRESH_AFTER_MS = 120_000L
    }
}
