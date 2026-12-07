package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.ProgrammingEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProgrammingUiState(
    val channelId: String,
    val title: String,
    /** 0 = hoy, -1 = ayer, 1 = mañana… */
    val dayOffset: Int = 0,
    val entries: List<ProgrammingEntry> = emptyList(),
    val isLoading: Boolean = true,
    val error: LoadError? = null,
)

/** Parrilla de un canal: la EPG de un día, con navegación por días. */
class ProgrammingViewModel(
    private val repository: CatalogRepository,
    channelId: String,
    initialTitle: String,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(ProgrammingUiState(channelId = channelId, title = initialTitle))
    val uiState: StateFlow<ProgrammingUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null

    init {
        load()
    }

    fun selectDay(offset: Int) {
        if (offset == mutableUiState.value.dayOffset) return
        mutableUiState.update { it.copy(dayOffset = offset) }
        load()
    }

    fun retry() = load()

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    private fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoading = true, error = null) }
            val state = mutableUiState.value
            try {
                val entries = repository.loadProgramming(state.channelId, dateFor(state.dayOffset)).value
                mutableUiState.update { it.copy(entries = entries, isLoading = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, error = error.toLoadError()) }
            }
        }
    }

    /** La API espera `dd-MM-yyyy`. */
    private fun dateFor(dayOffset: Int): String {
        val day = System.currentTimeMillis() + dayOffset * 24L * 60 * 60 * 1_000
        return SimpleDateFormat("dd-MM-yyyy", Locale.ROOT).format(Date(day))
    }
}
