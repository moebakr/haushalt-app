package de.haushaltsapp.ui.items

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.ChoiceDropdown
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.categoryLabel

@Composable
fun ItemEditScreen(
  itemId: String?,
  prefillName: String?,
  prefillBarcode: String?,
  prefillCategory: String?,
  onDone: () -> Unit,
) {
  val vm = appViewModel(key = "item_edit_${itemId}_$prefillBarcode") {
    ItemEditViewModel(it.repository, it.selection, itemId, prefillName, prefillBarcode, prefillCategory)
  }
  val state by vm.state.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)
  var confirmDelete by remember { mutableStateOf(false) }

  LaunchedEffect(state.saved, state.deleted) {
    if (state.saved || state.deleted) onDone()
  }

  if (state.loading) {
    LoadingBox()
    return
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
      value = state.name,
      onValueChange = vm::onNameChange,
      label = { Text(stringResource(R.string.item_name)) },
      isError = state.nameError,
      supportingText = { if (state.nameError) Text(stringResource(R.string.item_error_name)) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    Text(stringResource(R.string.item_kind), style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(
        selected = state.kind == ItemKind.RECURRING,
        onClick = { vm.onKindChange(ItemKind.RECURRING) },
        label = { Text(stringResource(R.string.item_kind_recurring)) },
      )
      FilterChip(
        selected = state.kind == ItemKind.ONE_OFF,
        onClick = { vm.onKindChange(ItemKind.ONE_OFF) },
        label = { Text(stringResource(R.string.item_kind_one_off)) },
      )
    }
    if (state.kind == ItemKind.RECURRING) {
      OutlinedTextField(
        value = state.intervalDays,
        onValueChange = vm::onIntervalChange,
        label = { Text(stringResource(R.string.item_interval)) },
        supportingText = {
          Text(stringResource(if (state.intervalError) R.string.item_error_interval else R.string.item_interval_hint))
        },
        isError = state.intervalError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
      )
    }

    ChoiceDropdown(
      label = stringResource(R.string.item_category),
      selected = state.category,
      options = (Categories.all + state.category).distinct(),
      optionLabel = { categoryLabel(it) },
      onSelect = vm::onCategoryChange,
      modifier = Modifier.fillMaxWidth(),
    )

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      OutlinedTextField(
        value = state.defaultQty,
        onValueChange = vm::onQtyChange,
        label = { Text(stringResource(R.string.item_qty)) },
        isError = state.qtyError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.weight(1f),
      )
      OutlinedTextField(
        value = state.unit,
        onValueChange = vm::onUnitChange,
        label = { Text(stringResource(R.string.item_unit)) },
        placeholder = { Text(stringResource(R.string.item_unit_hint)) },
        singleLine = true,
        modifier = Modifier.weight(1f),
      )
    }

    OutlinedTextField(
      value = state.barcode,
      onValueChange = vm::onBarcodeChange,
      label = { Text(stringResource(R.string.item_barcode)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.fillMaxWidth(),
    )

    if (state.isNew) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = state.addToList, onCheckedChange = vm::onAddToListChange)
        Text(stringResource(R.string.item_also_add_to_list))
      }
    }

    Button(onClick = vm::save, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
      Text(stringResource(R.string.action_save))
    }
    if (!state.isNew) {
      OutlinedButton(onClick = { confirmDelete = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.action_delete))
      }
    }
  }

  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      title = { Text(stringResource(R.string.item_delete_title)) },
      text = { Text(stringResource(R.string.item_delete_text, state.name)) },
      confirmButton = {
        TextButton(onClick = {
          confirmDelete = false
          vm.delete()
        }) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}
