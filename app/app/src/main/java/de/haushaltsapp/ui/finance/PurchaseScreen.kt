package de.haushaltsapp.ui.finance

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.ChoiceDropdown
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.categoryLabel

/** Einkauf erfassen (UC6): Betrag, Geschäft, Kategorie, Zahler, Datum, Notiz. */
@Composable
fun PurchaseScreen(onDone: () -> Unit) {
  val vm = appViewModel { PurchaseViewModel(it.repository, it.selection) }
  val state by vm.state.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  LaunchedEffect(state.saved) {
    if (state.saved) onDone()
  }

  Column(
    Modifier
      .fillMaxSize()
      .imePadding()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    OutlinedTextField(
      value = state.total,
      onValueChange = vm::onTotalChange,
      label = { Text(stringResource(R.string.purchase_total)) },
      isError = state.totalError,
      supportingText = { if (state.totalError) Text(stringResource(R.string.error_invalid_amount)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
      textStyle = MaterialTheme.typography.headlineSmall,
      modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
      value = state.store,
      onValueChange = vm::onStoreChange,
      label = { Text(stringResource(R.string.purchase_store)) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )
    ChoiceDropdown(
      label = stringResource(R.string.item_category),
      selected = state.category,
      options = Categories.all,
      optionLabel = { categoryLabel(it) },
      onSelect = vm::onCategoryChange,
      modifier = Modifier.fillMaxWidth(),
    )
    if (state.members.isNotEmpty()) {
      val selectedMember = state.members.firstOrNull { it.id == state.paidBy } ?: state.members.first()
      ChoiceDropdown(
        label = stringResource(R.string.purchase_paid_by),
        selected = selectedMember,
        options = state.members,
        optionLabel = { it.displayName },
        onSelect = { vm.onPaidByChange(it.id) },
        modifier = Modifier.fillMaxWidth(),
      )
    }
    Text(stringResource(R.string.purchase_date), style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = state.daysAgo == 0,
        onClick = { vm.onDaysAgoChange(0) },
        label = { Text(stringResource(R.string.purchase_today)) },
      )
      FilterChip(
        selected = state.daysAgo == 1,
        onClick = { vm.onDaysAgoChange(1) },
        label = { Text(stringResource(R.string.purchase_yesterday)) },
      )
      FilterChip(
        selected = state.daysAgo == 2,
        onClick = { vm.onDaysAgoChange(2) },
        label = { Text(stringResource(R.string.purchase_two_days_ago)) },
      )
    }
    OutlinedTextField(
      value = state.note,
      onValueChange = vm::onNoteChange,
      label = { Text(stringResource(R.string.purchase_note)) },
      modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = vm::save, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
      Text(stringResource(R.string.action_save))
    }
  }
}
