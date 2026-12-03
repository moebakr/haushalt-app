package de.haushaltsapp.domain

import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.Purchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

class FinanceCalculatorTest {
  private val members = listOf(
    Member("m1", "h", "u1", "Moe"),
    Member("m2", "h", "u2", "Astrid"),
  )

  private fun purchase(id: String, paidBy: String?, total: Double, category: String, date: String) =
    Purchase(id, "h", paidBy, null, total, category, Instant.parse(date))

  private val purchases = listOf(
    purchase("p1", "m1", 50.0, "lebensmittel", "2026-12-02T10:00:00Z"),
    purchase("p2", "m2", 20.0, "drogerie", "2026-12-05T10:00:00Z"),
    purchase("p3", "m2", 30.0, "lebensmittel", "2026-12-20T10:00:00Z"),
    purchase("p4", "m1", 99.0, "lebensmittel", "2026-11-28T10:00:00Z"),
  )

  @Test
  fun `summiert nur den gewählten Monat`() {
    val s = FinanceCalculator.summarize(purchases, members, YearMonth.of(2026, 12), 200.0, ZoneOffset.UTC)
    assertEquals(100.0, s.total, 0.001)
    assertEquals(99.0, s.previousMonthTotal, 0.001)
    assertEquals(3, s.purchases.size)
    assertEquals("p3", s.purchases.first().id) // neueste zuerst
  }

  @Test
  fun `Aufteilung nach Kategorie und Bewohner`() {
    val s = FinanceCalculator.summarize(purchases, members, YearMonth.of(2026, 12), null, ZoneOffset.UTC)
    assertEquals(listOf("lebensmittel" to 80.0, "drogerie" to 20.0), s.byCategory.map { it.key to it.amount })
    assertEquals(listOf("Astrid" to 50.0, "Moe" to 50.0).toSet(), s.byMember.map { it.label to it.amount }.toSet())
  }

  @Test
  fun `Budget verbraucht und Rest`() {
    val s = FinanceCalculator.summarize(purchases, members, YearMonth.of(2026, 12), 80.0, ZoneOffset.UTC)
    assertEquals(1.25, s.budgetUsed!!, 0.001)
    assertEquals(-20.0, s.remaining!!, 0.001)
    val noBudget = FinanceCalculator.summarize(purchases, members, YearMonth.of(2026, 12), null, ZoneOffset.UTC)
    assertNull(noBudget.budgetUsed)
  }
}
