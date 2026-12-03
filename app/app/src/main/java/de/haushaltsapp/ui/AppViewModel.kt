package de.haushaltsapp.ui

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.UserSession
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppUiState(
  val isDemo: Boolean,
  val restoring: Boolean = true,
  val session: UserSession? = null,
  /** null = wird geladen */
  val households: List<Household>? = null,
  val selected: Household? = null,
)

/** Zustand auf oberster Ebene: Anmeldung, Haushalte des Nutzers und der aktive Haushalt (UC8). */
@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
) : BaseViewModel() {

  private val households = repository.session.flatMapLatest { user ->
    if (user == null) flowOf(null)
    else repository.households()
      .map<List<Household>, List<Household>?> { it }
      .catch { e ->
        showMessage(UiText.error(e))
        emit(emptyList())
      }
  }

  val state: StateFlow<AppUiState> = combine(
    repository.sessionRestoring,
    repository.session,
    households,
    selection.selectedId,
  ) { restoring, session, list, selectedId ->
    AppUiState(
      isDemo = repository.isDemo,
      restoring = restoring,
      session = session,
      households = if (session == null) emptyList() else list,
      selected = list?.firstOrNull { it.id == selectedId } ?: list?.firstOrNull(),
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState(isDemo = repository.isDemo))

  init {
    // Auswahl gültig halten: nach Anmelden/Beitreten den ersten Haushalt wählen, falls nötig.
    viewModelScope.launch {
      state.collect { s ->
        val list = s.households ?: return@collect
        if (list.isNotEmpty() && s.selected != null && s.selected.id != selection.selectedId.value) {
          selection.select(s.selected.id)
        }
      }
    }
  }

  fun selectHousehold(householdId: String) = selection.select(householdId)

  fun signOut() = launchCatching {
    repository.signOut()
  }
}
