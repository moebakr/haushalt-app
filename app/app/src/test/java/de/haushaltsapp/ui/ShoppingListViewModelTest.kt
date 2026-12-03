package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.R
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.loggedIn
import de.haushaltsapp.ui.common.UiText
import de.haushaltsapp.ui.list.ShoppingListViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ShoppingListViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `zeigt offene Einträge und ergänzt fällige fixe Artikel automatisch`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)

    val state = vm.state.value
    assertFalse(state.loading)
    val openNames = state.open.map { it.entry.name }
    assertTrue("Spülmittel" in openNames) // automatisch (F5)
    assertTrue(openNames.containsAll(listOf("Milch", "Brot", "Bananen", "Nutella")))
    assertEquals(listOf("Kaffee"), state.done.map { it.entry.name })
    assertEquals(UiText.Res(R.string.list_auto_added, listOf(1)), vm.message.value)
    // "Wer hat's eingetragen" wird aufgelöst
    assertEquals("Astrid", state.open.first { it.entry.name == "Bananen" }.addedByName)
  }

  @Test
  fun `Schnell-Hinzufügen zerlegt Menge und Einheit`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    vm.onInputChange("3 kg Kartoffeln")
    vm.addFromInput()

    val entry = vm.state.value.open.first { it.entry.name == "Kartoffeln" }.entry
    assertEquals(3.0, entry.qty, 0.0)
    assertEquals("kg", entry.unit)
    assertEquals(EntrySource.APP, entry.source)
    assertEquals("", vm.state.value.input)
  }

  @Test
  fun `ein Tap hakt ab und wieder auf`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    val brot = vm.state.value.open.first { it.entry.name == "Brot" }.entry

    vm.toggleDone(brot)
    assertTrue(vm.state.value.done.any { it.entry.id == brot.id })
    assertFalse(vm.state.value.open.any { it.entry.id == brot.id })

    val done = vm.state.value.done.first { it.entry.id == brot.id }.entry
    assertEquals(EntryStatus.DONE, done.status)
    vm.toggleDone(done)
    assertTrue(vm.state.value.open.any { it.entry.id == brot.id })
  }

  @Test
  fun `Löschen mit Rückgängig`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    val bananen = vm.state.value.open.first { it.entry.name == "Bananen" }.entry

    vm.delete(bananen)
    assertFalse(vm.state.value.open.any { it.entry.name == "Bananen" })
    assertEquals(bananen, vm.undoable.value)

    vm.undoDelete()
    assertNull(vm.undoable.value)
    assertTrue(vm.state.value.open.any { it.entry.name == "Bananen" })
  }

  @Test
  fun `Vorschläge aus dem Artikelstamm ohne schon offene Einträge`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    vm.onInputChange("kaf")
    assertEquals(listOf("Kaffee"), vm.state.value.suggestions.map { it.name })
    vm.onInputChange("milch") // Milch steht schon offen auf der Liste
    assertTrue(vm.state.value.suggestions.isEmpty())

    vm.onInputChange("kaf")
    vm.addSuggestion(vm.state.value.suggestions.first())
    val kaffee = vm.state.value.open.first { it.entry.name == "Kaffee" }.entry
    assertEquals("i-kaffee", kaffee.itemId)
  }

  @Test
  fun `Haushalt wechseln zeigt die andere Liste`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    selection.select(DemoData.HH_FAMILY)
    val names = vm.state.value.open.map { it.entry.name }
    assertTrue(names.containsAll(listOf("أرز", "زيت زيتون", "طماطم")))
    assertFalse("Milch" in names)
    assertEquals(DemoData.HH_FAMILY, vm.state.value.householdId)
  }

  @Test
  fun `Änderungen anderer Bewohner kommen live an (F4)`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    // simuliert den Bot bzw. ein anderes Gerät, das in dasselbe Repository schreibt
    repo.addListEntry(DemoData.HH_LANDSHUT, "Eier", 10.0, null, EntrySource.BOT)
    assertTrue(vm.state.value.open.any { it.entry.name == "Eier" && it.entry.source == EntrySource.BOT })
  }

  @Test
  fun `Aufräumen entfernt erledigte Einträge`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ShoppingListViewModel(repo, selection)
    vm.clearDone()
    assertTrue(vm.state.value.done.isEmpty())
  }
}
