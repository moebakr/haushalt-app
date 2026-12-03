package de.haushaltsapp.ui.finance

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.PurchaseDraft
import de.haushaltsapp.domain.parseDecimal
import de.haushaltsapp.ui.common.BaseViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class PurchaseUiState(
  val total: String = "",
  val store: String = "",
  val category: String = Categories.FOOD,
  val paidBy: String? = null,
  /** 0 = heute, 1 = gestern, ... */
  val daysAgo: Int = 0,
  val note: String = "",
  val members: List<Member> = emptyList(),
  val totalError: Boolean = false,
  val saved: Boolean = false,
)

/** Einkauf erfassen (UC6, F7): Betrag, Geschäft, Kategorie, wer bezahlt hat, Datum. */
class PurchaseViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  private val clock: () -> Instant = { Instant.now() },
  private val zone: ZoneId = ZoneId.systemDefault(),
) : BaseViewModel() {

  private val _state = MutableStateFlow(PurchaseUiState())
  val state: StateFlow<PurchaseUiState> = _state.asStateFlow()

  init {
    val hid = selection.selectedId.value
    if (hid != null) {
      viewModelScope.launch {
        try {
          val members = repository.members(hid).first()
          val userId = repository.session.value?.userId
          val me = members.firstOrNull { it.userId != null && it.userId == userId }
          _state.update { it.copy(members = members, paidBy = it.paidBy ?: me?.id) }
        } catch (e: Exception) {
          if (e is kotlinx.coroutines.CancellationException) throw e
        }
      }
    }
  }

  fun onTotalChange(v: String) = _state.update { it.copy(total = v.take(10), totalError = false) }
  fun onStoreChange(v: String) = _state.update { it.copy(store = v.take(60)) }
  fun onCategoryChange(v: String) = _state.update { it.copy(category = v) }
  fun onPaidByChange(memberId: String) = _state.update { it.copy(paidBy = memberId) }
  fun onDaysAgoChange(days: Int) = _state.update { it.copy(daysAgo = days.coerceIn(0, 60)) }
  fun onNoteChange(v: String) = _state.update { it.copy(note = v.take(200)) }

  fun save() {
    val s = _state.value
    val hid = selection.selectedId.value ?: return
    val total = parseDecimal(s.total)
    if (total == null || total < 0) {
      _state.update { it.copy(totalError = true) }
      return
    }
    // Uhrzeit von jetzt, Datum ggf. zurückgesetzt
    val now = clock()
    val purchasedAt = if (s.daysAgo == 0) now
    else LocalDate.now(zone).minusDays(s.daysAgo.toLong()).atTime(12, 0).atZone(zone).toInstant()
    launchCatching {
      repository.addPurchase(
        hid,
        PurchaseDraft(
          paidBy = s.paidBy,
          store = s.store.ifBlank { null },
          total = total,
          category = s.category,
          purchasedAt = purchasedAt,
          note = s.note.ifBlank { null },
        ),
      )
      _state.update { it.copy(saved = true) }
    }
  }
}
