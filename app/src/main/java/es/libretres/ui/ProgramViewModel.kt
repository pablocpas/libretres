package es.libretres.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.libretres.data.CatalogRepository
import es.libretres.data.PageDetail
import es.libretres.domain.AtresplayerUrls
import es.libretres.domain.CatalogItem
import es.libretres.domain.FormatDetail
import es.libretres.domain.Channel
import es.libretres.domain.HomeRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProgramUiState(
    val formatId: String,
    val title: String,
    val detail: FormatDetail? = null,
    /** `null` = "Todos". */
    val selectedSeasonId: String? = null,
    val episodes: List<CatalogItem> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 1,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val isStale: Boolean = false,
    val error: LoadError? = null,
    /**
     * Las demás filas de la ficha: clips, extras, contenido relacionado y reparto.
     * La de capítulos no está aquí, va en [episodes].
     */
    val related: List<HomeSection> = emptyList(),
    /** El canal de la cadena, resuelto desde su id: la ficha sólo publica el id. */
    val channel: Channel? = null,
) {
    val hasMore: Boolean get() = page < totalPages
}

/**
 * Ficha de formato: temporadas y episodios paginados. Los episodios salen de la
 * fila `EPISODE` que publica la propia ficha, así que al cambiar de temporada se
 * vuelve a pedir la página acotada (`?seasonId=`) y se usa la fila nueva.
 */
