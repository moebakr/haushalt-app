package de.haushaltsapp.ui.settings

import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.currentLocale
import de.haushaltsapp.ui.common.languageLabel

@Composable
fun SettingsScreen(onAddHousehold: () -> Unit) {
  val vm = appViewModel { SettingsViewModel(it.repository, it.selection) }
  val state by vm.state.collectAsStateWithLifecycle()
  val linkCode by vm.linkCode.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)
  val context = LocalContext.current
  var showAddMember by remember { mutableStateOf(false) }

  if (state.loading) {
    LoadingBox()
    return
  }
  val household = state.household

  LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Column {
        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium)
        LanguageSwitch(Modifier.fillMaxWidth())
      }
    }

    if (household != null) {
      item {
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_invite_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_invite_text, household.name), style = MaterialTheme.typography.bodyMedium)
            Text(
              household.inviteCode,
              style = MaterialTheme.typography.headlineMedium,
              fontFamily = FontFamily.Monospace,
            )
            val shareText = stringResource(R.string.settings_invite_share_text, household.name, household.inviteCode)
            val chooserTitle = stringResource(R.string.settings_invite_share)
            OutlinedButton(onClick = {
              val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
              }
              context.startActivity(Intent.createChooser(send, chooserTitle))
            }) {
              Icon(Icons.Filled.Share, contentDescription = null)
              Text(" $chooserTitle")
            }
          }
        }
      }
    }

    item {
      Text(stringResource(R.string.settings_members), style = MaterialTheme.typography.titleMedium)
    }
    items(state.members, key = { it.id }) { member ->
      Column {
        MemberRow(
          member = member,
          isMe = member.id == state.me?.id,
          canCreateCode = member.id == state.me?.id || (state.isOwner && !member.hasApp),
          onTelegram = { vm.createLinkCode(member) },
        )
        HorizontalDivider()
      }
    }
    if (state.isOwner) {
      item {
        Column {
          TextButton(onClick = { showAddMember = true }) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(" " + stringResource(R.string.settings_add_bot_member))
          }
          Text(
            stringResource(R.string.settings_add_bot_member_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item { Column {
      HorizontalDivider()
      TextButton(onClick = onAddHousehold) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Text(" " + stringResource(R.string.household_add))
      }
      state.session?.let {
        Text(
          stringResource(R.string.settings_signed_in_as, it.email),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (state.isDemo) {
        Text(
          stringResource(R.string.demo_explanation),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = vm::signOut) {
        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
        Text(" " + stringResource(R.string.settings_sign_out))
      }
    } }
  }

  linkCode?.let { code ->
    AlertDialog(
      onDismissRequest = vm::dismissLinkCode,
      title = { Text(stringResource(R.string.telegram_title, code.memberName)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.telegram_instructions))
          Text(
            "/start ${code.code}",
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
          )
          Text(stringResource(R.string.telegram_valid), style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        TextButton(onClick = vm::dismissLinkCode) { Text(stringResource(R.string.action_ok)) }
      },
    )
  }

  if (showAddMember) {
    AddBotMemberDialog(
      onDismiss = { showAddMember = false },
      onAdd = { name, language ->
        showAddMember = false
        vm.addBotMember(name, language)
      },
    )
  }
}

@Composable
private fun MemberRow(member: Member, isMe: Boolean, canCreateCode: Boolean, onTelegram: () -> Unit) {
  val role = stringResource(if (member.role == MemberRole.OWNER) R.string.member_owner else R.string.member_member)
  val language = languageLabel(member.language)
  val app = stringResource(if (member.hasApp) R.string.member_has_app else R.string.member_bot_only)
  val telegram = if (member.telegramLinked) stringResource(R.string.member_telegram_linked) else null
  val details = listOfNotNull(role, language, app, telegram).joinToString(" · ")
  ListItem(
    headlineContent = {
      Text(if (isMe) stringResource(R.string.member_me, member.displayName) else member.displayName)
    },
    supportingContent = { Text(details) },
    leadingContent = {
      Icon(
        when {
          !member.hasApp -> Icons.Filled.SmartToy
          isMe -> Icons.Filled.Person
          else -> Icons.Filled.PhoneAndroid
        },
        contentDescription = null,
      )
    },
    trailingContent = {
      if (canCreateCode) {
        TextButton(onClick = onTelegram) {
          Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
          Text(" " + stringResource(R.string.telegram_connect))
        }
      }
    },
  )
}

@Composable
private fun AddBotMemberDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
  var name by remember { mutableStateOf("") }
  var language by remember { mutableStateOf("de") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.settings_add_bot_member)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it.take(40) },
          label = { Text(stringResource(R.string.setup_display_name)) },
          singleLine = true,
        )
        Text(stringResource(R.string.settings_member_language), style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("de", "ar", "en").forEach { code ->
            FilterChip(
              selected = language == code,
              onClick = { language = code },
              label = { Text(languageLabel(code)) },
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onAdd(name, language) }, enabled = name.isNotBlank()) {
        Text(stringResource(R.string.action_add))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}

/**
 * Sprache der App umschalten (Deutsch/Arabisch). AppCompat speichert die Wahl und startet die Activity neu;
 * bei Arabisch spiegelt Compose das Layout automatisch (RTL).
 */
@Composable
fun LanguageSwitch(modifier: Modifier = Modifier) {
  val current = currentLocale().language
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    listOf("de" to "Deutsch", "ar" to "العربية").forEach { (code, label) ->
      FilterChip(
        selected = current == code,
        onClick = {
          if (current != code) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
          }
        },
        label = { Text(label) },
      )
    }
  }
}
