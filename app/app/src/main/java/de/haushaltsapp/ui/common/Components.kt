package de.haushaltsapp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.EntrySource
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Snackbar der äußeren Scaffold, damit jeder Screen Meldungen anzeigen kann. */
val LocalSnackbarHostState = staticCompositionLocalOf { SnackbarHostState() }

/** Zeigt die Meldung eines ViewModels einmal als Snackbar an. */
@Composable
fun MessageEffect(message: UiText?, onShown: () -> Unit) {
  val snackbar = LocalSnackbarHostState.current
  val text = message?.asString()
  LaunchedEffect(message) {
    if (text != null) {
      snackbar.showSnackbar(text)
      onShown()
    }
  }
}

/** Aktuelle Sprache der Oberfläche (folgt AppCompatDelegate.setApplicationLocales). */
@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
  Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator()
  }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Einfache Auswahl als Button mit Menü (statt ExposedDropdownMenuBox, deren API sich oft ändert). */
@Composable
fun <T> ChoiceDropdown(
  label: String,
  selected: T,
  options: List<T>,
  optionLabel: @Composable (T) -> String,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box {
      OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
        Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(optionLabel(selected))
          Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
      }
      DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        options.forEach { option ->
          DropdownMenuItem(
            text = { Text(optionLabel(option)) },
            onClick = {
              expanded = false
              onSelect(option)
            },
          )
        }
      }
    }
  }
}

/** Lokalisierter Name einer Kategorie; unbekannte Schlüssel (z. B. vom Bot) werden so angezeigt. */
@Composable
fun categoryLabel(key: String): String = when (key) {
  Categories.FOOD -> stringResource(R.string.category_food)
  Categories.PRODUCE -> stringResource(R.string.category_produce)
  Categories.DRINKS -> stringResource(R.string.category_drinks)
  Categories.DRUGSTORE -> stringResource(R.string.category_drugstore)
  Categories.HOUSEHOLD -> stringResource(R.string.category_household)
  Categories.OTHER -> stringResource(R.string.category_other)
  else -> key.replaceFirstChar { it.uppercase() }
}

fun sourceIcon(source: EntrySource): ImageVector = when (source) {
  EntrySource.APP -> Icons.Filled.PhoneAndroid
  EntrySource.BOT -> Icons.Filled.SmartToy
  EntrySource.AUTO -> Icons.Filled.Autorenew
  EntrySource.SCAN -> Icons.Filled.QrCodeScanner
}

@Composable
fun sourceLabel(source: EntrySource): String = when (source) {
  EntrySource.APP -> stringResource(R.string.source_app)
  EntrySource.BOT -> stringResource(R.string.source_bot)
  EntrySource.AUTO -> stringResource(R.string.source_auto)
  EntrySource.SCAN -> stringResource(R.string.source_scan)
}

@Composable
fun languageLabel(code: String): String = when (code) {
  "ar" -> stringResource(R.string.language_ar)
  "en" -> stringResource(R.string.language_en)
  else -> stringResource(R.string.language_de)
}

/** Betrag in der Währung des Haushalts, Format der aktuellen Sprache. */
fun formatMoney(amount: Double, currency: String, locale: Locale = Locale.getDefault()): String {
  val format = NumberFormat.getCurrencyInstance(locale)
  runCatching { format.currency = Currency.getInstance(currency) }
  return format.format(amount)
}
