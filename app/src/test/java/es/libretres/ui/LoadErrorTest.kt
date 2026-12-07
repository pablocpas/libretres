package es.libretres.ui

import es.libretres.data.HttpStatusException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadErrorTest {
    @Test
    fun `sin red el error es de conexion`() {
        assertEquals(LoadError.Offline, UnknownHostException("dns").toLoadError())
    }

    @Test
    fun `un timeout se distingue de estar sin conexion`() {
        assertEquals(LoadError.Timeout, SocketTimeoutException("tarde").toLoadError())
    }

    @Test
    fun `un error HTTP conserva su codigo`() {
        assertEquals(LoadError.Http(500), HttpStatusException(500).toLoadError())
        assertEquals(LoadError.Http(403), HttpStatusException(403).toLoadError())
    }

    @Test
    fun `cualquier otra cosa es un error desconocido`() {
        assertEquals(LoadError.Unknown, IOException("vaya").toLoadError())
        assertEquals(LoadError.Unknown, IllegalStateException("x").toLoadError())
    }
}
