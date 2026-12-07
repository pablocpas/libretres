package es.libretres.ui

import es.libretres.data.Account
import es.libretres.data.SessionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reglas del formulario de acceso: cuándo se puede enviar y qué se considera sesión. */
class AccountUiStateTest {
    @Test
    fun `sin correo o sin contrasena no se puede enviar`() {
        assertFalse(AccountUiState().canSubmit)
        assertFalse(AccountUiState(email = "yo@example.com").canSubmit)
        assertFalse(AccountUiState(password = "secreta").canSubmit)
    }

    @Test
    fun `con los dos campos se puede enviar`() {
        assertTrue(AccountUiState(email = "yo@example.com", password = "secreta").canSubmit)
    }

    @Test
    fun `mientras se envia no se puede enviar otra vez`() {
        val state = AccountUiState(email = "yo@example.com", password = "secreta", isSigningIn = true)
        assertFalse(state.canSubmit)
    }

    @Test
    fun `un correo en blanco no cuenta`() {
        assertFalse(AccountUiState(email = "   ", password = "secreta").canSubmit)
    }

    @Test
    fun `con sesion abierta la ficha deja de avisar`() {
        assertTrue(AccountUiState(session = SessionState.SignedIn(null)).isSignedIn)
        assertTrue(AccountUiState(session = SessionState.SignedIn(Account("yo@example.com", null, null))).isSignedIn)
        assertFalse(AccountUiState(session = SessionState.SignedOut).isSignedIn)
        assertFalse(AccountUiState().isSignedIn)
    }
}
