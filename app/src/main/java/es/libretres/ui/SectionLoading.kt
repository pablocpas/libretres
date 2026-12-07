package es.libretres.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Ámbito propio para cargar las filas de una pantalla en paralelo.
 *
 * Es **hijo** del ámbito del ViewModel —así se cancela con él— y además se puede
 * cancelar sólo la carga de filas al recargar. `SupervisorJob` hace que el fallo de
 * una fila no se lleve por delante las demás.
 *
 * Existe para no repetir la misma construcción en tres ViewModels ni olvidarse de
 * cancelarla: `SectionsScope` la crea y la apaga sola.
 */
internal fun CoroutineScope.childScope(): CoroutineScope =
    CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))

/** Crea el ámbito de filas y lo cancela cuando se pide otro o se limpia el ViewModel. */
internal class SectionsScope(private val parent: CoroutineScope) {
    private var scope: CoroutineScope? = null

    /** Ámbito vivo para lanzar cargas; `null` si aún no se ha pedido ninguno. */
    val current: CoroutineScope?
        get() = scope

    /** Reemplaza el ámbito anterior, cancelándolo: al recargar no se mezclan cargas. */
    fun restart(): CoroutineScope = parent.childScope().also {
        scope?.cancel()
        scope = it
    }

    /** Al limpiar el ViewModel. El padre también lo cancela, pero explícito se lee. */
    fun cancel() {
        scope?.cancel()
        scope = null
    }
}
