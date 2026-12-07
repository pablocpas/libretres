package es.libretres.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Datos de la cuenta que devuelve `user/v1/me`. */
data class Account(
    val email: String?,
    val firstName: String?,
    val avatarUrl: String?,
) {
    /** Lo que se enseña en Ajustes: el nombre si lo hay, si no el correo. */
    val displayName: String? get() = firstName?.takeIf { it.isNotBlank() } ?: email
}

/** Por qué no se pudo iniciar sesión. */
enum class SignInError {
    /** Usuario o contraseña incorrectos. */
    INVALID_CREDENTIALS,

    /** Faltan datos o el servidor rechazó la petición. */
    INVALID_REQUEST,

    /** Sin conexión. */
    OFFLINE,

    UNKNOWN,
}

/**
 * Autenticación contra `account.atresplayer.com`. La sesión no viaja en la
 * respuesta: el servidor la deja en una cookie (`A3PSID`) que recoge el
 * `CookieJar` del cliente, y desde ahí la llevan todas las peticiones.
 *
 * La contraseña se usa para el `POST` y se olvida; no se guarda ni se registra.
 */
class AccountService(
    private val httpClient: TextHttpClient,
    private val baseUrl: String = ACCOUNT_URL,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    /** Lanza [SignInException] con el motivo si las credenciales no valen. */
    suspend fun signIn(username: String, password: String) {
        val response = try {
            runInterruptible(Dispatchers.IO) {
                httpClient.postForm(
                    "$baseUrl/auth/v1/login",
                    mapOf("username" to username, "password" to password),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (status: HttpStatusException) {
            throw SignInException(status.toSignInError())
        } catch (_: IOException) {
            throw SignInException(SignInError.OFFLINE)
        }
    }

    /** Cierra la sesión en el servidor; el `CookieJar` se vacía aparte. */
    suspend fun signOut() {
        try {
            runInterruptible(Dispatchers.IO) { httpClient.get("$baseUrl/auth/v1/logout") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Aunque el servidor no conteste, la sesión local se cierra igual.
        }
    }

    /** Perfil del usuario con la sesión actual, o `null` si no hay sesión válida. */
    suspend fun me(): Account? {
        val raw = try {
            runInterruptible(Dispatchers.IO) { httpClient.get("$baseUrl/user/v1/me") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        return runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()?.toAccount()
    }

    private fun JsonObject.toAccount(): Account = Account(
        email = str("email"),
        firstName = str("name") ?: str("firstName"),
        avatarUrl = obj("avatar")?.str("url") ?: str("avatar"),
    )

    private fun JsonObject.str(key: String): String? =
        (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject

    private fun HttpStatusException.toSignInError(): SignInError = when {
        apiError == "invalid_grant" || apiError == "invalid_credentials" -> SignInError.INVALID_CREDENTIALS
        apiError == "invalid_request" -> SignInError.INVALID_REQUEST
        statusCode == 401 || statusCode == 400 -> SignInError.INVALID_CREDENTIALS
        else -> SignInError.UNKNOWN
    }

    private companion object {
        const val ACCOUNT_URL = "https://account.atresplayer.com"
    }
}

/** Fallo al iniciar sesión, con su motivo. */
class SignInException(val reason: SignInError) : IOException("No se pudo iniciar sesión ($reason)")
