package es.libretres.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Qué versión de la app oficial se presenta según lo que publica `checkVersion`. */
class OfficialVersionCheckTest {
    private fun choose(min: String?, actual: String?) =
        OfficialVersionCheck.chooseVersion(compiled = "5.33.1", minimum = min, actual = actual)

    @Test
    fun `mientras la compilada siga admitida, se presenta esa`() {
        // Sale la 5.34.0 sin ser obligatoria: mucha gente sigue en la anterior.
        assertEquals("5.33.1", choose(min = "5.33.1", actual = "5.34.0"))
        assertEquals("5.33.1", choose(min = "5.20.0", actual = "5.34.0"))
    }

    @Test
    fun `por debajo de la minima, se presenta la vigente`() {
        assertEquals("5.35.2", choose(min = "5.34.0", actual = "5.35.2"))
        // Sin vigente válida, la mínima.
        assertEquals("5.34.0", choose(min = "5.34.0", actual = null))
        assertEquals("5.34.0", choose(min = "5.34.0", actual = "5.30.0"))
    }

    @Test
    fun `nada que no sea una version acaba en una cabecera`() {
        assertEquals("5.33.1", choose(min = "6.0.0\r\nX-Evil: 1", actual = "6.0.0"))
        assertEquals("5.34.0", choose(min = "5.34.0", actual = "5.35.0 beta"))
        assertEquals("5.33.1", choose(min = null, actual = "9.9.9"))
    }

    @Test
    fun `la version presentada nunca baja de la compilada`() {
        OfficialClient.adopt("5.10.0")
        OfficialClient.adopt("basura")
        OfficialClient.adopt(null)
        assertEquals(OfficialClient.VERSION, OfficialClient.version)
        assertTrue(OfficialClient.compareVersions("5.33.10", "5.33.9") > 0)
        assertEquals(0, OfficialClient.compareVersions("5.33", "5.33.0"))
    }
}
