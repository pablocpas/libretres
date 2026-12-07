package es.libretres.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import es.libretres.domain.BlockReason
import es.libretres.data.FavoriteEntry
import es.libretres.data.WatchEntry
import es.libretres.domain.CatalogItem
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Tab { HOME, LIVE, SEARCH, EXPLORE, MY_LIST }

/** Cualquier pantalla que puede ocupar el host principal. */
sealed interface AppDestination

/** Pantallas apilables sobre la raíz de cada pestaña. */
sealed interface Destination : AppDestination {
    /** Portada de un canal, una categoría o cualquier página con `rows`. */
    data class Portada(val url: String, val title: String) : Destination

    /** Lista completa de una fila ("Ver todo"). */
    data class Module(
        val url: String,
        val title: String,
        val layout: RowLayout = RowLayout.LANDSCAPE,
        val size: RowSize = RowSize.L,
    ) : Destination

    /** Ficha de formato: temporadas y episodios. */
    data class Program(val item: CatalogItem) : Destination

    /** Ficha de un vídeo, clip o grabación; también el directo de un canal. */
    data class Video(val item: CatalogItem) : Destination

    /** Parrilla diaria de programación (guía TV) de un canal. */
    data class Programming(val channelId: String, val title: String) : Destination
}

/** Pantallas globales: no pertenecen ni se guardan en la pila de una pestaña. */
sealed interface GlobalDestination : AppDestination {
    data object Settings : GlobalDestination
}

/** Mensajes efímeros que la UI muestra una vez y descarta. */
sealed interface UiMessage {
    data class Error(val error: LoadError) : UiMessage
    data class Blocked(val reason: BlockReason) : UiMessage
    data class Text(val text: String) : UiMessage

    /** Directo programado: "Empieza hoy · 16:10". */
    data class StartsAt(val schedule: String) : UiMessage
    data object LinkNotFound : UiMessage

    /** Se quitó un item de "Seguir viendo" o de "Mi lista"; el aviso ofrece deshacerlo. */
    data class RemovedFromHistory(val entry: WatchEntry) : UiMessage
    data class RemovedFromMyList(val entry: FavoriteEntry) : UiMessage

    /** Un enlace recibido se está resolviendo (necesita red): dura hasta que acaba. */
    data object OpeningLink : UiMessage
}

/**
 * Clave estable de una entrada de navegación: la raíz de la pestaña o su posición
 * en la pila. Un mismo destino puede repetirse en la pila (programa -> vídeo ->
 * programa), así que la clave es la posición y no el destino. [generation] cambia
 * cuando un enlace sustituye las pilas: la ficha nueva no hereda el scroll ni la
 * pestaña de la que ocupaba antes la misma posición.
 */
fun entryKey(tab: Tab, index: Int, generation: Int = 0): String = when {
    index < 0 -> "$tab/root"
    generation == 0 -> "$tab/$index"
    else -> "$tab/$index@$generation"
}

fun globalEntryKey(destination: GlobalDestination): String = when (destination) {
    GlobalDestination.Settings -> "global/settings"
}

data class NavigationState(
    val tab: Tab = Tab.HOME,
    val stacks: Map<Tab, List<Destination>> = Tab.entries.associateWith { emptyList() },
    /**
     * Pantalla global de toda la app (Ajustes). No pertenece a ninguna pestaña: se
     * pinta encima, se cierra con Atrás y desaparece al elegir cualquier pestaña.
     */
    val global: GlobalDestination? = null,
    /** Cuántas veces un enlace externo ha sustituido las pilas (ver [entryKey]). */
    val generation: Int = 0,
    /** Peticiones a la raíz al volver a pulsar su sección activa (subir o enfocar la búsqueda). */
    val rootRequests: Map<Tab, Int> = Tab.entries.associateWith { 0 },
    val message: UiMessage? = null,
) {
    val stack: List<Destination> get() = stacks.getValue(tab)
    val current: AppDestination? get() = global ?: stack.lastOrNull()

    /**
     * Atrás siempre tiene algo que hacer salvo en la raíz de Inicio: cierra la
     * pantalla global, desapila, y desde otra pestaña vuelve a Inicio en vez de
     * salir de la app (lo que recomienda la guía de navegación de Android).
     */
    val canGoBack: Boolean get() = global != null || stack.isNotEmpty() || tab != Tab.HOME

    /** Clave de la pantalla visible. */
    val currentKey: String get() = global?.let(::globalEntryKey) ?: entryKey(tab, stack.lastIndex, generation)

    /** Claves de todas las entradas vivas, en cualquier pestaña. */
    val liveKeys: Set<String>
        get() = stacks
            .flatMapTo(mutableSetOf()) { (tab, stack) -> (-1 until stack.size).map { entryKey(tab, it, generation) } }
            .apply { global?.let { add(globalEntryKey(it)) } }
}

