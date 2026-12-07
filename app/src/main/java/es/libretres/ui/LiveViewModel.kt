package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveUiState(
    val items: List<CatalogItem> = emptyList(),
    val channels: Map<String, Channel> = emptyMap(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isStale: Boolean = false,
    val error: LoadError? = null,
)

/** Directos: qué se está emitiendo ahora en cada canal, según `row/live`. */
class LiveViewModel(
    private val repository: CatalogRepository,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(LiveUiState())
    val uiState: StateFlow<LiveUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null
    private var lastLoadedAtMillis = 0L

    init {
        load(forceRefresh = false)
    }

    fun retry() = load(forceRefresh = true)

    /** Refresco manual (pull-to-refresh). */
    fun refresh() = load(forceRefresh = true)

    /** Al volver a primer plano, solo refresca si ha pasado más de [REFRESH_AFTER_MS]. */
    fun onResumed() {
        if (lastLoadedAtMillis > 0L &&
            System.currentTimeMillis() - lastLoadedAtMillis > REFRESH_AFTER_MS &&
            !mutableUiState.value.isLoading
        ) {
            load(forceRefresh = true)
        }
    }

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    private fun load(forceRefresh: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            val hasItems = mutableUiState.value.items.isNotEmpty()
            mutableUiState.update { it.copy(isLoading = !hasItems, isRefreshing = hasItems, error = null) }
            try {
                val module = repository.loadLiveRow(forceRefresh)
                lastLoadedAtMillis = System.currentTimeMillis()
                mutableUiState.update {
                    it.copy(
                        items = module.value.items.distinctBy(CatalogItem::id),
                        isLoading = false,
                        isRefreshing = false,
                        isStale = module.isStale,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, isRefreshing = false, error = error.toLoadError()) }
                return@launch
            }
            try {
                val channels = repository.loadChannels().value
                mutableUiState.update { it.copy(channels = channels) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Sin logos se sigue igual.
            }
        }
    }

    private companion object {
        const val REFRESH_AFTER_MS = 60_000L
    }
}
