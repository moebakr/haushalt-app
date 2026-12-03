package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.demoRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `ohne Anmeldung kein Haushalt`() = runTest {
    val vm = AppViewModel(demoRepository(), HouseholdSelection())
    assertFalse(vm.state.value.restoring)
    assertNull(vm.state.value.session)
    assertTrue(vm.state.value.isDemo)
  }

  @Test
  fun `Moe hat zwei Haushalte und kann wechseln (UC8)`() = runTest {
    val repo = demoRepository()
    val selection = HouseholdSelection()
    val vm = AppViewModel(repo, selection)
    repo.signIn("moe@demo.de", "demo123")

    assertEquals(2, vm.state.value.households?.size)
    // Auswahl wird automatisch gesetzt
    assertEquals(vm.state.value.selected?.id, selection.selectedId.value)

    vm.selectHousehold(DemoData.HH_FAMILY)
    assertEquals("Familie", vm.state.value.selected?.name)
    vm.selectHousehold(DemoData.HH_LANDSHUT)
    assertEquals("Wohnung Astrid", vm.state.value.selected?.name)
  }

  @Test
  fun `gespeicherte fremde Auswahl wird korrigiert`() = runTest {
    val repo = demoRepository()
    val selection = HouseholdSelection(DemoData.HH_FAMILY) // z. B. vom vorherigen Nutzer
    val vm = AppViewModel(repo, selection)
    repo.signIn("astrid@demo.de", "demo123")
    assertEquals(DemoData.HH_LANDSHUT, vm.state.value.selected?.id)
    assertEquals(DemoData.HH_LANDSHUT, selection.selectedId.value)
  }

  @Test
  fun `abmelden`() = runTest {
    val repo = demoRepository()
    val vm = AppViewModel(repo, HouseholdSelection())
    repo.signIn("moe@demo.de", "demo123")
    vm.signOut()
    assertNull(vm.state.value.session)
  }
}
