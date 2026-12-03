package de.haushaltsapp.ui.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.domain.AmountShare
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.EmptyHint
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.common.categoryLabel
import de.haushaltsapp.ui.common.currentLocale
import de.haushaltsapp.ui.common.formatMoney
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Finanzübersicht (UC7): Monat, Summe gegen Budget, je Kategorie, je Bewohner, Einkäufe des Monats. */
@Composable
fun FinanceScreen() {
  val vm = appViewModel { FinanceViewModel(it.repository, it.selection) }
  val state by vm.state.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)
  var editBudget by remember { mutableStateOf(false) }

  val summary = state.summary
  if (state.loading || summary == null) {
    LoadingBox()
    return
  }
  val locale = currentLocale()
  val money = { amount: Double -> formatMoney(amount, state.currency, locale) }
  val monthFormatter = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
  val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
  val zone = remember { ZoneId.systemDefault() }

  LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = vm::previousMonth) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.finance_prev_month))
        }
        Text(
          summary.month.format(monthFormatter),
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = vm::nextMonth) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.finance_next_month))
        }
      }
    }

    item {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.finance_total), style = MaterialTheme.typography.labelLarge)
          Text(money(summary.total), style = MaterialTheme.typography.headlineMedium)
          val budget = summary.budget
          if (budget != null) {
            val used = summary.budgetUsed ?: 0.0
            LinearProgressIndicator(
              progress = { used.toFloat().coerceIn(0f, 1f) },
              color = if (used > 1.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
              modifier = Modifier.fillMaxWidth().height(8.dp),
            )
            val remaining = summary.remaining ?: 0.0
            Text(
              if (remaining >= 0) stringResource(R.string.finance_remaining, money(remaining), money(budget))
              else stringResource(R.string.finance_over_budget, money(-remaining), money(budget)),
              style = MaterialTheme.typography.bodyMedium,
              color = if (remaining >= 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
          } else {
            Text(stringResource(R.string.finance_no_budget), style = MaterialTheme.typography.bodyMedium)
          }
          Text(
            stringResource(R.string.finance_previous_month, money(summary.previousMonthTotal)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (state.isOwner) {
            TextButton(onClick = { editBudget = true }) {
              Icon(Icons.Filled.Edit, contentDescription = null)
              Text(" " + stringResource(R.string.finance_edit_budget))
            }
          }
        }
      }
    }

    if (summary.purchases.isEmpty()) {
      item { EmptyHint(stringResource(R.string.finance_empty)) }
    } else {
      item {
        ShareCard(
          title = stringResource(R.string.finance_by_category),
          shares = summary.byCategory,
          total = summary.total,
          label = { categoryLabel(it.key) },
          money = money,
        )
      }
      item {
        ShareCard(
          title = stringResource(R.string.finance_by_member),
          shares = summary.byMember,
          total = summary.total,
          label = { if (it.key.isEmpty()) stringResource(R.string.finance_unknown_member) else it.label },
          money = money,
        )
      }
      item {
        Text(stringResource(R.string.finance_purchases), style = MaterialTheme.typography.titleMedium)
      }
      items(summary.purchases, key = { it.id }) { p -> Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(p.store ?: categoryLabel(p.category), style = MaterialTheme.typography.bodyLarge)
            val payer = p.paidBy?.let { state.memberNames[it] }
            Text(
              listOfNotNull(p.purchasedAt.atZone(zone).toLocalDate().format(dateFormatter), categoryLabel(p.category), payer)
                .joinToString(" · "),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(money(p.total), style = MaterialTheme.typography.bodyLarge)
        }
        HorizontalDivider()
      } }
    }
  }

  if (editBudget) {
    var text by remember { mutableStateOf(summary.budget?.let { "%.2f".format(java.util.Locale.ROOT, it) } ?: "") }
    AlertDialog(
      onDismissRequest = { editBudget = false },
      title = { Text(stringResource(R.string.finance_edit_budget)) },
      text = {
        OutlinedTextField(
          value = text,
          onValueChange = { text = it.take(10) },
          label = { Text(stringResource(R.string.finance_budget_label)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
      },
      confirmButton = {
        TextButton(onClick = {
          editBudget = false
          vm.setBudget(text)
        }) { Text(stringResource(R.string.action_save)) }
      },
      dismissButton = {
        TextButton(onClick = { editBudget = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}

/** Balken je Anteil (einfaches Diagramm ohne Zusatzbibliothek). */
@Composable
private fun ShareCard(
  title: String,
  shares: List<AmountShare>,
  total: Double,
  label: @Composable (AmountShare) -> String,
  money: (Double) -> String,
) {
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      shares.forEach { share ->
        Row(Modifier.fillMaxWidth()) {
          Text(label(share), modifier = Modifier.weight(1f))
          Text(money(share.amount))
        }
        LinearProgressIndicator(
          progress = { if (total > 0) (share.amount / total).toFloat() else 0f },
          modifier = Modifier.fillMaxWidth().height(6.dp),
        )
      }
    }
  }
}
