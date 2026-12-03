package de.haushaltsapp.ui.items

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.ItemDraft
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.domain.formatQty
import de.haushaltsapp.domain.parseDecimal
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ItemEditUiState(
  val itemId: String? = null,
  val loading: Boolean = false,
  val name: String = "",
  val kind: ItemKind = ItemKind.ONE_OFF,
  val intervalDays: String = "7",
  val category: String = Categories.OTHER,
  val defaultQty: String = "1",
  val unit: String = "",
  val barcode: String = "",
  /** Nach dem Speichern auch auf die Liste setzen (Standard, wenn man vom Scanner kommt). */
  val addToList: Boolean = false,
  val nameError: Boolean = false,
  val intervalError: Boolean = false,
  val qtyError: Boolean = false,
  val saved: Boolean = false,
  val deleted: Boolean = false,
) {
  val isNew: Boolean get() = itemId == null
}

/** Artikel anlegen/bearbeiten (UC2): fix mit Intervall oder einmalig, Kategorie, Einheit, Barcode. */
class ItemEditViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  itemId: String?,
  prefillName: String? = null,
  prefillBarcode: String? = null,
  prefillCategory: String? = null,
) : BaseViewModel() {

  private val _state = MutableStateFlow(
    ItemEditUiState(
      itemId = itemId,
      loading = itemId != null,
      name = prefillName.orEmpty(),
      barcode = prefillBarcode.orEmpty(),
      category = prefillCategory ?: Categories.OTHER,
      addToList = itemId == null && prefillBarcode != null,
    ),
  )
  val state: StateFlow<ItemEditUiState> = _state.asStateFlow()

  init {
    if (itemId != null) {
      launchCatching(showBusy = false) {
        val hid = selection.selectedId.value
        val item = try {
          hid?.let { h -> repository.items(h).first().firstOrNull { it.id == itemId } }
        } finally {
          _state.update { it.copy(loading = false) }
        }
        if (item == null) {
          showMessage(UiText.res(R.string.item_not_found))
        } else {
          _state.update {
            it.copy(
              name = item.name,
              kind = item.kind,
              intervalDays = (item.intervalDays ?: 7).toString(),
              category = item.category,
              defaultQty = formatQty(item.defaultQty),
              unit = item.unit.orEmpty(),
              barcode = item.barcode.orEmpty(),
            )
          }
        }
      }
    }
  }

  fun onNameChange(v: String) = _state.update { it.copy(name = v.take(80), nameError = false) }
  fun onKindChange(v: ItemKind) = _state.update { it.copy(kind = v, intervalError = false) }
  fun onIntervalChange(v: String) = _state.update { it.copy(intervalDays = v.take(3), intervalError = false) }
  fun onCategoryChange(v: String) = _state.update { it.copy(category = v) }
  fun onQtyChange(v: String) = _state.update { it.copy(defaultQty = v.take(8), qtyError = false) }
  fun onUnitChange(v: String) = _state.update { it.copy(unit = v.take(20)) }
  fun onBarcodeChange(v: String) = _state.update { it.copy(barcode = v.filter { c -> c.isLetterOrDigit() }.take(32)) }
  fun onAddToListChange(v: Boolean) = _state.update { it.copy(addToList = v) }

  fun save() {
    val s = _state.value
    val hid = selection.selectedId.value ?: return
    val interval = parseDecimal(s.intervalDays)?.toInt()
    val qty = parseDecimal(s.defaultQty)
    val nameError = s.name.isBlank()
    val intervalError = s.kind == ItemKind.RECURRING && (interval == null || interval !in 1..365)
    val qtyError = qty == null || qty <= 0
    if (nameError || intervalError || qtyError) {
      _state.update { it.copy(nameError = nameError, intervalError = intervalError, qtyError = qtyError) }
      return
    }
    val draft = ItemDraft(
      id = s.itemId,
      name = s.name.trim(),
      category = s.category,
      kind = s.kind,
      intervalDays = if (s.kind == ItemKind.RECURRING) interval else null,
      defaultQty = qty!!,
      unit = s.unit.trim().ifEmpty { null },
      barcode = s.barcode.trim().ifEmpty { null },
    )
    launchCatching {
      val item = repository.saveItem(hid, draft)
      if (s.addToList) {
        val source = if (draft.barcode != null) EntrySource.SCAN else EntrySource.APP
        repository.addListEntry(hid, item.name, item.defaultQty, item.unit, source, item.id)
      }
      _state.update { it.copy(saved = true) }
    }
  }

  fun delete() {
    val id = _state.value.itemId ?: return
    launchCatching {
      repository.deleteItem(id)
      _state.update { it.copy(deleted = true) }
    }
  }
}
