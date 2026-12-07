package es.libretres.ui

import es.libretres.R
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import es.libretres.AppContainer
import es.libretres.domain.BlockReason
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.PlaybackDecision
import es.libretres.playback.PlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Lo que la UI puede hacer con el catálogo, común a móvil y TV: abrir fichas,
 * reproducir (o explicar por qué no se puede) y mostrar mensajes.
 *
 * La reproducción necesita red —la URL del manifiesto se pide al servidor en
 * cada intento y caduca—, así que se resuelve en [scope] y mientras tanto el
 * item en curso queda en [resolving] para que la UI muestre que está en ello.
 */
class CatalogActions(
    private val container: AppContainer,
    private val navigation: NavigationViewModel,
    context: Context,
    private val scope: CoroutineScope,
) {
    /**
     * El contexto de la aplicación, no el de la Activity: estas acciones lanzan
     * corrutinas y no deben quedarse con una pantalla que puede desaparecer.
     */
    private val context: Context = context.applicationContext
    private val mutableResolving = MutableStateFlow<String?>(null)

    /** Id del item cuya reproducción se está resolviendo, o `null`. */
    val resolving: StateFlow<String?> = mutableResolving.asStateFlow()

    /**
     * @param restart ignora la posición guardada y empieza de cero.
     * @param startOver solo en directos: desde el principio del programa en curso.
     */
    fun play(item: CatalogItem, restart: Boolean = false, startOver: Boolean = false) {
        if (mutableResolving.value != null) return
        scope.launch {
            mutableResolving.value = item.id
            try {
                when (val decision = container.playbackRepository.resolve(item, startOver)) {
                    is PlaybackDecision.Ready -> {
                        decision.historyKey?.let { container.watchHistory.register(item) }
                        context.startActivity(
                            PlayerActivity.intent(context, decision, item, restart || startOver)
                                // Sin Activity por delante, el reproductor necesita su
                                // propia tarea.
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    is PlaybackDecision.Blocked -> showBlock(decision.reason, item)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                navigation.show(UiMessage.Blocked(BlockReason.NO_SOURCE))
            } finally {
                mutableResolving.value = null
            }
        }
    }

    val playItem: (CatalogItem) -> Unit = { play(it) }

    /** Desde el principio, sin la posición guardada (menú de "Seguir viendo"). */
    val restartItem: (CatalogItem) -> Unit = { play(it, restart = true) }

    /** Quita un item de "Seguir viendo" (la portada lo refleja al momento) y ofrece deshacerlo. */
    val removeFromHistory: (CatalogItem) -> Unit = { item ->
        container.watchHistory.remove(item.key)?.let { navigation.show(UiMessage.RemovedFromHistory(it)) }
    }

    fun undoRemoveFromHistory(message: UiMessage.RemovedFromHistory) = container.watchHistory.restore(message.entry)

    /** Quita un título de "Mi lista" y ofrece deshacerlo. */
    val removeFromMyList: (CatalogItem) -> Unit = { item ->
        container.favorites.remove(item.key)?.let { navigation.show(UiMessage.RemovedFromMyList(it)) }
    }

    fun undoRemoveFromMyList(message: UiMessage.RemovedFromMyList) = container.favorites.restore(message.entry)

    /** Programas y vídeos abren su ficha; directos se reproducen al momento. */
    val openItem: (CatalogItem) -> Unit = { item -> open(item) }

    fun open(item: CatalogItem) {
        // Casilla de calendario cerrada: se dice cuándo se abre en vez de llevar a
        // la colección genérica a la que apunta.
        if (item.locked) {
            navigation.show(
                UiMessage.Text(
                    item.calendarDay?.let { context.getString(R.string.calendar_locked, it) }
                        ?: context.getString(R.string.calendar_locked_generic),
                ),
            )
            return
        }
        when (item.kind) {
            ContentKind.LIVE -> play(item)
            ContentKind.CHANNEL -> openLive(item.id, item.title)
            else -> destinationFor(item)?.let(navigation::push)
                ?: navigation.show(UiMessage.Blocked(BlockReason.NO_SOURCE))
        }
    }

    private fun destinationFor(item: CatalogItem): Destination? = when (item.kind) {
        ContentKind.FORMAT, ContentKind.SEASON -> Destination.Program(item)
        ContentKind.EPISODE, ContentKind.VIDEO, ContentKind.RECORDING -> Destination.Video(item)
        ContentKind.CATEGORY, ContentKind.GENRE, ContentKind.FACE, ContentKind.NEWS, ContentKind.PROMOTION,
        // Cualquier recurso que la API publique se abre como página: la app no
        // descarta nada que tenga dónde llevar, aunque no reconozca su tipo.
        ContentKind.UNKNOWN -> item.pageHref?.let { Destination.Portada(it, item.title) }
        ContentKind.LIVE, ContentKind.CHANNEL -> null
    }

    val openRow: (url: String, title: String, layout: es.libretres.domain.RowLayout, size: es.libretres.domain.RowSize) -> Unit =
        { url, title, layout, size -> navigation.push(Destination.Module(url, title, layout, size)) }

    /**
     * Tocar un canal reproduce su directo y ya está: volver atrás devuelve a donde
     * estabas. La página `page/live/{canal}` de la API es un mosaico con todos los
     * canales, y abrirla como pantalla intermedia confundía más que ayudaba.
     */
    val openLive: (channelId: String, title: String) -> Unit = { id, title ->
        play(CatalogItem(id = id, title = title, kind = ContentKind.LIVE))
    }

    /**
     * Una entrada de Explorar. Un canal abre su portada (destacados, «En directo»,
     * últimos capítulos…), como en el Buscador de la app oficial; sin página, su directo.
     */
    val openExploreEntry: (es.libretres.domain.ExploreEntry) -> Unit = { entry ->
        if (entry.kind == ContentKind.CHANNEL) {
            if (entry.contentUrl.isNotBlank()) {
                navigation.push(Destination.Portada(entry.contentUrl, entry.title))
            } else {
                openLive(entry.id, entry.title)
            }
        } else {
            open(entry.toItem())
        }
    }

    val openProgramming: (channelId: String, title: String) -> Unit = { id, title ->
        navigation.push(Destination.Programming(id, title))
    }

    val openSettings: () -> Unit = { navigation.openGlobal(GlobalDestination.Settings) }

    val showMessage: (String) -> Unit = { navigation.show(UiMessage.Text(it)) }

    /**
     * Enlace recibido (VIEW o Compartir), ya resuelto por red: los directos se
     * reproducen al momento y el resto construye una pila sintética `Inicio -> destino`.
     */
    suspend fun openIncomingLink(url: String) {
        // Resolver el enlace necesita red: se avisa en vez de no hacer nada.
        navigation.show(UiMessage.OpeningLink)
        val item = try {
            container.deepLinkResolver.resolve(url)
        } catch (cancelled: CancellationException) {
            navigation.dismissMessage(UiMessage.OpeningLink)
            throw cancelled
        } catch (error: Exception) {
            // Sin red el enlace no es "inexistente": se dice qué pasó.
            navigation.show(UiMessage.Error(error.toLoadError()))
            return
        }
        if (item == null) {
            navigation.show(UiMessage.LinkNotFound)
            return
        }
        navigation.dismissMessage(UiMessage.OpeningLink)
        when (item.kind) {
            ContentKind.LIVE -> play(item)
            ContentKind.CHANNEL -> openLive(item.id, item.title)
            else -> destinationFor(item)?.let(navigation::openDeepLink)
                ?: navigation.show(UiMessage.LinkNotFound)
        }
    }

    private fun showBlock(reason: BlockReason, item: CatalogItem) {
        val schedule = item.live?.scheduleLabel(context, System.currentTimeMillis())
        if (reason == BlockReason.NOT_STARTED_YET && schedule != null) {
            navigation.show(UiMessage.StartsAt(schedule))
        } else {
            navigation.show(UiMessage.Blocked(reason))
        }
    }

}

@Composable
fun rememberCatalogActions(container: AppContainer, navigation: NavigationViewModel): CatalogActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(container, navigation, context, scope) { CatalogActions(container, navigation, context, scope) }
}
