package de.haushaltsapp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Gemeinsame Basis: Meldungen (Snackbar) und Fehlerbehandlung für Coroutines im viewModelScope. */
abstract class BaseViewModel : ViewModel() {
  private val _message = MutableStateFlow<UiText?>(null)

  /** Einmalige Meldung für die Snackbar; der Screen ruft danach [messageShown] auf. */
  val message: StateFlow<UiText?> = _message.asStateFlow()

  private val _busy = MutableStateFlow(false)
  val busy: StateFlow<Boolean> = _busy.asStateFlow()

  fun messageShown() {
    _message.value = null
  }

  protected fun showMessage(text: UiText) {
    _message.value = text
  }

  /** Startet [block]; Fehler landen als Meldung in [message], [busy] zeigt den Ladezustand. */
  protected fun launchCatching(showBusy: Boolean = true, block: suspend () -> Unit): Job =
    viewModelScope.launch {
      if (showBusy) _busy.value = true
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _message.value = UiText.error(e)
      } finally {
        if (showBusy) _busy.value = false
      }
    }
}
