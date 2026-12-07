package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.ContentKind
import es.libretres.domain.VideoDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class VideoUiState(
    /** Lo que ya sabíamos del item antes de abrir la ficha; permite pintar y reproducir sin esperar. */
    val item: CatalogItem,
    val detail: VideoDetail? = null,
    /** Filas de contenido relacionado que publica la propia ficha ("Clips", "Te puede interesar"…). */
    val related: List<HomeSection> = emptyList(),
    /**
     * Capítulos de la temporada de este capítulo, paginados.
     *
     * La ficha de un capítulo publica su fila por `episodeId`, que trae **sólo su
     * temporada** y de una página: sin paginar se veían 8 y parecía que no había más.
     * Los de todas las temporadas están en la ficha de la serie.
     */
    val chapters: List<CatalogItem> = emptyList(),
    val chaptersPage: Int = 0,
    val chaptersTotalPages: Int = 1,
    val isLoadingMoreChapters: Boolean = false,
    /** Si la temporada no se pudo cargar. Sin esto, "no carga" se veía igual que "no hay". */
    val chaptersError: LoadError? = null,
    /** Los datos de la pestaña de detalles, iguales que en la ficha de un formato. */
    val facts: FichaFacts = FichaFacts(),
    /** El canal de la cadena, resuelto por su id. */
    val channel: Channel? = null,
    /** En un clip, el capítulo entero del que sale. */
    val fullEpisode: CatalogItem? = null,
    /** Tráiler, si la ficha lo publica. */
    val trailer: CatalogItem? = null,
    val isLoading: Boolean = true,
    val error: LoadError? = null,
) {
    val chaptersHasMore: Boolean get() = chaptersPage < chaptersTotalPages
}

