package es.libretres.data

import java.io.File
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * La sesión vive en una cookie. Aquí se comprueba que se guarda, que se recupera
 * y, sobre todo, que **no** se manda a hosts ajenos ni por un canal en claro.
 */
class SessionCookieJarTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val api = "https://api.atresplayer.com".toHttpUrl()
    private val account = "https://account.atresplayer.com".toHttpUrl()

    private fun jar(file: String = "cookies.json") = SessionCookieJar(File(folder.root, file))

    private fun sessionCookie(
        value: String = "sesion-123",
        domain: String = "atresplayer.com",
        secure: Boolean = true,
    ): Cookie = Cookie.Builder()
        .name("A3PSID")
        .value(value)
        .domain(domain)
        .path("/")
        .expiresAt(System.currentTimeMillis() + 3_600_000)
        .apply { if (secure) secure() }
        .build()

    @Test
    fun `guarda la cookie de sesion y la ofrece a los hosts de atresplayer`() {
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie()))

        assertTrue(jar.hasSession)
        assertEquals(listOf("A3PSID"), jar.loadForRequest(api).map { it.name })
        assertEquals(listOf("A3PSID"), jar.loadForRequest(account).map { it.name })
    }

    @Test
    fun `no manda la sesion a hosts ajenos`() {
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie()))
        val ajeno = "https://example.com".toHttpUrl()
        assertTrue(jar.loadForRequest(ajeno).isEmpty())
    }

    @Test
    fun `descarta cookies de otros dominios aunque vengan en la respuesta`() {
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie(domain = "example.com")))
        assertFalse(jar.hasSession)
    }

    @Test
    fun `descarta cookies sin https`() {
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie(secure = false)))
        assertFalse(jar.hasSession)
    }

    @Test
    fun `la sesion sobrevive al reinicio de la app`() {
        jar("cookies.json").saveFromResponse(account, listOf(sessionCookie(value = "otra")))

        val restored = jar("cookies.json")
        assertTrue(restored.hasSession)
        assertEquals("otra", restored.loadForRequest(api).single().value)
    }

    @Test
    fun `una cookie de dominio se guarda y se recupera igual`() {
        // OkHttp no acepta el punto inicial en `domain()` al reconstruir la cookie:
        // sin quitarlo, la sesión no se recuperaba nunca y parecía caducada.
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie(value = "dominio")))

        val restored = jar()
        assertTrue(restored.hasSession)
        assertEquals("dominio", restored.loadForRequest(api).single().value)
        assertEquals("dominio", restored.loadForRequest(account).single().value)
    }

    @Test
    fun `descartar la sesion la borra de memoria y del disco`() {
        val file = File(folder.root, "cookies.json")
        val jar = SessionCookieJar(file)
        jar.saveFromResponse(account, listOf(sessionCookie()))
        assertTrue(file.isFile)

        jar.clear()

        assertFalse(jar.hasSession)
        assertFalse("el fichero no debe quedar", file.isFile)
        assertFalse(SessionCookieJar(file).hasSession)
    }

    @Test
    fun `las cookies caducadas no se recuperan`() {
        val file = File(folder.root, "cookies.json")
        val caducada = Cookie.Builder()
            .name("A3PSID").value("vieja").domain("atresplayer.com").path("/")
            .expiresAt(System.currentTimeMillis() - 1_000)
            .secure()
            .build()
        SessionCookieJar(file).saveFromResponse(account, listOf(caducada))

        assertFalse(SessionCookieJar(file).hasSession)
    }

    @Test
    fun `un fichero corrupto no impide arrancar`() {
        val file = File(folder.root, "cookies.json")
        file.writeText("{no es json")
        assertFalse(SessionCookieJar(file).hasSession)
    }

    @Test
    fun `una cookie de sesion de un solo host se ensancha para que llegue a la API`() {
        // El login responde desde account.atresplayer.com pero el manifiesto se pide
        // a api.atresplayer.com: sin ensanchar la cookie, la sesión no serviría.
        val jar = jar()
        val hostOnly = Cookie.Builder()
            .name("A3PSID").value("sesion")
            .hostOnlyDomain("account.atresplayer.com")
            .path("/")
            .expiresAt(System.currentTimeMillis() + 3_600_000)
            .secure()
            .build()

        jar.saveFromResponse(account, listOf(hostOnly))

        assertEquals(listOf("A3PSID"), jar.loadForRequest(api).map { it.name })
        assertEquals(listOf("A3PSID"), jar.loadForRequest(account).map { it.name })
    }

    @Test
    fun `otras cookies de un solo host no se tocan`() {
        val jar = jar()
        val hostOnly = Cookie.Builder()
            .name("otra").value("x")
            .hostOnlyDomain("account.atresplayer.com")
            .path("/")
            .expiresAt(System.currentTimeMillis() + 3_600_000)
            .secure()
            .build()

        jar.saveFromResponse(account, listOf(hostOnly))

        assertTrue("no debe llegar a la API", jar.loadForRequest(api).isEmpty())
        assertEquals(listOf("otra"), jar.loadForRequest(account).map { it.name })
    }

    @Test
    fun `la segunda cookie del mismo nombre sustituye a la primera`() {
        val jar = jar()
        jar.saveFromResponse(account, listOf(sessionCookie(value = "uno")))
        jar.saveFromResponse(api, listOf(sessionCookie(value = "dos")))

        assertEquals("dos", jar.loadForRequest(api).single().value)
    }
}
