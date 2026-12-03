package de.haushaltsapp.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.LocalSnackbarHostState
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.settings.LanguageSwitch

/** Anmelden / Registrieren mit E-Mail und Passwort. Im Demo-Modus zusätzlich Schnellanmeldung je Person. */
@Composable
fun AuthScreen() {
  val vm = appViewModel { AuthViewModel(it.repository) }
  val state by vm.state.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  Scaffold(snackbarHost = { SnackbarHost(LocalSnackbarHostState.current) }) { padding ->
    Column(
      Modifier
        .fillMaxSize()
        .padding(padding)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(Modifier.height(24.dp))
      Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
      Text(
        stringResource(if (state.registerMode) R.string.auth_register_title else R.string.auth_login_title),
        style = MaterialTheme.typography.titleMedium,
      )
      OutlinedTextField(
        value = state.email,
        onValueChange = vm::onEmailChange,
        label = { Text(stringResource(R.string.auth_email)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = state.password,
        onValueChange = vm::onPasswordChange,
        label = { Text(stringResource(R.string.auth_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
      )
      Button(onClick = vm::submit, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        if (busy) CircularProgressIndicator(Modifier.height(24.dp))
        else Text(stringResource(if (state.registerMode) R.string.auth_register else R.string.auth_login))
      }
      TextButton(onClick = vm::toggleMode) {
        Text(stringResource(if (state.registerMode) R.string.auth_switch_to_login else R.string.auth_switch_to_register))
      }

      if (vm.isDemo) {
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.demo_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.demo_explanation), style = MaterialTheme.typography.bodyMedium)
            listOf(
              "moe@demo.de" to R.string.demo_user_moe,
              "astrid@demo.de" to R.string.demo_user_astrid,
              "mama@demo.de" to R.string.demo_user_mama,
              "samir@demo.de" to R.string.demo_user_samir,
            ).forEach { (email, label) ->
              OutlinedButton(onClick = { vm.demoLogin(email) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(label))
              }
            }
          }
        }
      }

      LanguageSwitch(Modifier.fillMaxWidth())
    }
  }
}
