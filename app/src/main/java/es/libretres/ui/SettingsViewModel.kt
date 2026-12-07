package es.libretres.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import es.libretres.data.AppSettings
import es.libretres.data.RawDocumentCache
import es.libretres.data.SessionRepository
import es.libretres.data.SessionState
import es.libretres.data.Settings
import es.libretres.data.SignInError
import es.libretres.data.SignInResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de la sección de cuenta de Ajustes. */
data class AccountUiState(
    val session: SessionState = SessionState.SignedOut,
    val email: String = "",
    val password: String = "",
    val isSigningIn: Boolean = false,
    val error: SignInError? = null,
) {
    val isSignedIn: Boolean get() = session is SessionState.SignedIn
    val canSubmit: Boolean get() = email.isNotBlank() && password.isNotEmpty() && !isSigningIn
}

class SettingsViewModel(
    private val appSettings: AppSettings,
    private val documentCache: RawDocumentCache,
    private val sessionRepository: SessionRepository,
    private val appContext: Context,
) : ViewModel() {
    val settings: StateFlow<Settings> = appSettings.settings

    private val mutableCacheBytes = MutableStateFlow<Long?>(null)
    val cacheBytes: StateFlow<Long?> = mutableCacheBytes.asStateFlow()

    private val mutableAccount = MutableStateFlow(AccountUiState())
    val account: StateFlow<AccountUiState> = mutableAccount.asStateFlow()

    init {
        refreshCacheSize()
        viewModelScope.launch {
            sessionRepository.state.collect { session -> mutableAccount.update { it.copy(session = session) } }
        }
    }

    fun update(transform: (Settings) -> Settings) = appSettings.update(transform)

    fun setEmail(email: String) {
        mutableAccount.update { it.copy(email = email, error = null) }
    }

    fun setPassword(password: String) {
        mutableAccount.update { it.copy(password = password, error = null) }
    }

    fun signIn() {
        val state = mutableAccount.value
        if (!state.canSubmit) return
        mutableAccount.update { it.copy(isSigningIn = true, error = null) }
        viewModelScope.launch {
            // La contraseña se usa y se olvida: no se guarda ni se registra.
            val result = sessionRepository.signIn(state.email, state.password)
            mutableAccount.update {
                when (result) {
                    is SignInResult.Success -> it.copy(password = "", isSigningIn = false, error = null)
                    is SignInResult.Failure -> it.copy(password = "", isSigningIn = false, error = result.reason)
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            sessionRepository.signOut()
            mutableAccount.update { it.copy(password = "", error = null) }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                documentCache.clear()
                SingletonImageLoader.get(appContext).apply {
                    memoryCache?.clear()
                    diskCache?.clear()
                }
            }
            refreshCacheSize()
        }
    }

    private fun refreshCacheSize() {
        viewModelScope.launch {
            mutableCacheBytes.value = withContext(Dispatchers.IO) {
                documentCache.sizeBytes() + (SingletonImageLoader.get(appContext).diskCache?.size ?: 0L)
            }
        }
    }
}
