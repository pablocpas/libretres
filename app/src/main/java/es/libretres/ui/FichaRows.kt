package es.libretres.ui

import es.libretres.data.CatalogRepository
import es.libretres.domain.Channel
import es.libretres.domain.HomeRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Las filas secundarias de una ficha (clips, extras, relacionado, reparto), comunes a
 * la ficha de un programa y a la de un vídeo. Viven dentro del estado [S] de la
 * pantalla: [get] y [set] dicen dónde.
 *
 * Cada fila se carga por su cuenta, como mucho [maxParallel] a la vez; la que vuelve
 * vacía se quita (pasa con las de noticias, que no tienen página dentro de la app)
 * y la que falla se queda con su error y su reintento.
 */
internal class FichaRows<S>(
    private val repository: CatalogRepository,
    private val state: MutableStateFlow<S>,
    private val get: (S) -> List<HomeSection>,
    private val set: S.(List<HomeSection>) -> S,
    maxParallel: Int = 3,
) {
    private val loads = Semaphore(maxParallel)

    /** Sustituye las filas por [rows], todas cargando, y las pide en [scope]. */
    fun show(scope: CoroutineScope, rows: List<HomeRow>) {
        state.update { it.set(rows.map { row -> HomeSection(row, SectionState.Loading) }) }
        rows.forEach { row -> scope.launch { load(row) } }
    }

    /** Vuelve a pedir una fila que falló, salvo que ya esté cargando. */
    fun retry(scope: CoroutineScope?, row: HomeRow) {
        if (scope == null) return
        if (get(state.value).any { it.row.id == row.id && it.state is SectionState.Loading }) return
        update(row.id, SectionState.Loading)
        scope.launch { load(row) }
    }

    private suspend fun load(row: HomeRow) {
        var title: String? = null
        val loaded = loads.withPermit {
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
        if (loaded is SectionState.Loaded && loaded.items.isEmpty()) {
            state.update { it.set(get(it).filterNot { section -> section.row.id == row.id }) }
        } else {
            update(row.id, loaded, title)
        }
    }

    private fun update(rowId: Int, sectionState: SectionState, title: String? = null) {
        state.update {
            it.set(
                get(it).map { section ->
                    if (section.row.id != rowId) section
                    else section.copy(state = sectionState, title = title?.ifBlank { null } ?: section.title)
                },
            )
        }
    }
}

/**
 * Las [max] primeras filas sin contar el reparto, que no se pierde por el límite: es
 * lo que enseña Detalles, y quedaba fuera cuando la ficha publicaba muchas filas. Se
 * conserva el orden de la ficha.
 */
internal fun List<HomeRow>.keepingCast(max: Int): List<HomeRow> {
    val kept = filterNot { it.isCast }.take(max)
    return filter { it in kept || it.isCast }
}

/**
 * El canal de la cadena, que la ficha publica solo por id. Sin canal la ficha sigue
 * siendo útil, así que un fallo no se avisa.
 */
internal fun CoroutineScope.loadChannel(repository: CatalogRepository, channelId: String, onLoaded: (Channel) -> Unit) {
    launch {
        try {
            repository.loadChannels().value[channelId]?.let(onLoaded)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }
}
