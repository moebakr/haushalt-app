package de.haushaltsapp.ui.list

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.domain.QuickAddParser
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Eine Zeile der Einkaufsliste mit aufgelöstem Namen, wer sie eingetragen hat. */
data class EntryRow(val entry: ListEntry, val addedByName: String?)

data class ShoppingListUiState(
  val loading: Boolean = true,
  val householdId: String? = null,
  val open: List<EntryRow> = emptyList(),
  val done: List<EntryRow> = emptyList(),
  val input: String = "",
  val suggestions: List<Item> = emptyList(),
)

private data class ListData(
  val householdId: String,
  val entries: List<ListEntry>,
  val members: List<Member>,
  val items: List<Item>,
)

/**
 * Einkaufsliste (UC3, F4): live, Abhaken mit einem Tap, Wischen zum Löschen (mit Rückgängig),
 * Schnell-Hinzufügen mit Vorschlägen aus dem Artikelstamm. Beim Öffnen bzw. Haushaltswechsel werden
 * fällige fixe Artikel nachgetragen (F5).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  /** Wie viele erledigte Einträge angezeigt werden. */
  private val doneLimit: Int = 30,
) : BaseViewModel() {

  private val input = MutableStateFlow("")

  private val _undoable = MutableStateFlow<ListEntry?>(null)
  /** Zuletzt gelöschter Eintrag, solange "Rückgängig" angeboten wird. */
  val undoable: StateFlow<ListEntry?> = _undoable.asStateFlow()

  private val data = selection.selectedId.flatMapLatest { hid ->
    if (hid == null) flowOf(null)
    else combine(repository.listEntries(hid), repository.members(hid), repository.items(hid)) { e, m, i ->
      ListData(hid, e, m, i)
    }.catch { e ->
      showMessage(UiText.error(e))
      emit(ListData(hid, emptyList(), emptyList(), emptyList()))
    }
  }

  val state: StateFlow<ShoppingListUiState> = combine(data, input) { d, text ->
    if (d == null) return@combine ShoppingListUiState(loading = true, input = text)
    val names = d.members.associate { it.id to it.displayName }
    val rows = d.entries.map { EntryRow(it, it.addedBy?.let(names::get)) }
    val open = rows.filter { it.entry.status == EntryStatus.OPEN }.sortedByDescending { it.entry.createdAt }
    val done = rows.filter { it.entry.status == EntryStatus.DONE }
      .sortedByDescending { it.entry.doneAt ?: it.entry.createdAt }
      .take(doneLimit)
    ShoppingListUiState(
      loading = false,
      householdId = d.householdId,
      open = open,
      done = done,
      input = text,
      suggestions = suggestionsFor(text, d.items, open.map { it.entry }),
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, ShoppingListUiState())

  init {
    // F5: fixe Artikel, deren Intervall abgelaufen ist, automatisch auf die Liste setzen.
    viewModelScope.launch {
      selection.selectedId.filterNotNull().distinctUntilChanged().collect { hid ->
        try {
          val added = repository.refreshAutoList(hid)
          if (added > 0) showMessage(UiText.res(R.string.list_auto_added, added))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          showMessage(UiText.error(e))
        }
      }
    }
  }

  fun onInputChange(value: String) {
    input.value = value
  }

  /** Schnell-Hinzufügen: "2 l Milch" -> Menge 2, Einheit l, Name Milch. */
  fun addFromInput() {
    val hid = selection.selectedId.value ?: return
    val parsed = QuickAddParser.parse(input.value) ?: return
    input.value = ""
    launchCatching(showBusy = false) {
      repository.addListEntry(hid, parsed.name, parsed.qty, parsed.unit, EntrySource.APP)
    }
  }

  fun addSuggestion(item: Item) {
    val hid = selection.selectedId.value ?: return
    input.value = ""
    launchCatching(showBusy = false) {
      repository.addListEntry(hid, item.name, item.defaultQty, item.unit, EntrySource.APP, item.id)
    }
  }

  /** Ein Tap: offen <-> erledigt (NF3). */
  fun toggleDone(entry: ListEntry) = launchCatching(showBusy = false) {
    repository.setEntryDone(entry, entry.status != EntryStatus.DONE)
  }

  fun delete(entry: ListEntry) = launchCatching(showBusy = false) {
    repository.deleteEntry(entry)
    _undoable.value = entry
  }

  fun undoDelete() {
    val entry = _undoable.value ?: return
    _undoable.value = null
    launchCatching(showBusy = false) {
      repository.addListEntry(entry.householdId, entry.name, entry.qty, entry.unit, entry.source, entry.itemId)
    }
  }

  fun undoDismissed() {
    _undoable.value = null
  }

  /** Alle erledigten Einträge entfernen ("Liste aufräumen"). */
  fun clearDone() {
    val done = state.value.done.map { it.entry }
    launchCatching {
      done.forEach { repository.deleteEntry(it) }
    }
  }

  companion object {
    /** Artikel, deren Name die Eingabe enthält und die nicht schon offen auf der Liste stehen. */
    fun suggestionsFor(text: String, items: List<Item>, open: List<ListEntry>, limit: Int = 6): List<Item> {
      val query = text.trim()
      if (query.isEmpty()) return emptyList()
      val openNames = open.map { it.name.lowercase() }.toSet()
      return items
        .filter { it.name.contains(query, ignoreCase = true) && it.name.lowercase() !in openNames }
        .sortedBy { if (it.name.startsWith(query, ignoreCase = true)) 0 else 1 }
        .take(limit)
    }
  }
}
