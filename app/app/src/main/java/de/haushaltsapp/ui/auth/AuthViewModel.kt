package de.haushaltsapp.ui.auth

import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AuthUiState(
  val email: String = "",
  val password: String = "",
  val registerMode: Boolean = false,
)

class AuthViewModel(private val repository: HouseholdRepository) : BaseViewModel() {
  private val _state = MutableStateFlow(AuthUiState())
  val state: StateFlow<AuthUiState> = _state.asStateFlow()

  val isDemo: Boolean get() = repository.isDemo

  fun onEmailChange(value: String) = _state.update { it.copy(email = value) }
  fun onPasswordChange(value: String) = _state.update { it.copy(password = value) }
  fun toggleMode() = _state.update { it.copy(registerMode = !it.registerMode) }

  fun submit() {
    val s = _state.value
    if (!s.email.contains('@')) {
      showMessage(UiText.res(R.string.auth_error_email))
      return
    }
    if (s.password.length < 6) {
      showMessage(UiText.res(R.string.auth_error_password))
      return
    }
    launchCatching {
      if (s.registerMode) {
        val hasSession = repository.signUp(s.email, s.password)
        if (!hasSession) showMessage(UiText.res(R.string.auth_confirm_email))
      } else {
        repository.signIn(s.email, s.password)
      }
    }
  }

  /** Nur Demo-Modus: als eine der Demo-Personen anmelden. */
  fun demoLogin(email: String) {
    _state.update { it.copy(email = email, password = "demo123", registerMode = false) }
    launchCatching { repository.signIn(email, "demo123") }
  }
}
