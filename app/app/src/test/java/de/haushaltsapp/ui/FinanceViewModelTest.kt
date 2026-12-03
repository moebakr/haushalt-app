package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.NOW
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.loggedIn
import de.haushaltsapp.ui.finance.FinanceViewModel
import de.haushaltsapp.ui.finance.PurchaseViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset

class FinanceViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  @Test
  fun `Monatsübersicht mit Budget`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = FinanceViewModel(repo, selection, ZoneOffset.UTC, clock = { NOW })
    val s = vm.state.value.summary!!
    assertEquals(YearMonth.of(2026, 12), s.month)
    assertEquals(54.30 + 18.75 + 12.40, s.total, 0.001)
    assertEquals(41.10 + 23.90, s.previousMonthTotal, 0.001)
    assertEquals(400.0, s.budget!!, 0.0)
    assertTrue(vm.state.value.isOwner)
    assertEquals(setOf("Moe", "Astrid"), s.byMember.map { it.label }.toSet())
  }

  @Test
  fun `Monat wechseln`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = FinanceViewModel(repo, selection, ZoneOffset.UTC, clock = { NOW })
    vm.previousMonth()
    assertEquals(YearMonth.of(2026, 11), vm.state.value.summary!!.month)
    assertEquals(41.10 + 23.90, vm.state.value.summary!!.total, 0.001)
    vm.nextMonth()
    vm.nextMonth()
    assertEquals(0.0, vm.state.value.summary!!.total, 0.0)
  }

  @Test
  fun `Budget ändern nur als Besitzer`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = FinanceViewModel(repo, selection, ZoneOffset.UTC, clock = { NOW })
    vm.setBudget("500,50")
    assertEquals(500.5, vm.state.value.summary!!.budget!!, 0.001)
    vm.setBudget("")
    assertEquals(null, vm.state.value.summary!!.budget)

    val (repo2, selection2) = loggedIn("astrid@demo.de")
    val vm2 = FinanceViewModel(repo2, selection2, ZoneOffset.UTC, clock = { NOW })
    assertFalse(vm2.state.value.isOwner)
    vm2.setBudget("100")
    assertEquals(400.0, vm2.state.value.summary!!.budget!!, 0.0) // abgelehnt
  }

  @Test
  fun `Einkauf erfassen erscheint in der Übersicht`() = runTest {
    val (repo, selection) = loggedIn()
    val finance = FinanceViewModel(repo, selection, ZoneOffset.UTC, clock = { NOW })
    val before = finance.state.value.summary!!.total

    val purchase = PurchaseViewModel(repo, selection, clock = { NOW }, zone = ZoneOffset.UTC)
    assertEquals(DemoData.M_MOE_LA, purchase.state.value.paidBy) // Standard: ich
    purchase.onTotalChange("abc")
    purchase.save()
    assertTrue(purchase.state.value.totalError)

    purchase.onTotalChange("23,45")
    purchase.onStoreChange("Edeka")
    purchase.onPaidByChange(DemoData.M_ASTRID)
    purchase.save()
    assertTrue(purchase.state.value.saved)

    assertEquals(before + 23.45, finance.state.value.summary!!.total, 0.001)
    val saved = repo.purchases(DemoData.HH_LANDSHUT).first().first { it.store == "Edeka" }
    assertEquals(DemoData.M_ASTRID, saved.paidBy)
  }
}
