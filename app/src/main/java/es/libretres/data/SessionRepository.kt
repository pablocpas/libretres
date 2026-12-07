package es.libretres.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Quién está conectado. */
sealed interface SessionState {
    data object SignedOut : SessionState

    /** Sesión abierta. La cuenta puede faltar si el servidor no respondió al perfil. */
    data class SignedIn(val account: Account?) : SessionState
}

/** Resultado de un intento de acceso, para que la UI diga qué ha pasado. */
sealed interface SignInResult {
    data object Success : SignInResult
    data class Failure(val reason: SignInError) : SignInResult
}

/**
 * La sesión de atresplayer: quién está conectado y qué hacer para entrar o salir.
 *
 * La cookie la guarda [SessionCookieJar], así que todas las peticiones de la app
 * (catálogo, imágenes y reproducción) llevan la sesión sin que nadie más se
 * entere. El contenido que la API marca como `required_registered` deja de
 * bloquearse en cuanto hay sesión.
 */
class SessionRepository(
    private val jar: SessionCookieJar,
    private val accountService: AccountService,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.SignedOut)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    val isSignedIn: Boolean get() = mutableState.value is SessionState.SignedIn

    /**
     * Recupera la sesión guardada al arrancar. Si hay cookie, la sesión está
     * abierta aunque el perfil no llegue (por ejemplo, sin red): lo que importa
     * para reproducir es la cookie, y la cuenta es solo para saludar en Ajustes.
     */
    suspend fun restore() {
        mutableState.value = if (jar.hasSession) {
            SessionState.SignedIn(accountService.me())
        } else {
            SessionState.SignedOut
        }
    }

    suspend fun signIn(username: String, password: String): SignInResult {
        val result = try {
            accountService.signIn(username.trim(), password)
            SignInResult.Success
        } catch (failure: SignInException) {
            SignInResult.Failure(failure.reason)
        }
        if (result is SignInResult.Success) {
            mutableState.value = SessionState.SignedIn(accountService.me())
        }
        return result
    }

    suspend fun signOut() {
        accountService.signOut()
        jar.clear()
        mutableState.update { SessionState.SignedOut }
    }

    /** Borra la sesión local sin avisar al servidor (por ejemplo, al purgar datos). */
    fun clearLocal() {
        jar.clear()
        mutableState.value = SessionState.SignedOut
    }
}
