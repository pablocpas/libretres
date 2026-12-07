package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModuleUiState(
    val title: String,
    val layout: RowLayout = RowLayout.LANDSCAPE,
    val size: RowSize = RowSize.L,
    val items: List<CatalogItem> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 1,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isStale: Boolean = false,
    val error: LoadError? = null,
) {
    val hasMore: Boolean get() = totalPages > 0 && page < totalPages
}

/** Lista completa de una fila ("Ver todo"), con paginación. La caché evita repetir la petición de la portada. */
class ModuleViewModel(
    private val repository: CatalogRepository,
    private val url: String,
    initialTitle: String,
    layout: RowLayout,
    size: RowSize,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(ModuleUiState(title = initialTitle, layout = layout, size = size))
    val uiState: StateFlow<ModuleUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null

    init {
        load(forceRefresh = false)
    }

    fun refresh() = load(forceRefresh = true)

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    fun loadMore() {
        val state = mutableUiState.value
        if (!state.hasMore || state.isLoadingMore || state.isLoading) return
        job = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoadingMore = true) }
            try {
                val result = repository.loadModulePage(url, state.page + 1)
                mutableUiState.update {
                    it.copy(
                        items = (it.items + result.value.items).distinctBy(CatalogItem::id),
                        page = result.value.page,
                        totalPages = result.value.totalPages,
                        isLoadingMore = false,
                        isStale = it.isStale || result.isStale,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoadingMore = false, error = error.toLoadError()) }
            }
        }
    }

    private fun load(forceRefresh: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            val hasItems = mutableUiState.value.items.isNotEmpty()
            mutableUiState.update { it.copy(isLoading = !hasItems, isRefreshing = hasItems, error = null) }
            try {
                val module = repository.loadModule(url, mutableUiState.value.title, forceRefresh)
                mutableUiState.update {
                    it.copy(
                        title = module.value.title.ifBlank { it.title },
                        items = module.value.items.distinctBy(CatalogItem::id),
                        page = 0,
                        totalPages = module.value.totalPages,
                        isLoading = false,
                        isRefreshing = false,
                        isStale = module.isStale,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, isRefreshing = false, error = error.toLoadError()) }
            }
        }
    }
}
