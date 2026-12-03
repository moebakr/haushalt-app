package de.haushaltsapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.haushaltsapp.AppContainer

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
  error("AppContainer fehlt (MainActivity stellt ihn bereit)")
}

/** ViewModel mit Abhängigkeiten aus dem [AppContainer] erzeugen (manuelle DI, ohne Hilt). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
  key: String? = null,
  crossinline create: (AppContainer) -> VM,
): VM {
  val container = LocalAppContainer.current
  return viewModel(
    key = key,
    factory = viewModelFactory { initializer { create(container) } },
  )
}