class ProgramViewModel(
    private val repository: CatalogRepository,
    formatId: String,
    initialTitle: String,
    /**
     * La tarjeta desde la que se abrió la ficha, si se conoce.
     *
     * Es el respaldo de la cabecera. Sin él, si la página del formato llegaba vacía
     * o a medias, la ficha se quedaba sin título y sin imagen **aunque la tarjeta
     * las tuviera**: se veía un botón de reproducir flotando entre dos huecos.
     */
    private val openedFrom: CatalogItem? = null,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(
        ProgramUiState(
            formatId = formatId,
            title = initialTitle,
            // La cabecera arranca con lo que ya se sabía de la tarjeta.
            detail = openedFrom?.let(::formatDetailOf),
        ),
    )
    val uiState: StateFlow<ProgramUiState> = mutableUiState.asStateFlow()
    private var job: Job? = null
    private var episodesUrl: String = ""
    /** Ámbito de las demás filas: hijo del ViewModel y cancelado al limpiarlo. */
    private val rowScope = SectionsScope(viewModelScope)
    private val rows = FichaRows(repository, mutableUiState, get = ProgramUiState::related, set = { copy(related = it) })

    override fun onCleared() {
        // El ámbito de filas es hijo del ViewModel, pero se apaga aquí de forma
        // explícita: no se deja al azar de la propagación.
        rowScope.cancel()
        super.onCleared()
    }


    init {
        load(forceRefresh = false)
    }

    fun selectSeason(seasonId: String?) {
        if (seasonId == mutableUiState.value.selectedSeasonId) return
        mutableUiState.update { it.copy(selectedSeasonId = seasonId, episodes = emptyList(), page = 0, totalPages = 1) }
        load(forceRefresh = true)
    }

    fun loadMore() {
        val state = mutableUiState.value
        val url = episodesUrl.takeIf { it.isNotBlank() } ?: return
        if (!state.hasMore || state.isLoadingMore || state.isLoading) return
        job = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoadingMore = true) }
            try {
                val result = repository.loadModulePage(url, state.page + 1)
                mutableUiState.update {
                    it.copy(
                        episodes = (it.episodes + result.value.items).distinctBy(CatalogItem::id),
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

    fun retry() {
        mutableUiState.update { it.copy(error = null) }
        if (mutableUiState.value.episodes.isEmpty()) load(forceRefresh = true) else loadMore()
    }

    fun retrySection(row: HomeRow) = rows.retry(rowScope.current, row)

    fun dismissError() {
        mutableUiState.update { it.copy(error = null) }
    }

    private fun load(forceRefresh: Boolean) {
        job?.cancel()
        val sectionsScope = rowScope.restart()
        job = viewModelScope.launch {
            val hasContent = mutableUiState.value.episodes.isNotEmpty()
            mutableUiState.update { it.copy(isLoading = !hasContent, error = null) }
            val seasonId = mutableUiState.value.selectedSeasonId
            val detailLoad = try {
                repository.loadFormatPage(mutableUiState.value.formatId, seasonId, forceRefresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, error = error.toLoadError()) }
                return@launch
            }
            val detail: PageDetail = detailLoad.value
            // Qué fila es "el contenido del formato" es una regla del catálogo, no
            // de la pantalla: vive (y se prueba) en `formatContentUrl`.
            episodesUrl = AtresplayerUrls.formatContentUrl(mutableUiState.value.formatId, seasonId, detail.rows)
            detail.item.channelId?.takeIf { it != AtresplayerUrls.HOME_CHANNEL_ID }?.let { channelId ->
                sectionsScope.loadChannel(repository, channelId) { channel -> mutableUiState.update { it.copy(channel = channel) } }
            }
            // La cabecera se pinta ya; el cuerpo sigue cargando hasta saber qué
            // capítulos hay. Si se daba por cargado aquí, una película pasaba un
            // instante por "no hay capítulos" y con pestaña de capítulos, y luego
            // cambiaba: un parpadeo en cada ficha.
            val format = formatDetailOf(mutableUiState.value.detail, detail)
            mutableUiState.update {
                it.copy(
                    detail = format,
                    title = format.title.ifBlank { it.title },
                    isStale = detailLoad.isStale,
                )
            }

            // Las demás filas de la ficha (clips, extras, relacionado, reparto) se
            // cargan aparte: la de capítulos ya se pide como contenido propio.
            rows.show(sectionsScope, detail.rows.filter { it.contentUrl != null && it.contentUrl != episodesUrl }.keepingCast(MAX_RELATED_ROWS))

            // Las películas (`monoChapter: true`) publican en `episode` el enlace directo a su vídeo.
            val directEpisodeHref = detail.episodeHref?.takeIf { seasonId == null }
            if (directEpisodeHref != null) {
                try {
                    val episodePage = repository.loadPage(directEpisodeHref, forceRefresh)
                    val ep = episodePage.value.item
                    val single = ep.copy(
                        kind = if (ep.kind == es.libretres.domain.ContentKind.UNKNOWN) es.libretres.domain.ContentKind.EPISODE else ep.kind,
                        formatId = ep.formatId ?: mutableUiState.value.formatId,
                        playerHref = episodePage.value.playerHref ?: ep.playerHref,
                        monoChapter = true,
                    )
                    mutableUiState.update {
                        it.copy(
                            episodes = listOf(single),
                            page = 0,
                            totalPages = 1,
                            isLoading = false,
                            isStale = it.isStale || episodePage.isStale,
                        )
                    }
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Si el enlace directo falla, se intenta la búsqueda de episodios.
                }
            }

            val url = episodesUrl
            if (url.isBlank()) {
                mutableUiState.update { it.copy(episodes = emptyList(), page = 0, totalPages = 1, isLoading = false) }
                return@launch
            }
            try {
                val page = repository.loadModulePage(url, 0, forceRefresh)
                mutableUiState.update {
                    it.copy(
                        episodes = page.value.items,
                        page = 0,
                        totalPages = page.value.totalPages,
                        isLoading = false,
                        isStale = it.isStale || page.isStale,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { it.copy(isLoading = false, error = error.toLoadError()) }
            }
        }
    }

    /** Cabecera construida con lo que publica la tarjeta, antes de pedir la ficha. */
    private fun formatDetailOf(item: CatalogItem): FormatDetail = FormatDetail(
        id = item.resourceId.ifBlank { item.id },
        title = item.title,
        description = item.description,
        images = item.images,
        ageRating = item.ageRating,
        category = item.category,
        genre = item.genre,
        channelTitle = item.channelTitle,
        channelLogoUrl = item.channelLogoUrl,
        productionYear = item.productionYear,
        claim = item.claim,
        originalTitle = item.originalTitle,
        monoChapter = item.monoChapter,
        webPath = item.webPath,
    )

    /** La ficha de temporada repite el mismo formato, así que se conserva lo que ya se sabía. */
    private fun formatDetailOf(previous: FormatDetail?, detail: PageDetail): FormatDetail {
        val item = detail.item
        val own = detail.seasons.isNotEmpty() || detail.rows.isNotEmpty()
        return FormatDetail(
            id = item.id.ifBlank { previous?.id.orEmpty() },
            // La página de una temporada se titula "Temporada 16": el nombre de la
            // serie no se pierde por elegir temporada.
            title = previous?.title?.takeIf { it.isNotBlank() && own }
                ?: item.title.ifBlank { previous?.title.orEmpty() },
            description = item.description ?: previous?.description,
            images = item.images.ifEmpty { previous?.images.orEmpty() },
            seasons = detail.seasons.ifEmpty { previous?.seasons.orEmpty() },
            ageRating = item.ageRating ?: previous?.ageRating,
            category = item.category ?: previous?.category,
            genre = item.genre ?: previous?.genre,
            channelTitle = item.channelTitle ?: previous?.channelTitle,
            channelLogoUrl = item.channelLogoUrl ?: previous?.channelLogoUrl,
            productionYear = item.productionYear ?: previous?.productionYear,
            claim = item.claim ?: previous?.claim,
            originalTitle = item.originalTitle ?: previous?.originalTitle,
            monoChapter = item.monoChapter || previous?.monoChapter == true,
            tags = detail.tags.ifEmpty { previous?.tags.orEmpty() },
            webPath = item.webPath ?: previous?.webPath,
            playerHref = detail.playerHref,
            continueWatchingUrl = null,
            trailer = detail.trailer ?: previous?.trailer,
            firstMinutes = detail.firstMinutes ?: previous?.firstMinutes,
            languages = detail.languages.ifEmpty { previous?.languages.orEmpty() },
            contentWarnings = detail.contentWarnings.ifEmpty { previous?.contentWarnings.orEmpty() },
        )
    }

    private companion object {
        /** Clips, extras, relacionado, reparto… sin contar la fila de capítulos. */
        const val MAX_RELATED_ROWS = 6
    }
}
