package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.loggedIn
import de.haushaltsapp.ui.settings.SettingsViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `Besitzer sieht Einladungscode und Bewohner`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = SettingsViewModel(repo, selection)
    val s = vm.state.value
    assertEquals("LA7Q2K", s.household?.inviteCode)
    assertTrue(s.isOwner)
    assertEquals("Moe", s.me?.displayName)
    assertEquals(listOf("Moe", "Astrid"), s.members.map { it.displayName }) // Besitzer zuerst
  }

  @Test
  fun `Telegram-Code erzeugen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = SettingsViewModel(repo, selection)
    vm.createLinkCode(vm.state.value.me!!)
    val code = vm.linkCode.value
    assertNotNull(code)
    assertTrue(code!!.code.matches(Regex("\\d{6}")))
    vm.dismissLinkCode()
    assertNull(vm.linkCode.value)
  }

  @Test
  fun `Bewohner ohne App anlegen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = SettingsViewModel(repo, selection)
    vm.addBotMember("Opa", "ar")
    val opa = vm.state.value.members.first { it.displayName == "Opa" }
    assertFalse(opa.hasApp)
    assertEquals("ar", opa.language)
  }

  @Test
  fun `Bewohnerin ist nicht Besitzerin`() = runTest {
    val (repo, selection) = loggedIn("astrid@demo.de")
    val vm = SettingsViewModel(repo, selection)
    assertFalse(vm.state.value.isOwner)
    vm.addBotMember("Opa", "de")
    assertNotNull(vm.message.value) // Fehlermeldung
    assertFalse(vm.state.value.members.any { it.displayName == "Opa" })
  }

  @Test
  fun `Abmelden`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = SettingsViewModel(repo, selection)
    vm.signOut()
    assertNull(repo.session.value)
  }
}
