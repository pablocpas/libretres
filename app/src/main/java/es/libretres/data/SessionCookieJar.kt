package es.libretres.data

import androidx.core.util.AtomicFile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Guarda las cookies de sesión de atresplayer (`A3PSID`) para que viajen solas en
 * todas las peticiones, y las conserva entre arranques en el almacenamiento
 * privado de la app.
 *
 * Dos reglas de seguridad:
 *  - **Solo https y solo hosts de atresplayer.** Cualquier otra cookie se ignora,
 *    de modo que no se envía nada a terceros ni por un canal en claro.
 *  - **Solo la sesión.** No se guarda la contraseña en ningún momento; lo que se
 *    persiste es la cookie que devuelve el servidor.
 */
class SessionCookieJar(
    private val storage: File,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : CookieJar {
    private val cookies = ConcurrentHashMap<String, Cookie>()

    init {
        load()
    }

    /** Hay alguna cookie de sesión utilizable. */
    val hasSession: Boolean get() = cookies.isNotEmpty()

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        cookies.values.filter { it.matches(url) }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        var changed = false
        cookies.forEach { cookie ->
            if (!cookie.secure || !isAtresplayerHost(cookie.domain)) return@forEach
            val stored = cookie.widenedForApi()
            key(stored).let { this.cookies[it] = stored }
            changed = true
        }
        if (changed) persist()
    }

    /**
     * El login responde desde `account.atresplayer.com`, pero el manifiesto se pide
     * a `api.atresplayer.com`. Si el servidor marcara la cookie como de un solo host
     * (`hostOnly`), no viajaría a la API y la sesión no serviría de nada: la app
     * oficial comparte la sesión entre los dos, así que se ensancha a
     * `.atresplayer.com` **solo** para las cookies de sesión conocidas.
     */
    private fun Cookie.widenedForApi(): Cookie = if (hostOnly && name in SESSION_COOKIE_NAMES) {
        Cookie.Builder()
            .name(name)
            .value(value)
            // OkHttp no admite el punto inicial: `Cookie.domain` ya lo devuelve.
            .domain(ROOT_DOMAIN)
            .path(path)
            .expiresAt(expiresAt)
            .apply { if (secure) secure() }
            .apply { if (httpOnly) httpOnly() }
            .build()
    } else {
        this
    }

    fun clear() {
        cookies.clear()
        storage.delete()
    }

    private fun key(cookie: Cookie): String = "${cookie.name}@${cookie.domain}${cookie.path}"

    private fun isAtresplayerHost(domain: String): Boolean {
        val host = domain.removePrefix(".").lowercase()
        return host == ROOT_DOMAIN || host.endsWith(".$ROOT_DOMAIN")
    }

    private fun persist() {
        val bytes = buildJsonArray {
            cookies.values.forEach { cookie ->
                add(
                    buildJsonObject {
                        put("name", cookie.name)
                        put("value", cookie.value)
                        put("domain", cookie.domain)
                        put("path", cookie.path)
                        put("expiresAt", cookie.expiresAt)
                        put("secure", cookie.secure)
                        put("httpOnly", cookie.httpOnly)
                        put("hostOnly", cookie.hostOnly)
                    },
                )
            }
        }.toString().toByteArray(Charsets.UTF_8)

        storage.parentFile?.mkdirs()
        val atomic = AtomicFile(storage)
        val output = runCatching { atomic.startWrite() }.getOrNull() ?: return
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (_: Exception) {
            atomic.failWrite(output)
        }
    }

    private fun load() {
        runCatching {
            if (!storage.isFile) return
            val raw = AtomicFile(storage).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            json.parseToJsonElement(raw).jsonArray.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                val cookie = obj.toCookie() ?: return@forEach
                // Se descarta lo que ya caducó o ya no es de atresplayer.
                if (cookie.expiresAt <= System.currentTimeMillis()) return@forEach
                if (!isAtresplayerHost(cookie.domain)) return@forEach
                cookies[key(cookie)] = cookie
            }
        }
    }

    private fun JsonObject.toCookie(): Cookie? = runCatching {
        val name = (get("name") as? JsonPrimitive)?.contentOrNull ?: return null
        val value = (get("value") as? JsonPrimitive)?.contentOrNull ?: return null
        val domain = (get("domain") as? JsonPrimitive)?.contentOrNull ?: return null
        val path = (get("path") as? JsonPrimitive)?.contentOrNull ?: "/"
        val expiresAt = (get("expiresAt") as? JsonPrimitive)?.longOrNull ?: 0L
        val secure = (get("secure") as? JsonPrimitive)?.booleanOrNull ?: true
        val httpOnly = (get("httpOnly") as? JsonPrimitive)?.booleanOrNull ?: true
        val hostOnly = (get("hostOnly") as? JsonPrimitive)?.booleanOrNull ?: false
        Cookie.Builder()
            .name(name)
            .value(value)
            // Al reconstruir, el dominio guardado puede llevar el punto inicial
            // (así lo devuelve `Cookie.domain` para una cookie de dominio).
            .apply { if (hostOnly) hostOnlyDomain(domain) else domain(domain.removePrefix(".")) }
            .path(path)
            .expiresAt(expiresAt)
            .apply { if (secure) secure() }
            .apply { if (httpOnly) httpOnly() }
            .build()
    }.getOrNull()

    private companion object {
        const val ROOT_DOMAIN = "atresplayer.com"

        /** Nombres de la cookie de sesión documentados en docs/api-contracts.md. */
        val SESSION_COOKIE_NAMES = setOf("A3PSID", "ATPSESSION")
    }
}
