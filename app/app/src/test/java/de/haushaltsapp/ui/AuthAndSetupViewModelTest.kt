package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.demoRepository
import de.haushaltsapp.ui.auth.AuthViewModel
import de.haushaltsapp.ui.common.UiText
import de.haushaltsapp.ui.setup.SetupViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AuthAndSetupViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `ungültige Eingaben werden vor dem Server abgefangen`() = runTest {
    val repo = demoRepository()
    val vm = AuthViewModel(repo)
    vm.onEmailChange("keine-mail")
    vm.onPasswordChange("123456")
    vm.submit()
    assertEquals(UiText.Res(R.string.auth_error_email), vm.message.value)
    vm.onEmailChange("moe@demo.de")
    vm.onPasswordChange("123")
    vm.submit()
    assertEquals(UiText.Res(R.string.auth_error_password), vm.message.value)
    assertNull(repo.session.value)
  }

  @Test
  fun `anmelden und Demo-Schnellanmeldung`() = runTest {
    val repo = demoRepository()
    val vm = AuthViewModel(repo)
    vm.onEmailChange("moe@demo.de")
    vm.onPasswordChange("geheim1")
    vm.submit()
    assertEquals(DemoData.USER_MOE, repo.session.value?.userId)

    repo.signOut()
    vm.demoLogin("mama@demo.de")
    assertEquals(DemoData.USER_MAMA, repo.session.value?.userId)
  }

  @Test
  fun `registrieren, Haushalt anlegen und auswählen`() = runTest {
    val repo = demoRepository(seed = false)
    val auth = AuthViewModel(repo)
    auth.toggleMode()
    auth.onEmailChange("neu@example.org")
    auth.onPasswordChange("geheim1")
    auth.submit()
    assertTrue(repo.session.value != null)

    val selection = HouseholdSelection()
    val setup = SetupViewModel(repo, selection, "de")
    setup.onHouseholdNameChange("WG Seligenthaler Str.")
    setup.submit()
    assertEquals(UiText.Res(R.string.setup_error_display_name), setup.message.value)
    setup.onDisplayNameChange("Moe")
    setup.submit()
    assertTrue(setup.state.value.done)
    assertTrue(selection.selectedId.value != null)
  }

  @Test
  fun `mit Einladungscode beitreten`() = runTest {
    val repo = demoRepository()
    repo.signUp("samir2@example.org", "geheim1")
    val selection = HouseholdSelection()
    val setup = SetupViewModel(repo, selection, "ar")
    setup.setJoinMode(true)
    setup.onInviteCodeChange("fam-3x9")
    assertEquals("FAM3X9", setup.state.value.inviteCode)
    setup.onDisplayNameChange("Samir")
    setup.submit()
    assertTrue(setup.state.value.done)
    assertEquals(DemoData.HH_FAMILY, selection.selectedId.value)
  }
}
