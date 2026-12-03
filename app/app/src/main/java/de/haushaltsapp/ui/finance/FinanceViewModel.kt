package de.haushaltsapp.ui.finance

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.model.Purchase
import de.haushaltsapp.data.model.UserSession
import de.haushaltsapp.domain.FinanceCalculator
import de.haushaltsapp.domain.FinanceSummary
import de.haushaltsapp.domain.parseDecimal
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

data class FinanceUiState(
  val loading: Boolean = true,
  val currency: String = "EUR",
  val isOwner: Boolean = false,
  val summary: FinanceSummary? = null,
  val memberNames: Map<String, String> = emptyMap(),
)

private data class FinanceData(
  val household: Household?,
  val purchases: List<Purchase>,
  val members: List<Member>,
  val session: UserSession?,
)

/** Finanzübersicht (UC7, F8): Monat wählen, Summe gegen Budget, Aufteilung nach Kategorie und Bewohner. */
@OptIn(ExperimentalCoroutinesApi::class)
class FinanceViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  private val zone: ZoneId = ZoneId.systemDefault(),
  clock: () -> Instant = { Instant.now() },
) : BaseViewModel() {

  private val month = MutableStateFlow(YearMonth.from(clock().atZone(zone)))

  private val data = selection.selectedId.flatMapLatest { hid ->
    if (hid == null) flowOf(null)
    else combine(
      repository.households(),
      repository.purchases(hid),
      repository.members(hid),
      repository.session,
    ) { households, purchases, members, session ->
      FinanceData(households.firstOrNull { it.id == hid }, purchases, members, session)
    }.catch { e ->
      showMessage(UiText.error(e))
      emit(FinanceData(null, emptyList(), emptyList(), null))
    }
  }

  val state: StateFlow<FinanceUiState> = combine(data, month) { d, m ->
    if (d == null) return@combine FinanceUiState(loading = true)
    val me = d.members.firstOrNull { it.userId != null && it.userId == d.session?.userId }
    FinanceUiState(
      loading = false,
      currency = d.household?.currency ?: "EUR",
      isOwner = me?.role == MemberRole.OWNER,
      summary = FinanceCalculator.summarize(d.purchases, d.members, m, d.household?.monthlyBudget, zone),
      memberNames = d.members.associate { it.id to it.displayName },
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceUiState())

  fun previousMonth() {
    month.value = month.value.minusMonths(1)
  }

  fun nextMonth() {
    month.value = month.value.plusMonths(1)
  }

  /** Budget setzen (nur Besitzer); leer = kein Budget. */
  fun setBudget(text: String) {
    val hid = selection.selectedId.value ?: return
    val value = if (text.isBlank()) null else parseDecimal(text)
    if (text.isNotBlank() && (value == null || value < 0)) {
      showMessage(UiText.res(R.string.error_invalid_amount))
      return
    }
    launchCatching {
      repository.updateBudget(hid, value)
      showMessage(UiText.res(R.string.finance_budget_saved))
    }
  }
}
