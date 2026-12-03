package de.haushaltsapp.ui.setup

import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SetupUiState(
  val joinMode: Boolean = false,
  val householdName: String = "",
  val inviteCode: String = "",
  val displayName: String = "",
  val done: Boolean = false,
)

/** Haushalt anlegen oder per Einladungscode beitreten (UC1). */
class SetupViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  private val language: String,
) : BaseViewModel() {
  private val _state = MutableStateFlow(SetupUiState())
  val state: StateFlow<SetupUiState> = _state.asStateFlow()

  fun setJoinMode(join: Boolean) = _state.update { it.copy(joinMode = join) }
  fun onHouseholdNameChange(v: String) = _state.update { it.copy(householdName = v.take(60)) }
  fun onInviteCodeChange(v: String) = _state.update { it.copy(inviteCode = v.uppercase().filter { c -> c.isLetterOrDigit() }.take(6)) }
  fun onDisplayNameChange(v: String) = _state.update { it.copy(displayName = v.take(40)) }

  fun submit() {
    val s = _state.value
    if (s.displayName.isBlank()) {
      showMessage(UiText.res(R.string.setup_error_display_name))
      return
    }
    if (s.joinMode && s.inviteCode.length != 6) {
      showMessage(UiText.res(R.string.setup_error_code))
      return
    }
    if (!s.joinMode && s.householdName.isBlank()) {
      showMessage(UiText.res(R.string.setup_error_name))
      return
    }
    launchCatching {
      val household = if (s.joinMode) {
        repository.joinHousehold(s.inviteCode, s.displayName, language)
      } else {
        repository.createHousehold(s.householdName, s.displayName, language)
      }
      selection.select(household.id)
      _state.update { it.copy(done = true) }
    }
  }
}
