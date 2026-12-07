package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.SearchEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Resultado de la pestaña seleccionada: sin consulta, cargando, cargado o fallido. */
sealed interface ResultsState {
    data object Idle : ResultsState
    data object Loading : ResultsState
    data class Loaded(val items: List<CatalogItem>) : ResultsState
    data class Failed(val error: LoadError) : ResultsState
}

data class SearchUiState(
    val query: String = "",
    val entities: List<SearchEntity> = emptyList(),
    val selectedEntity: SearchEntity? = null,
    val results: ResultsState = ResultsState.Idle,
    /** Página cargada y total, de la última consulta completada. */
    val page: Int = 0,
    val totalPages: Int = 0,
    val isLoadingMore: Boolean = false,
    val error: LoadError? = null,
) {
    val isTextSearch: Boolean get() = query.trim().length >= MIN_QUERY_LENGTH
    val items: List<CatalogItem> get() = (results as? ResultsState.Loaded)?.items.orEmpty()
    val hasMore: Boolean get() = totalPages > 0 && page < totalPages

    companion object {
        const val MIN_QUERY_LENGTH = 3
    }
}

/**
 * Buscador al estilo de la app oficial: campo de texto y, debajo, las pestañas
 * de tipos que publica `page/search` (Formatos, Capítulos, Clips, Caras,
 * Pódcast). Cada pestaña es una fila `row/search` con su `entityType`.
 */
class SearchViewModel(
    private val repository: CatalogRepository,
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = mutableUiState.asStateFlow()
    private var entitiesJob: Job? = null
    private var resultsJob: Job? = null
    /** Consulta de la que son los resultados que ya están en pantalla. */
    private var executedQuery: String? = null

    init {
        loadEntities()
        observeQuery()
    }

    private fun loadEntities() {
        entitiesJob?.cancel()
        entitiesJob = viewModelScope.launch {
            try {
                val entities = repository.loadSearchEntities().value
                mutableUiState.update {
                    it.copy(
                        entities = entities,
                        selectedEntity = it.selectedEntity ?: entities.firstOrNull(),
                        error = null,
                    )
                }
                val pending = mutableUiState.value.query.trim()
                if (pending.length >= SearchUiState.MIN_QUERY_LENGTH && executedQuery != pending) {
                    search(pending, page = 0)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(error = error.toLoadError()) }
            }
        }
    }

    fun setQuery(query: String) {
        mutableUiState.update { it.copy(query = query) }
    }

    fun clearQuery() = setQuery("")

    fun selectEntity(entity: SearchEntity) {
        if (entity == mutableUiState.value.selectedEntity) return
        mutableUiState.update { it.copy(selectedEntity = entity) }
        if (mutableUiState.value.isTextSearch) search(mutableUiState.value.query.trim(), page = 0)
    }

    /** Reintenta la consulta pendiente tras un fallo (o la carga de pestañas si falló). */
    fun retry() {
        if (mutableUiState.value.selectedEntity == null) {
            loadEntities()
            return
        }
        val query = mutableUiState.value.query.trim()
        if (query.length >= SearchUiState.MIN_QUERY_LENGTH) search(query, page = 0)
    }

    fun loadMore() {
        val state = mutableUiState.value
        if (!state.hasMore || state.isLoadingMore || state.results !is ResultsState.Loaded) return
        search(state.query.trim(), page = state.page + 1)
    }

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    @OptIn(FlowPreview::class)
    private fun observeQuery() {
        viewModelScope.launch {
            mutableUiState
                .map { it.query.trim() }
                .distinctUntilChanged()
                .debounce(QUERY_DEBOUNCE_MS)
                .collect { query ->
                    if (query.length < SearchUiState.MIN_QUERY_LENGTH) {
                        resultsJob?.cancel()
                        executedQuery = null
                        mutableUiState.update {
                            it.copy(results = ResultsState.Idle, page = 0, totalPages = 0, isLoadingMore = false)
                        }
                        return@collect
                    }
                    search(query, page = 0)
                }
        }
    }

    private fun search(query: String, page: Int) {
        val entity = mutableUiState.value.selectedEntity ?: return
        resultsJob?.cancel()
        resultsJob = viewModelScope.launch {
            val isFirstPage = page == 0 || executedQuery != query
            val previous = if (isFirstPage) emptyList() else mutableUiState.value.items
            mutableUiState.update {
                it.copy(
                    results = if (previous.isEmpty()) ResultsState.Loading else ResultsState.Loaded(previous),
                    isLoadingMore = previous.isNotEmpty(),
                    error = null,
                )
            }
            try {
                val result = repository.search(entity.contentUrl, query, page = page, size = pageSize)
                executedQuery = query
                mutableUiState.update {
                    it.copy(
                        // Sin repetidos: una clave duplicada en la rejilla es un crash.
                        results = ResultsState.Loaded(
                            (if (isFirstPage) result.value.items else previous + result.value.items)
                                .distinctBy(CatalogItem::id),
                        ),
                        page = page,
                        totalPages = result.value.totalPages,
                        isLoadingMore = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update {
                    if (previous.isEmpty()) {
                        it.copy(results = ResultsState.Failed(error.toLoadError()), isLoadingMore = false)
                    } else {
                        it.copy(isLoadingMore = false, error = error.toLoadError())
                    }
                }
            }
        }
    }

    private companion object {
        const val QUERY_DEBOUNCE_MS = 400L
        const val DEFAULT_PAGE_SIZE = 20
    }
}
