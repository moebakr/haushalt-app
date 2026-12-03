package de.haushaltsapp.ui.settings

import androidx.lifecycle.viewModelScope
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.model.UserSession
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/** Angezeigter Telegram-Verknüpfungscode. */
data class LinkCode(val memberName: String, val code: String)

data class SettingsUiState(
  val loading: Boolean = true,
  val isDemo: Boolean = false,
  val session: UserSession? = null,
  val household: Household? = null,
  val members: List<Member> = emptyList(),
  val me: Member? = null,
) {
  val isOwner: Boolean get() = me?.role == MemberRole.OWNER
}

private data class SettingsData(
  val household: Household?,
  val members: List<Member>,
  val session: UserSession?,
)

/** Einstellungen: Einladungscode, Bewohner, Telegram verbinden (UC1), Bewohner ohne App, Abmelden. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
) : BaseViewModel() {

  private val _linkCode = MutableStateFlow<LinkCode?>(null)
  val linkCode: StateFlow<LinkCode?> = _linkCode.asStateFlow()

  private val data = selection.selectedId.flatMapLatest { hid ->
    if (hid == null) flowOf(null)
    else combine(repository.households(), repository.members(hid), repository.session) { hh, members, session ->
      SettingsData(hh.firstOrNull { it.id == hid }, members, session)
    }.catch { e ->
      showMessage(UiText.error(e))
      emit(SettingsData(null, emptyList(), null))
    }
  }

  val state: StateFlow<SettingsUiState> = combine(data, repository.session) { d, session ->
    if (d == null) return@combine SettingsUiState(loading = true, isDemo = repository.isDemo, session = session)
    SettingsUiState(
      loading = false,
      isDemo = repository.isDemo,
      session = session,
      household = d.household,
      members = d.members.sortedWith(compareBy<Member>({ it.role != MemberRole.OWNER }, { it.displayName.lowercase() })),
      me = d.members.firstOrNull { it.userId != null && it.userId == session?.userId },
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState(isDemo = repository.isDemo))

  /** Code erzeugen, mit dem [member] den Telegram-Bot verknüpft (`/start <code>`). */
  fun createLinkCode(member: Member) = launchCatching {
    val code = repository.createLinkCode(member.id)
    _linkCode.value = LinkCode(member.displayName, code)
  }

  fun dismissLinkCode() {
    _linkCode.value = null
  }

  fun addBotMember(name: String, language: String) {
    val hid = selection.selectedId.value ?: return
    if (name.isBlank()) {
      showMessage(UiText.res(R.string.setup_error_display_name))
      return
    }
    launchCatching {
      val member = repository.addBotMember(hid, name, language)
      showMessage(UiText.res(R.string.settings_member_added, member.displayName))
    }
  }

  fun signOut() = launchCatching {
    repository.signOut()
  }
}
