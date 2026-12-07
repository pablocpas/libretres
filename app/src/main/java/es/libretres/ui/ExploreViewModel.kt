package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.Channel
import es.libretres.domain.ExploreSection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExploreUiState(
    val sections: List<ExploreSection> = emptyList(),
    /** Colores y logos por id de canal, del servicio de propiedades. */
    val channels: Map<String, Channel> = emptyMap(),
    val isLoading: Boolean = true,
    val error: LoadError? = null,
)

/** Menú de Explorar: canales, categorías y últimos 7 días, leídos de la API. */
class ExploreViewModel(
    private val repository: CatalogRepository,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null

    init {
        load(forceRefresh = false)
    }

    fun retry() = load(forceRefresh = true)

    private fun load(forceRefresh: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoading = true, error = null) }
            try {
                val sections = repository.loadExplore(forceRefresh).value
                mutableUiState.update { it.copy(sections = sections, isLoading = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, error = error.toLoadError()) }
                return@launch
            }
            // Los logos son un extra: si fallan, las tarjetas se pintan con su color.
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
}