/**
 * Navegación con una pila por pestaña y destinos globales. Conserva las mismas
 * invariantes que Navigation: inicio fijo, pilas independientes, back predecible,
 * deep links con pila sintética y restauración de rutas tras muerte de proceso.
 *
 * Cada entrada tiene su propio [ViewModelStore], que se libera al salir de la
 * pila: así los ViewModels de las fichas no se acumulan durante toda la sesión.
 */
class NavigationViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {
    private val mutableState = MutableStateFlow(savedStateHandle.restoreNavigationState())
    val state: StateFlow<NavigationState> = mutableState.asStateFlow()

    private val stores = mutableMapOf<String, EntryStoreOwner>()

    /** Dueño de los ViewModels de la entrada [key]; se crea la primera vez que se pide y es estable después. */
    fun storeOwner(key: String): ViewModelStoreOwner = stores.getOrPut(key, ::EntryStoreOwner)

    private class EntryStoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private fun navigate(state: NavigationState) {
        mutableState.value = state
        savedStateHandle.saveNavigationState(state)
    }

    fun selectTab(tab: Tab) {
        val current = mutableState.value
        // Un destino global se cierra al elegir cualquier pestaña. Si se elige
        // la que había debajo, se recupera exactamente su posición y su pila.
        if (current.global != null) {
            navigate(current.copy(tab = tab, global = null))
            release(globalEntryKey(current.global))
            return
        }
        if (current.tab != tab) {
            navigate(current.copy(tab = tab))
            return
        }
        // Repetir la sección activa vuelve a su raíz y le pide su acción: subir
        // al principio o, en Buscar, enfocar el campo.
        navigate(current.copy(
            stacks = current.stacks + (tab to emptyList()),
            rootRequests = current.rootRequests + (tab to current.rootRequests.getValue(tab) + 1),
        ))
        current.stack.indices.forEach { release(entryKey(tab, it, current.generation)) }
    }

    fun push(destination: Destination) {
        val current = mutableState.value
        navigate(
            current.copy(
                stacks = current.stacks + (current.tab to current.stack + destination),
                global = null,
            ),
        )
        current.global?.let { release(globalEntryKey(it)) }
    }

    fun openGlobal(destination: GlobalDestination) {
        val current = mutableState.value
        if (current.global == destination) return
        navigate(current.copy(global = destination))
        current.global?.let { release(globalEntryKey(it)) }
    }

    /**
     * Un enlace externo crea una pila sintética alcanzable de forma normal:
     * Inicio -> destino. No hereda la pestaña ni la pila que estuvieran visibles.
     */
    fun openDeepLink(destination: Destination) {
        val current = mutableState.value
        val emptyStacks = Tab.entries.associateWith { emptyList<Destination>() }
        navigate(
            current.copy(
                tab = Tab.HOME,
                stacks = emptyStacks + (Tab.HOME to listOf(destination)),
                global = null,
                generation = current.generation + 1,
            ),
        )
        current.global?.let { release(globalEntryKey(it)) }
        current.stacks.forEach { (tab, stack) ->
            stack.indices.forEach { release(entryKey(tab, it, current.generation)) }
        }
    }

    fun pop() {
        val current = mutableState.value
        if (current.global != null) {
            navigate(current.copy(global = null))
            release(globalEntryKey(current.global))
            return
        }
        if (current.stack.isEmpty()) return
        navigate(current.copy(stacks = current.stacks + (current.tab to current.stack.dropLast(1))))
        release(current.currentKey)
    }

    /** Atrás: cierra lo global, luego desapila y, desde otra pestaña, vuelve a Inicio. */
    fun back(): Boolean {
        val current = mutableState.value
        return when {
            current.global != null -> { pop(); true }
            current.stack.isNotEmpty() -> { pop(); true }
            current.tab != Tab.HOME -> { selectTab(Tab.HOME); true }
            else -> false
        }
    }

    fun show(message: UiMessage) {
        mutableState.value = mutableState.value.copy(message = message)
    }

    /** Quita el mensaje visible; con [only], solo si sigue siendo ese (otro más nuevo se respeta). */
    fun dismissMessage(only: UiMessage? = null) {
        val current = mutableState.value
        if (only == null || current.message == only) mutableState.value = current.copy(message = null)
    }

    private fun release(key: String) {
        stores.remove(key)?.viewModelStore?.clear()
    }

    override fun onCleared() {
        stores.values.forEach { it.viewModelStore.clear() }
        stores.clear()
    }
}
