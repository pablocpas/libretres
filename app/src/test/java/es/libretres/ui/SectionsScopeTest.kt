package es.libretres.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El ámbito de filas: hijo del del ViewModel, cancelable al recargar y al limpiar.
 *
 * Antes cada ViewModel construía el suyo a mano (tres veces) y ninguno lo apagaba al
 * limpiarse: se fiaba de la propagación del padre.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SectionsScopeTest {
    @Test
    fun `al reiniciar se cancela el anterior y se sigue con el nuevo`() = runTest {
        // `backgroundScope`: el ámbito de filas vive aparte del test y no se espera.
        val scope = SectionsScope(backgroundScope)
        val primero = scope.restart()
        var seguiaVivo = false
        val job: Job = primero.launch { kotlinx.coroutines.delay(1_000); seguiaVivo = true }

        val segundo = scope.restart()
        advanceUntilIdle()

        assertTrue("el anterior tiene que quedar cancelado", job.isCancelled)
        assertFalse("y su trabajo no debe completarse", seguiaVivo)
        assertEquals(segundo, scope.current)
        scope.cancel()
    }

    @Test
    fun `al cancelar se apaga y se olvida`() = runTest {
        // `backgroundScope`: el ámbito de filas vive aparte del test y no se espera.
        val scope = SectionsScope(backgroundScope)
        val vivo = scope.restart()
        assertTrue("el ámbito es hijo del padre", vivo.coroutineContext[Job]?.parent != null)

        scope.cancel()
        assertNull("al cancelar se olvida el ámbito", scope.current)
        assertTrue("y cancela lo que hubiera dentro", vivo.coroutineContext[Job]?.isCancelled == true)
    }
}
