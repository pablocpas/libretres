package es.libretres.data

import es.libretres.domain.AtresplayerHostPolicy
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Sin red: un interceptor de OkHttp responde según la URL pedida. */
class SafeHttpsClientTest {
    private val requests = mutableListOf<Request>()
    private val responses = mutableMapOf<String, (Request) -> Response>()

    private val client = SafeHttpsClient(
        OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    requests += request
                    responses[request.url.toString()]?.invoke(request) ?: reply(request, 404, "")
                },
            )
            .build(),
        hostPolicy = AtresplayerHostPolicy(),
        maxPayloadBytes = 64,
    )

    @Test
    fun `un documento llega con su etag y la peticion se identifica`() {
        responses[HOME] = { reply(it, 200, """{"ok":true}""", "ETag" to "W/\"v1\"") }

        val response = client.fetch(HOME)

        assertEquals("""{"ok":true}""", response.body)
        assertEquals("W/\"v1\"", response.etag)
        assertEquals(SafeHttpsClient.USER_AGENT, requests.single().header("User-Agent"))
        // Como Retrofit en la app oficial: sin `Accept`.
        assertNull(requests.single().header("Accept"))
        assertNull("sin etag no se revalida", requests.single().header("If-None-Match"))
    }

    @Test
    fun `un etag viaja como If-None-Match y un 304 se lee como no modificado`() {
        responses[HOME] = { reply(it, 304, "") }

        val response = client.fetch(HOME, etag = "W/\"v1\"")

        assertTrue(response.notModified)
        assertEquals("W/\"v1\"", response.etag)
        assertEquals("W/\"v1\"", requests.single().header("If-None-Match"))
    }

    @Test
    fun `un 304 sin etag previo es un error, no una respuesta vacia`() {
        responses[HOME] = { reply(it, 304, "") }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull()
        assertTrue(error is HttpStatusException)
        assertEquals(304, (error as HttpStatusException).statusCode)
    }

    @Test
    fun `un error HTTP expone su codigo`() {
        responses[HOME] = { reply(it, 403, """{"error":"required_paid"}""") }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull()
        assertEquals(403, (error as HttpStatusException).statusCode)
    }

    @Test
    fun `el campo error del cuerpo viaja en la excepcion`() {
        // Sin este dato no se puede distinguir "pide cuenta" de "es de pago".
        responses[HOME] = { reply(it, 403, """{"error":"required_registered","error_description":"Required registered uer"}""") }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull() as HttpStatusException
        assertEquals("required_registered", error.apiError)
    }

    @Test
    fun `un cuerpo que no es JSON deja el error sin codigo de la API`() {
        responses[HOME] = { reply(it, 403, "vaya") }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull() as HttpStatusException
        assertEquals(403, error.statusCode)
        assertNull(error.apiError)
    }

    @Test
    fun `una respuesta mayor que el limite se rechaza`() {
        responses[HOME] = { reply(it, 200, "x".repeat(200)) }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("demasiado grande"))
    }

    @Test
    fun `sigue una redireccion dentro de los hosts permitidos`() {
        responses[HOME] = { reply(it, 302, "", "Location" to ROW) }
        responses[ROW] = { reply(it, 200, """{"ok":true}""") }

        val response = client.fetch(HOME)

        assertEquals("""{"ok":true}""", response.body)
        assertEquals(2, requests.size)
    }

    @Test
    fun `una redireccion a un host ajeno se rechaza`() {
        responses[HOME] = { reply(it, 302, "", "Location" to "https://example.com/x") }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    @Test
    fun `una redireccion en bucle se corta`() {
        responses[HOME] = { reply(it, 302, "", "Location" to HOME) }
        val error = runCatching { client.fetch(HOME) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals("no debe reintentar sin fin", 4, requests.size)
    }

    @Test
    fun `un formulario se envia como POST`() {
        responses[LOGIN] = { reply(it, 200, "") }

        client.postForm(LOGIN, mapOf("username" to "yo", "password" to "secreta"))

        val request = requests.single()
        assertEquals("POST", request.method)
        assertEquals("application/x-www-form-urlencoded", request.body?.contentType()?.toString())
        val written = okio.Buffer().also { request.body?.writeTo(it) }.readUtf8()
        assertEquals("username=yo&password=secreta", written)
    }

    @Test
    fun `un error del login expone su motivo`() {
        responses[LOGIN] = { reply(it, 401, """{"error":"invalid_grant"}""") }
        val error = runCatching { client.postForm(LOGIN, emptyMap()) }.exceptionOrNull() as HttpStatusException
        assertEquals(401, error.statusCode)
        assertEquals("invalid_grant", error.apiError)
    }

    @Test
    fun `una redireccion tras el login no se trata como fallo`() {
        responses[LOGIN] = { reply(it, 302, "") }
        client.postForm(LOGIN, emptyMap())
    }

    @Test
    fun `el cliente base aplica la allowlist en cada salto`() {
        val guarded = SafeHttpsClient(
            OkHttpClient.Builder()
                .addNetworkInterceptor(
                    Interceptor { chain ->
                        fail("no debería salir a la red")
                        chain.proceed(chain.request())
                    },
                )
                .build(),
            hostPolicy = AtresplayerHostPolicy(),
        )
        val error = runCatching { guarded.get("https://example.com/x") }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    private fun reply(
        request: Request,
        code: Int,
        body: String,
        vararg headers: Pair<String, String>,
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_2)
        .code(code)
        .message("test")
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()

    private companion object {
        const val HOME = "https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b"
        const val ROW = "https://api.atresplayer.com/client/v1/row/row-1"
        const val LOGIN = "https://account.atresplayer.com/auth/v1/login"
    }
}
