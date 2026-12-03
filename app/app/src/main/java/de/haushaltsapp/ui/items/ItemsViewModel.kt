package de.haushaltsapp.ui.items

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemKind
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
import java.time.Duration
import java.time.Instant

enum class ItemFilter { ALL, RECURRING, ONE_OFF }

data class ItemRow(
  val item: Item,
  /** Tage bis fällig (negativ = überfällig), nur bei fixen Artikeln. */
  val dueInDays: Long?,
  val onList: Boolean,
)

data class ItemsUiState(
  val loading: Boolean = true,
  val filter: ItemFilter = ItemFilter.ALL,
  val rows: List<ItemRow> = emptyList(),
)

/** Artikelstamm (UC2, F2): fixe und einmalige Artikel, Fälligkeit, direkt auf die Liste setzen. */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemsViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  private val clock: () -> Instant = { Instant.now() },
) : BaseViewModel() {

  private val filter = MutableStateFlow(ItemFilter.ALL)

  private val data = selection.selectedId.flatMapLatest { hid ->
    if (hid == null) flowOf(null)
    else combine(repository.items(hid), repository.listEntries(hid)) { items, entries ->
      val openItemIds = entries.filter { it.status == EntryStatus.OPEN }.mapNotNull { it.itemId }.toSet()
      val openNames = entries.filter { it.status == EntryStatus.OPEN }.map { it.name.lowercase() }.toSet()
      items.map { item ->
        ItemRow(
          item = item,
          dueInDays = item.dueAt()?.let { Duration.between(clock(), it).toDays() },
          onList = item.id in openItemIds || item.name.lowercase() in openNames,
        )
      }
    }.catch { e ->
      showMessage(UiText.error(e))
      emit(emptyList())
    }
  }

  val state: StateFlow<ItemsUiState> = combine(data, filter) { rows, f ->
    if (rows == null) ItemsUiState(loading = true, filter = f)
    else ItemsUiState(
      loading = false,
      filter = f,
      rows = rows.filter {
        when (f) {
          ItemFilter.ALL -> true
          ItemFilter.RECURRING -> it.item.kind == ItemKind.RECURRING
          ItemFilter.ONE_OFF -> it.item.kind == ItemKind.ONE_OFF
        }
      }.sortedWith(compareBy<ItemRow>({ it.dueInDays ?: Long.MAX_VALUE }, { it.item.name.lowercase() })),
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, ItemsUiState())

  fun setFilter(f: ItemFilter) {
    filter.value = f
  }

  fun addToList(item: Item) = launchCatching(showBusy = false) {
    repository.addListEntry(item.householdId, item.name, item.defaultQty, item.unit, EntrySource.APP, item.id)
    showMessage(UiText.res(R.string.items_added_to_list, item.name))
  }

  /** Fällige fixe Artikel jetzt auf die Liste setzen (sonst automatisch beim Öffnen der Liste). */
  fun refreshAutoList() {
    val hid = selection.selectedId.value ?: return
    launchCatching {
      val n = repository.refreshAutoList(hid)
      showMessage(
        if (n > 0) UiText.res(R.string.list_auto_added, n) else UiText.res(R.string.items_nothing_due),
      )
    }
  }
}
