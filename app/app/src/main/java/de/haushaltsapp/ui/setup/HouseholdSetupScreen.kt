package de.haushaltsapp.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.LocalSnackbarHostState
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.currentLocale

/**
 * Haushalt anlegen oder per Einladungscode beitreten (UC1).
 * @param onBack null = erster Haushalt (kein Zurück, eigener Scaffold); sonst Unterseite der Haupt-App.
 */
@Composable
fun HouseholdSetupScreen(onDone: () -> Unit, onBack: (() -> Unit)?) {
  val language = if (currentLocale().language == "ar") "ar" else "de"
  val vm = appViewModel { SetupViewModel(it.repository, it.selection, language) }
  val state by vm.state.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  LaunchedEffect(state.done) {
    if (state.done) onDone()
  }

  val content: @Composable (Modifier) -> Unit = { modifier ->
    Column(
      modifier
        .fillMaxSize()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (onBack == null) {
        Text(stringResource(R.string.setup_welcome), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.setup_explanation), style = MaterialTheme.typography.bodyMedium)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = !state.joinMode,
          onClick = { vm.setJoinMode(false) },
          label = { Text(stringResource(R.string.setup_create)) },
        )
        FilterChip(
          selected = state.joinMode,
          onClick = { vm.setJoinMode(true) },
          label = { Text(stringResource(R.string.setup_join)) },
        )
      }
      if (state.joinMode) {
        OutlinedTextField(
          value = state.inviteCode,
          onValueChange = vm::onInviteCodeChange,
          label = { Text(stringResource(R.string.setup_invite_code)) },
          supportingText = { Text(stringResource(R.string.setup_invite_code_hint)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
          modifier = Modifier.fillMaxWidth(),
        )
      } else {
        OutlinedTextField(
          value = state.householdName,
          onValueChange = vm::onHouseholdNameChange,
          label = { Text(stringResource(R.string.setup_household_name)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      OutlinedTextField(
        value = state.displayName,
        onValueChange = vm::onDisplayNameChange,
        label = { Text(stringResource(R.string.setup_display_name)) },
        supportingText = { Text(stringResource(R.string.setup_display_name_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Button(onClick = vm::submit, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        if (busy) CircularProgressIndicator(Modifier.height(24.dp))
        else Text(stringResource(if (state.joinMode) R.string.setup_join else R.string.setup_create))
      }
      if (onBack != null) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_cancel)) }
      }
    }
  }

  if (onBack == null) {
    Scaffold(snackbarHost = { SnackbarHost(LocalSnackbarHostState.current) }) { padding ->
      content(Modifier.padding(padding))
    }
  } else {
    content(Modifier)
  }
}
