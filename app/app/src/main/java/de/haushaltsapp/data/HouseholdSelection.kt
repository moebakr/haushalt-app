package de.haushaltsapp.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Welcher Haushalt gerade aktiv ist (Auswahl in der Top-Bar). Wird von allen ViewModels geteilt.
 * [persist] speichert die Auswahl (in der App: SharedPreferences, in Tests: nichts).
 */
class HouseholdSelection(
  initial: String? = null,
  private val persist: (String?) -> Unit = {},
) {
  private val _selectedId = MutableStateFlow(initial)
  val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

  fun select(householdId: String?) {
    if (_selectedId.value != householdId) {
      _selectedId.value = householdId
      persist(householdId)
    }
  }
}
