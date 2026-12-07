package es.libretres.testing

import es.libretres.data.HttpStatusException
import es.libretres.data.TextHttpClient
import es.libretres.data.TextResponse
import java.io.IOException

/** Cliente HTTP de mentira: responde lo que se le diga y apunta lo que recibe. */
class FakeHttpClient : TextHttpClient {
    /** Respuesta por URL; si no hay, se usa [defaultBody]. */
    var responses: Map<String, String> = emptyMap()
    var defaultBody: String = "{}"
    var failWith: Exception? = null
    var statusCode: Int? = null
    var apiError: String? = null

    /** Peticiones recibidas, en orden. */
    val gets = mutableListOf<String>()
    val posts = mutableListOf<Pair<String, Map<String, String>>>()

    override fun fetch(url: String, etag: String?): TextResponse {
        gets += url
        failWith?.let { throw it }
        statusCode?.let { throw HttpStatusException(it, apiError) }
        return TextResponse(body = responses[url] ?: defaultBody, etag = null)
    }

    override fun postForm(url: String, form: Map<String, String>): TextResponse {
        posts += url to form
        failWith?.let { throw it }
        statusCode?.let { throw HttpStatusException(it, apiError) }
        return TextResponse(body = responses[url] ?: defaultBody, etag = null)
    }
}

/** Falla como si no hubiera red. */
fun offline(): IOException = IOException("sin red")
