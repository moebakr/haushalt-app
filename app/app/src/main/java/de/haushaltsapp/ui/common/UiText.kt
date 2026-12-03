package de.haushaltsapp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** Text für die Oberfläche, den ein ViewModel erzeugt, ohne selbst Android-Ressourcen aufzulösen (testbar). */
sealed interface UiText {
  data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
  data class Raw(val text: String) : UiText

  companion object {
    fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())

    /** Fehlermeldung einer Exception (Repository-Meldungen sind bereits lesbar). */
    fun error(e: Throwable): UiText = e.message?.let { Raw(it) } ?: Res(de.haushaltsapp.R.string.error_generic)
  }
}

@Composable
fun UiText.asString(): String = when (this) {
  is UiText.Raw -> text
  is UiText.Res -> stringResource(id, *args.toTypedArray())
}
