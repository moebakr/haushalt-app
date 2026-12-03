package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.NOW
import de.haushaltsapp.R
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.loggedIn
import de.haushaltsapp.ui.common.UiText
import de.haushaltsapp.ui.items.ItemEditViewModel
import de.haushaltsapp.ui.items.ItemFilter
import de.haushaltsapp.ui.items.ItemsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ItemsViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `überfällige fixe Artikel stehen oben`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemsViewModel(repo, selection, clock = { NOW })
    val rows = vm.state.value.rows
    assertEquals("Spülmittel", rows.first().item.name)
    assertEquals(-3L, rows.first().dueInDays)
    assertNull(rows.first { it.item.name == "Bananen" }.dueInDays)
    assertTrue(rows.first { it.item.name == "Milch" }.onList)
  }

  @Test
  fun `Filter fix und einmalig`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemsViewModel(repo, selection, clock = { NOW })
    vm.setFilter(ItemFilter.RECURRING)
    assertTrue(vm.state.value.rows.all { it.item.kind == ItemKind.RECURRING })
    vm.setFilter(ItemFilter.ONE_OFF)
    assertEquals(setOf("Bananen", "Nutella"), vm.state.value.rows.map { it.item.name }.toSet())
  }

  @Test
  fun `Artikel auf die Liste setzen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemsViewModel(repo, selection, clock = { NOW })
    val kaffee = vm.state.value.rows.first { it.item.name == "Kaffee" }
    assertFalse(kaffee.onList)
    vm.addToList(kaffee.item)
    assertTrue(vm.state.value.rows.first { it.item.name == "Kaffee" }.onList)
    assertEquals(UiText.Res(R.string.items_added_to_list, listOf("Kaffee")), vm.message.value)
  }

  @Test
  fun `Pflichtfelder werden geprüft`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemEditViewModel(repo, selection, itemId = null)
    vm.save()
    assertTrue(vm.state.value.nameError)

    vm.onNameChange("Butter")
    vm.onKindChange(ItemKind.RECURRING)
    vm.onIntervalChange("0")
    vm.save()
    assertTrue(vm.state.value.intervalError)
    assertFalse(vm.state.value.saved)

    vm.onIntervalChange("10")
    vm.onQtyChange("abc")
    vm.save()
    assertTrue(vm.state.value.qtyError)
  }

  @Test
  fun `neuer fixer Artikel wird gespeichert`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemEditViewModel(repo, selection, itemId = null)
    vm.onNameChange("Butter")
    vm.onKindChange(ItemKind.RECURRING)
    vm.onIntervalChange("10")
    vm.onQtyChange("2")
    vm.onUnitChange("Stk")
    vm.onCategoryChange("lebensmittel")
    vm.save()

    assertTrue(vm.state.value.saved)
    val butter = repo.items(DemoData.HH_LANDSHUT).first().first { it.name == "Butter" }
    assertEquals(ItemKind.RECURRING, butter.kind)
    assertEquals(10, butter.intervalDays)
    assertEquals(2.0, butter.defaultQty, 0.0)
    assertEquals("Stk", butter.unit)
  }

  @Test
  fun `vom Scanner vorbelegt und gleich auf die Liste`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemEditViewModel(
      repo, selection, itemId = null,
      prefillName = "Haferdrink", prefillBarcode = "4000000000001", prefillCategory = "getraenke",
    )
    assertTrue(vm.state.value.addToList)
    vm.save()
    assertTrue(vm.state.value.saved)
    val entry = repo.listEntries(DemoData.HH_LANDSHUT).first().first { it.name == "Haferdrink" }
    assertEquals(EntrySource.SCAN, entry.source)
    assertEquals("4000000000001", repo.items(DemoData.HH_LANDSHUT).first().first { it.name == "Haferdrink" }.barcode)
  }

  @Test
  fun `bestehenden Artikel laden, ändern und löschen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ItemEditViewModel(repo, selection, itemId = "i-kaffee")
    assertFalse(vm.state.value.loading)
    assertEquals("Kaffee", vm.state.value.name)
    assertEquals("14", vm.state.value.intervalDays)

    vm.onIntervalChange("7")
    vm.save()
    assertEquals(7, repo.items(DemoData.HH_LANDSHUT).first().first { it.id == "i-kaffee" }.intervalDays)

    val vm2 = ItemEditViewModel(repo, selection, itemId = "i-kaffee")
    vm2.delete()
    assertTrue(vm2.state.value.deleted)
    assertTrue(repo.items(DemoData.HH_LANDSHUT).first().none { it.id == "i-kaffee" })
  }
}
