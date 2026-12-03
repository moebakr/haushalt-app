package de.haushaltsapp.domain

import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.Purchase
import java.time.YearMonth
import java.time.ZoneId

data class AmountShare(val key: String, val label: String, val amount: Double)

data class FinanceSummary(
  val month: YearMonth,
  val total: Double,
  val budget: Double?,
  val previousMonthTotal: Double,
  val byCategory: List<AmountShare>,
  val byMember: List<AmountShare>,
  val purchases: List<Purchase>,
) {
  /** Anteil des Budgets (0..n), null ohne Budget. */
  val budgetUsed: Double? get() = budget?.takeIf { it > 0 }?.let { total / it }
  val remaining: Double? get() = budget?.let { it - total }
}

/** Finanzübersicht (F8): Ausgaben eines Monats je Kategorie und Bewohner, wie die View monthly_spending. */
object FinanceCalculator {
  fun summarize(
    purchases: List<Purchase>,
    members: List<Member>,
    month: YearMonth,
    budget: Double?,
    zone: ZoneId,
    unknownMemberLabel: String = "?",
  ): FinanceSummary {
    fun monthOf(p: Purchase) = YearMonth.from(p.purchasedAt.atZone(zone))
    val inMonth = purchases.filter { monthOf(it) == month }.sortedByDescending { it.purchasedAt }
    val previous = purchases.filter { monthOf(it) == month.minusMonths(1) }.sumOf { it.total }
    val names = members.associate { it.id to it.displayName }

    val byCategory = inMonth.groupBy { it.category }
      .map { (cat, list) -> AmountShare(cat, cat, list.sumOf { it.total }) }
      .sortedByDescending { it.amount }
    val byMember = inMonth.groupBy { it.paidBy ?: "" }
      .map { (id, list) -> AmountShare(id, names[id] ?: unknownMemberLabel, list.sumOf { it.total }) }
      .sortedByDescending { it.amount }

    return FinanceSummary(
      month = month,
      total = inMonth.sumOf { it.total },
      budget = budget,
      previousMonthTotal = previous,
      byCategory = byCategory,
      byMember = byMember,
      purchases = inMonth,
    )
  }
}
