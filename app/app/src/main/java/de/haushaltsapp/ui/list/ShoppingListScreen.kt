package de.haushaltsapp.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import de.haushaltsapp.R
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.domain.formatQty
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.EmptyHint
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.LocalSnackbarHostState
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.sourceIcon
import de.haushaltsapp.ui.common.sourceLabel

/** Einkaufsliste (UC3): offene Einträge oben, erledigte darunter, Schnell-Hinzufügen unten. */
@Composable
fun ShoppingListScreen(onRecordPurchase: () -> Unit) {
  val vm = appViewModel { ShoppingListViewModel(it.repository, it.selection) }
  val state by vm.state.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  val undoable by vm.undoable.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  // Wischen zum Löschen mit "Rückgängig"
  val snackbar = LocalSnackbarHostState.current
  val deletedText = undoable?.let { stringResource(R.string.list_deleted, it.name) }
  val undoText = stringResource(R.string.action_undo)
  LaunchedEffect(undoable) {
    if (deletedText != null) {
      val result = snackbar.showSnackbar(deletedText, actionLabel = undoText, duration = SnackbarDuration.Short)
      if (result == SnackbarResult.ActionPerformed) vm.undoDelete() else vm.undoDismissed()
    }
  }

  if (state.loading) {
    LoadingBox()
    return
  }

  Column(Modifier.fillMaxSize().imePadding()) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
      if (state.open.isEmpty()) {
        item { EmptyHint(stringResource(R.string.list_empty)) }
      }
      items(state.open, key = { it.entry.id }) { row ->
        SwipeToDeleteRow(onDelete = { vm.delete(row.entry) }) {
          EntryRowView(row, onClick = { vm.toggleDone(row.entry) })
        }
      }
      if (state.done.isNotEmpty()) {
        item(key = "done_header") {
          Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              stringResource(R.string.list_done_header, state.done.size),
              style = MaterialTheme.typography.titleSmall,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRecordPurchase) {
              Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text(stringResource(R.string.list_record_purchase))
            }
            TextButton(onClick = vm::clearDone) { Text(stringResource(R.string.list_clear_done)) }
          }
        }
        items(state.done, key = { it.entry.id }) { row ->
          SwipeToDeleteRow(onDelete = { vm.delete(row.entry) }) {
            EntryRowView(row, onClick = { vm.toggleDone(row.entry) })
          }
        }
      }
    }

    HorizontalDivider()
    if (state.suggestions.isNotEmpty()) {
      LazyRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(state.suggestions, key = { it.id }) { item ->
          AssistChip(onClick = { vm.addSuggestion(item) }, label = { Text(item.name) })
        }
      }
    }
    Row(
      Modifier.fillMaxWidth().padding(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = state.input,
        onValueChange = vm::onInputChange,
        placeholder = { Text(stringResource(R.string.list_quick_add_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.addFromInput() }),
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(8.dp))
      FilledIconButton(
        onClick = vm::addFromInput,
        enabled = state.input.isNotBlank(),
        modifier = Modifier.size(56.dp),
      ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.list_add))
      }
    }
  }
}

@Composable
private fun SwipeToDeleteRow(onDelete: () -> Unit, content: @Composable () -> Unit) {
  val dismissState = rememberSwipeToDismissBoxState()
  SwipeToDismissBox(
    state = dismissState,
    enableDismissFromStartToEnd = false,
    onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onDelete() },
    backgroundContent = {
      Box(
        Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.errorContainer)
          .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterEnd,
      ) {
        Icon(
          Icons.Filled.Delete,
          contentDescription = stringResource(R.string.action_delete),
          tint = MaterialTheme.colorScheme.onErrorContainer,
        )
      }
    },
  ) {
    content()
  }
}

/** Ganze Zeile ist die Tap-Fläche (NF3: groß, einhändig). */
@Composable
private fun EntryRowView(row: EntryRow, onClick: () -> Unit) {
  val entry = row.entry
  val done = entry.status == EntryStatus.DONE
  Surface(color = MaterialTheme.colorScheme.surface) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = 64.dp)
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        if (done) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
        contentDescription = stringResource(if (done) R.string.list_mark_open else R.string.list_mark_done),
        tint = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
      )
      Spacer(Modifier.width(16.dp))
      Column(Modifier.weight(1f)) {
        val qty = if (entry.qty != 1.0 || entry.unit != null) {
          formatQty(entry.qty) + (entry.unit?.let { " $it" } ?: "") + "  "
        } else ""
        Text(
          text = qty + entry.name,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
          textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
          color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        val details = listOfNotNull(entry.note, row.addedByName).joinToString(" · ")
        if (details.isNotEmpty()) {
          Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Icon(
        sourceIcon(entry.source),
        contentDescription = sourceLabel(entry.source),
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}
