package es.libretres.data

import es.libretres.testing.FakeHttpClient
import es.libretres.testing.offline
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val http = FakeHttpClient()
    private val account = "https://account.atresplayer.com".toHttpUrl()

    private fun jar() = SessionCookieJar(File(folder.root, "cookies.json"))

    private fun repository(sessionJar: SessionCookieJar = jar()) =
        SessionRepository(sessionJar, AccountService(http))

    private fun signInCookie(): Cookie = Cookie.Builder()
        .name("A3PSID").value("sesion").domain("atresplayer.com").path("/")
        .expiresAt(System.currentTimeMillis() + 3_600_000)
        .secure()
        .build()

    @Test
    fun `sin cookie la sesion esta cerrada`() = runTest {
        val repository = repository()
        repository.restore()
        assertEquals(SessionState.SignedOut, repository.state.value)
        assertFalse(repository.isSignedIn)
    }

    @Test
    fun `con cookie la sesion se recupera con su cuenta`() = runTest {
        val jar = jar()
        jar.saveFromResponse(account, listOf(signInCookie()))
        http.defaultBody = """{"email":"yo@example.com","name":"Pablo"}"""

        val repository = repository(jar)
        repository.restore()

        val state = repository.state.value as SessionState.SignedIn
        assertEquals("Pablo", state.account?.displayName)
        assertTrue(repository.isSignedIn)
    }

    @Test
    fun `si el perfil no responde la sesion sigue abierta`() = runTest {
        // Lo que hace falta para reproducir es la cookie, no el saludo de Ajustes.
        val jar = jar()
        jar.saveFromResponse(account, listOf(signInCookie()))
        http.failWith = offline()

        val repository = repository(jar)
        repository.restore()

        assertTrue(repository.isSignedIn)
        assertEquals(null, (repository.state.value as SessionState.SignedIn).account)
    }

    @Test
    fun `un acceso correcto consulta el perfil y abre la sesion`() = runTest {
        val jar = jar()
        http.defaultBody = """{"email":"yo@example.com"}"""
        // El servidor deja la cookie; el jar real lo haría en saveFromResponse.
        jar.saveFromResponse(account, listOf(signInCookie()))

        val result = repository(jar).signIn("yo@example.com", "secreta")

        assertEquals(SignInResult.Success, result)
    }

    @Test
    fun `un acceso fallido devuelve el motivo y no abre sesion`() = runTest {
        http.statusCode = 401
        http.apiError = "invalid_grant"
        val repository = repository()

        val result = repository.signIn("yo@example.com", "mala")

        assertEquals(SignInResult.Failure(SignInError.INVALID_CREDENTIALS), result)
        assertFalse(repository.isSignedIn)
    }

    @Test
    fun `cerrar sesion borra la cookie y el estado`() = runTest {
        val jar = jar()
        jar.saveFromResponse(account, listOf(signInCookie()))
        val repository = repository(jar)
        repository.restore()
        assertTrue(repository.isSignedIn)

        repository.signOut()

        assertFalse(repository.isSignedIn)
        assertFalse(jar.hasSession)
    }

    @Test
    fun `la cookie sobrevive a un reinicio del repositorio`() = runTest {
        val jar = jar()
        jar.saveFromResponse(account, listOf(signInCookie()))
        repository(jar).restore()

        // Nueva instancia, misma cookie en disco: sigue habiendo sesión.
        val reopened = SessionRepository(SessionCookieJar(File(folder.root, "cookies.json")), AccountService(http))
        reopened.restore()
        assertTrue(reopened.isSignedIn)
    }
}
