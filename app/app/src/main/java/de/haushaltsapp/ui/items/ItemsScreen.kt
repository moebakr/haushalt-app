package de.haushaltsapp.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.domain.formatQty
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.EmptyHint
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.categoryLabel

/** Artikelstamm: Filter fix/einmalig, Fälligkeit fixer Artikel, Tap = bearbeiten, Button = auf die Liste. */
@Composable
fun ItemsScreen(onEditItem: (Item) -> Unit) {
  val vm = appViewModel { ItemsViewModel(it.repository, it.selection) }
  val state by vm.state.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  if (state.loading) {
    LoadingBox()
    return
  }

  Column(Modifier.fillMaxSize()) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ItemFilter.entries.forEach { f ->
        FilterChip(
          selected = state.filter == f,
          onClick = { vm.setFilter(f) },
          label = {
            Text(
              stringResource(
                when (f) {
                  ItemFilter.ALL -> R.string.items_filter_all
                  ItemFilter.RECURRING -> R.string.item_kind_recurring
                  ItemFilter.ONE_OFF -> R.string.item_kind_one_off
                },
              ),
            )
          },
        )
      }
    }
    TextButton(onClick = vm::refreshAutoList, modifier = Modifier.padding(horizontal = 8.dp)) {
      Icon(Icons.Filled.Autorenew, contentDescription = null)
      Text(" " + stringResource(R.string.items_refresh_auto))
    }
    HorizontalDivider()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
      if (state.rows.isEmpty()) {
        item { EmptyHint(stringResource(R.string.items_empty)) }
      }
      items(state.rows, key = { it.item.id }) { row ->
        Column {
          ItemRowView(row, onClick = { onEditItem(row.item) }, onAddToList = { vm.addToList(row.item) })
          HorizontalDivider()
        }
      }
    }
  }
}

@Composable
private fun ItemRowView(row: ItemRow, onClick: () -> Unit, onAddToList: () -> Unit) {
  val item = row.item
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 64.dp)
      .clickable(onClick = onClick)
      .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(item.name, style = MaterialTheme.typography.bodyLarge)
        if (item.barcode != null) {
          Icon(
            Icons.Filled.QrCode,
            contentDescription = stringResource(R.string.item_barcode),
            modifier = Modifier.padding(start = 6.dp).heightIn(max = 16.dp),
            tint = MaterialTheme.colorScheme.outline,
          )
        }
      }
      val qty = formatQty(item.defaultQty) + (item.unit?.let { " $it" } ?: "")
      val kindText = when (item.kind) {
        ItemKind.RECURRING -> stringResource(R.string.items_every_days, item.intervalDays ?: 0)
        ItemKind.ONE_OFF -> stringResource(R.string.item_kind_one_off)
      }
      Text(
        listOf(categoryLabel(item.category), qty, kindText).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      row.dueInDays?.let { days ->
        Text(
          when {
            days < 0 -> stringResource(R.string.items_overdue, -days)
            days == 0L -> stringResource(R.string.items_due_today)
            else -> stringResource(R.string.items_due_in, days)
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (days <= 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
        )
      }
    }
    if (row.onList) {
      Icon(
        Icons.Filled.Check,
        contentDescription = stringResource(R.string.items_on_list),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(12.dp),
      )
    } else {
      IconButton(onClick = onAddToList) {
        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = stringResource(R.string.items_add_to_list))
      }
    }
  }
}
