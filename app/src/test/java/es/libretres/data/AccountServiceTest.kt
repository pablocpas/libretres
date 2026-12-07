package es.libretres.data

import es.libretres.testing.FakeHttpClient
import es.libretres.testing.offline
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountServiceTest {
    private val http = FakeHttpClient()
    private val service = AccountService(http)

    private val loginUrl = "https://account.atresplayer.com/auth/v1/login"

    @Test
    fun `el login manda usuario y contrasena como formulario`() = runTest {
        service.signIn("yo@example.com", "secreta")

        val (url, form) = http.posts.single()
        assertEquals(loginUrl, url)
        assertEquals("yo@example.com", form["username"])
        assertEquals("secreta", form["password"])
    }

    @Test
    fun `credenciales incorrectas se identifican`() = runTest {
        http.statusCode = 401
        http.apiError = "invalid_grant"
        val failure = runCatching { service.signIn("yo@example.com", "mala") }.exceptionOrNull()
        assertEquals(SignInError.INVALID_CREDENTIALS, (failure as SignInException).reason)
    }

    @Test
    fun `una peticion mal formada se distingue de las credenciales`() = runTest {
        http.statusCode = 400
        http.apiError = "invalid_request"
        val failure = runCatching { service.signIn("", "") }.exceptionOrNull()
        assertEquals(SignInError.INVALID_REQUEST, (failure as SignInException).reason)
    }

    @Test
    fun `sin red el fallo es de conexion`() = runTest {
        http.failWith = offline()
        val failure = runCatching { service.signIn("yo@example.com", "secreta") }.exceptionOrNull()
        assertEquals(SignInError.OFFLINE, (failure as SignInException).reason)
    }

    @Test
    fun `el perfil se lee de user v1 me`() = runTest {
        http.defaultBody = """{"id":"1","email":"yo@example.com","name":"Pablo","avatar":{"url":"https://x/a.png"}}"""

        val account = service.me()

        assertEquals("yo@example.com", account?.email)
        assertEquals("Pablo", account?.firstName)
        assertEquals("https://x/a.png", account?.avatarUrl)
        assertEquals("Pablo", account?.displayName)
        assertTrue(http.gets.single().endsWith("/user/v1/me"))
    }

    @Test
    fun `sin sesion el perfil devuelve null`() = runTest {
        http.statusCode = 401
        http.apiError = "unauthorized"
        assertNull(service.me())
    }

    @Test
    fun `sin nombre se saluda por el correo`() = runTest {
        http.defaultBody = """{"email":"yo@example.com"}"""
        assertEquals("yo@example.com", service.me()?.displayName)
    }

    @Test
    fun `cerrar sesion llama al logout`() = runTest {
        service.signOut()
        assertTrue(http.gets.single().endsWith("/auth/v1/logout"))
    }

    @Test
    fun `un fallo del servidor al cerrar sesion no propaga la excepcion`() = runTest {
        http.failWith = offline()
        service.signOut()
    }
}
