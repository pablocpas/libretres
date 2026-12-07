package es.libretres.data

import es.libretres.domain.AtresplayerHostPolicy
import java.io.IOException
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Response

/** Documento de texto con su validador de caché, o `body == null` si el servidor respondió 304. */
data class TextResponse(val body: String?, val etag: String?) {
    val notModified: Boolean get() = body == null
}

/**
 * Respuesta con el código de estado, para distinguir 304 de un 200 con cuerpo.
 *
 * [apiError] es el campo `error` del cuerpo cuando la API lo publica: un mismo
 * 403 significa cosas distintas según sea `required_registered` (gratuito, pide
 * cuenta) o `required_paid` (premium), y confundirlos da un mensaje equivocado.
 */
class HttpStatusException(
    val statusCode: Int,
    val apiError: String? = null,
) : IOException("HTTP $statusCode${apiError?.let { " ($it)" }.orEmpty()}")

/** `{"error":"…"}` del cuerpo de un error de la API. */
internal fun apiErrorFrom(body: String): String? = runCatching {
    val root = Json.parseToJsonElement(body) as? JsonObject
    (root?.get("error") as? JsonPrimitive)?.contentOrNull
}.getOrNull()

interface TextHttpClient {
    /** Si se pasa [etag], se envía `If-None-Match` y un 304 devuelve `body == null`. */
    fun fetch(url: String, etag: String? = null): TextResponse

    fun get(url: String): String = fetch(url).body ?: throw IOException("Respuesta vacía")

    /** `POST` con cuerpo de formulario, como el login de atresplayer. */
    fun postForm(url: String, form: Map<String, String>): TextResponse
}

/**
 * Cliente HTTPS sobre un [OkHttpClient] compartido con Coil: una sola conexión
 * HTTP/2 para todas las peticiones, gzip y revalidación por ETag. La allowlist se
 * comprueba en cada salto de red, redirecciones incluidas.
 */