/** Ficha de un vídeo, clip o grabación: cabecera, sinopsis y contenido relacionado. */
class VideoViewModel(
    private val repository: CatalogRepository,
    item: CatalogItem,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(VideoUiState(item = item))
    val uiState: StateFlow<VideoUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null
    /** Ámbito de las filas relacionadas: hijo del ViewModel y cancelado al limpiarlo. */
    private val rowScope = SectionsScope(viewModelScope)
    private var chaptersUrl: String = ""
    private val relatedLoads = Semaphore(MAX_PARALLEL_RELATED)

    override fun onCleared() {
        // El ámbito de filas es hijo del ViewModel, pero se apaga aquí de forma
        // explícita: no se deja al azar de la propagación.
        rowScope.cancel()
        super.onCleared()
    }


    init {
        load()
    }

    fun retry() = load()

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    fun retrySection(row: es.libretres.domain.HomeRow) {
        val alreadyLoading = mutableUiState.value.related.any { it.row.id == row.id && it.state is SectionState.Loading }
        if (alreadyLoading) return
        val scope = rowScope.current ?: return
        updateSection(row.id, SectionState.Loading)
        scope.launch { loadSection(row) }
    }

    private fun load() {
        job?.cancel()
        val scope = rowScope.restart()
        job = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoading = true, error = null) }
            val href = mutableUiState.value.item.pageHref
            if (href == null) {
                mutableUiState.update { it.copy(isLoading = false) }
                return@launch
            }
            try {
                val page = repository.loadPage(href).value
                val item = if (page.item.kind == ContentKind.UNKNOWN) mutableUiState.value.item else page.item
                mutableUiState.update {
                    it.copy(
                        item = item,
                        detail = VideoDetail(
                            item = item,
                            description = item.description,
                            genres = listOfNotNull(item.genre),
                            durationMs = item.durationMs,
                            ageRating = item.ageRating,
                            productionYear = item.productionYear,
                            webPath = item.webPath,
                        ),
                        facts = FichaFacts(
                            description = item.description,
                            channelTitle = item.channelTitle,
                            productionYear = item.productionYear,
                            genre = item.genre,
                            category = item.category,
                            ageRating = item.ageRating,
                            originalTitle = item.originalTitle,
                            tags = page.tags,
                            languages = page.languages,
                            contentWarnings = page.contentWarnings,
                        ),
                        fullEpisode = page.fullEpisode?.let { episode ->
                            episode.copy(
                                title = item.formatTitle ?: item.title,
                                formatId = item.formatId,
                                formatTitle = item.formatTitle,
                            )
                        },
                        trailer = page.trailer?.takeIf { it.resourceId != item.resourceId },
                        isLoading = false,
                    )
                }
                // Las filas de la propia ficha: capítulos de su serie, clips, extras,
                // relacionado y reparto. Las que vuelven vacías se descartan solas.
                item.channelId?.let { channelId ->
                    scope.launch {
                        try {
                            repository.loadChannels().value[channelId]
                                ?.let { channel -> mutableUiState.update { it.copy(channel = channel) } }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Sin canal la ficha sigue siendo útil: no se avisa de esto.
                        }
                    }
                }
                // Los capítulos van aparte de las filas: tienen paginación propia.
                val chaptersRow = page.rows.firstOrNull { it.type.uppercase() == "EPISODE" && it.contentUrl != null }
                chaptersUrl = chaptersRow?.contentUrl.orEmpty()
                val rows = withCast(
                    page.rows.filter { it.isRenderable && it.contentUrl != chaptersUrl },
                )
                mutableUiState.update { it.copy(related = rows.map { row -> HomeSection(row, SectionState.Loading) }) }
                rows.forEach { row -> scope.launch { loadSection(row) } }
                if (chaptersUrl.isNotBlank()) loadChapters(page = 0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, error = error.toLoadError()) }
            }
        }
    }

    /** Capítulos de la temporada, de página en página. */
    fun loadMoreChapters() {
        val state = mutableUiState.value
        val scope = rowScope.current ?: return
        if (!state.chaptersHasMore || state.isLoadingMoreChapters || chaptersUrl.isBlank()) return
        scope.launch { loadChapters(page = state.chaptersPage + 1) }
    }

    /** Reintenta la temporada cuando su carga falló. */
    fun retryChapters() {
        val state = mutableUiState.value
        if (chaptersUrl.isBlank() || state.isLoadingMoreChapters) return
        val scope = rowScope.current ?: return
        mutableUiState.update { it.copy(chaptersError = null) }
        val nextPage = if (state.chapters.isEmpty()) 0 else state.chaptersPage + 1
        scope.launch { loadChapters(page = nextPage, forceRefresh = nextPage == 0) }
    }

    private suspend fun loadChapters(page: Int, forceRefresh: Boolean = false) {
        if (page > 0) mutableUiState.update { it.copy(isLoadingMoreChapters = true) }
        try {
            val module = repository.loadModulePage(chaptersUrl, page, forceRefresh)
            mutableUiState.update {
                it.copy(
                    chapters = (if (page == 0) module.value.items else it.chapters + module.value.items)
                        .distinctBy(CatalogItem::id),
                    chaptersPage = module.value.page,
                    chaptersTotalPages = module.value.totalPages,
                    isLoadingMoreChapters = false,
                    chaptersError = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Sin esto, un fallo de red dejaba la pestaña vacía sin decir nada.
            mutableUiState.update {
                it.copy(isLoadingMoreChapters = false, chaptersError = error.toLoadError())
            }
        }
    }

    private suspend fun loadSection(row: es.libretres.domain.HomeRow) {
        var title: String? = null
        val state = relatedLoads.withPermit {
            try {
                val module = repository.loadModule(row.contentUrl.orEmpty(), row.title)
                title = module.value.title
                SectionState.Loaded(module.value.items, module.isStale)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                SectionState.Failed(error.toLoadError())
            }
        }
        if (state is SectionState.Loaded && state.items.isEmpty()) {
            mutableUiState.update { ui -> ui.copy(related = ui.related.filterNot { it.row.id == row.id }) }
        } else {
            updateSection(row.id, state, title)
        }
    }

    private fun updateSection(rowId: Int, state: SectionState, title: String? = null) {
        mutableUiState.update { ui ->
            ui.copy(
                related = ui.related.map { section ->
                    if (section.row.id != rowId) section
                    else section.copy(state = state, title = title?.ifBlank { null } ?: section.title)
                },
            )
        }
    }

    /**
     * El reparto no se pierde por el límite de filas: es lo que enseña Detalles, y
     * quedaba fuera cuando la ficha publicaba muchas filas.
     */
    private fun withCast(rows: List<es.libretres.domain.HomeRow>): List<es.libretres.domain.HomeRow> {
        val kept = rows.filterNot { it.isCast }.take(MAX_RELATED_ROWS)
        // Se conserva el orden que publica la ficha.
        return rows.filter { it in kept || it.isCast }
    }

    private companion object {
        const val MAX_RELATED_ROWS = 4
        const val MAX_PARALLEL_RELATED = 3
    }
}