class SafeHttpsClient(
    okHttpClient: OkHttpClient,
    private val hostPolicy: AtresplayerHostPolicy = AtresplayerHostPolicy(),
    private val maxPayloadBytes: Long = 4L * 1024 * 1024,
) : TextHttpClient {
    // Las redirecciones se siguen a mano y se revalidan contra la allowlist.
    private val client = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override fun postForm(url: String, form: Map<String, String>): TextResponse {
        val target = hostPolicy.sanitize(url) ?: throw IOException("Host no permitido")
        val body = FormBody.Builder()
            .apply { form.forEach { (name, value) -> add(name, value) } }
            .build()
        val request = Request.Builder()
            .url(target)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        return client.newCall(request).readInterruptibly { response ->
            // Un 3xx tras el login no es un fallo: lo que importa es la cookie que
            // el servidor acaba de dejar, y el `CookieJar` ya la ha recogido.
            if (!response.isSuccessful && response.code !in 300..399) {
                val snippet = runCatching {
                    response.body.source().let { source ->
                        if (source.request(MAX_ERROR_BODY_BYTES + 1)) null else source.readUtf8()
                    }
                }.getOrNull()
                throw HttpStatusException(response.code, snippet?.let(::apiErrorFrom))
            }
            val text = response.body.source().let { source ->
                if (source.request(maxPayloadBytes + 1)) throw IOException("Respuesta demasiado grande")
                source.readUtf8()
            }
            TextResponse(body = text, etag = response.header("ETag"))
        }
    }

    override fun fetch(url: String, etag: String?): TextResponse {
        var target = url
        repeat(MAX_REDIRECTS + 1) { hop ->
            hostPolicy.sanitize(target)?.let { target = it }
                ?: throw IOException("Host no permitido")
            val request = Request.Builder()
                .url(target)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .apply { if (etag != null && hop == 0) header("If-None-Match", etag) }
                .build()
            val document = client.newCall(request).readInterruptibly { response ->
                when {
                    response.code == 304 && etag != null -> TextResponse(body = null, etag = etag)
                    response.isRedirect -> {
                        if (hop == MAX_REDIRECTS) throw IOException("Demasiadas redirecciones")
                        val location = response.header("Location") ?: throw IOException("Redirección sin Location")
                        target = hostPolicy.sanitize(request.url.resolve(location)?.toString() ?: location)
                            ?: throw IOException("Redirección a un host no permitido")
                        null
                    }
                    !response.isSuccessful -> {
                        // El cuerpo del error se lee solo si es pequeño: es donde viene
                        // `error` (`required_paid`, `required_registered`, …).
                        val snippet = runCatching {
                            response.body.source().let { source ->
                                if (source.request(MAX_ERROR_BODY_BYTES + 1)) null else source.readUtf8()
                            }
                        }.getOrNull()
                        throw HttpStatusException(response.code, snippet?.let(::apiErrorFrom))
                    }
                    else -> {
                        val source = response.body.source()
                        if (source.request(maxPayloadBytes + 1)) throw IOException("Respuesta demasiado grande")
                        TextResponse(body = source.readUtf8(), etag = response.header("ETag"))
                    }
                }
            }
            if (document != null) return document
        }
        throw IOException("No se pudo completar la petición")
    }

    /**
     * Ejecuta la llamada y [read] consume y cierra toda la respuesta en el hilo de
     * OkHttp. Quien llama espera hasta el final del cuerpo: si interrumpen el hilo
     * (una corrutina cancelada bajo `runInterruptible`) la llamada se cancela y
     * corta también la lectura del cuerpo, en vez de seguir descargando hasta el
     * timeout. La lectura de socket no responde a `Thread.interrupt()`; esperar
     * en un latch sí.
     */
    private fun <T> Call.readInterruptibly(read: (Response) -> T): T {
        val done = CountDownLatch(1)
        var result: Result<T>? = null
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    result = runCatching { response.use(read) }
                    done.countDown()
                }

                override fun onFailure(call: Call, e: IOException) {
                    result = Result.failure(e)
                    done.countDown()
                }
            },
        )
        try {
            done.await()
        } catch (interrupted: InterruptedException) {
            cancel()
            throw interrupted
        }
        return checkNotNull(result).getOrThrow()
    }

    companion object {
        /** La app oficial se identifica así; la API responde igual sin la cabecera. */
        const val USER_AGENT = "atresplayer-native-5.32.2"
        private const val MAX_REDIRECTS = 3
        private const val MAX_ERROR_BODY_BYTES = 4L * 1024

        /**
         * Peticiones simultáneas por host. Los de atresplayer sirven HTTP/2, con decenas
         * de flujos por conexión: el límite de OkHttp (5, pensado para HTTP/1.1) solo
         * hacía esperar turno a las imágenes de una pantalla entera. 32 la cubre sin
         * acercarse al global de OkHttp (64), que comparten catálogo, imágenes y vídeo.
         */
        private const val MAX_REQUESTS_PER_HOST = 32

        /**
         * Cliente base de la app: timeouts y allowlist en cada salto. Lo comparten
         * catálogo e imágenes, y el [cookieJar] es el que hace que la sesión viaje
         * sola en cuanto el usuario inicia sesión.
         */
        fun buildOkHttpClient(
            hostPolicy: AtresplayerHostPolicy,
            cookieJar: CookieJar = CookieJar.NO_COOKIES,
        ): OkHttpClient = OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .cookieJar(cookieJar)
            .addNetworkInterceptor(HostPolicyInterceptor(hostPolicy))
            .build()
    }

    private class HostPolicyInterceptor(private val hostPolicy: AtresplayerHostPolicy) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            try {
                hostPolicy.requireAllowed(URI(chain.request().url.toString()))
            } catch (error: IllegalArgumentException) {
                throw IOException(error.message, error)
            }
            return chain.proceed(chain.request())
        }
    }
}
