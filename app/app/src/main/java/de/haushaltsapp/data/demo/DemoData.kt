package de.haushaltsapp.data.demo

import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.model.Purchase
import java.time.Instant

/** Kompletter Datenstand des Demo-Modus (unveränderlich, wird bei jeder Änderung ersetzt). */
data class DemoDb(
  val households: List<Household> = emptyList(),
  val members: List<Member> = emptyList(),
  val items: List<Item> = emptyList(),
  val entries: List<ListEntry> = emptyList(),
  val purchases: List<Purchase> = emptyList(),
  val linkCodes: Map<String, String> = emptyMap(), // Code -> memberId
)

/**
 * Demo-Daten: zwei Haushalte, fünf Personen.
 * - Haushalt "Wohnung Astrid": Moe (Besitzer) und Astrid
 * - Haushalt "Familie": Moe (Besitzer), Mama (Oberfläche Arabisch) und Samir
 * Anmelden mit moe@demo.de, astrid@demo.de, mama@demo.de oder samir@demo.de (beliebiges Passwort ab 6 Zeichen).
 * Alle Zeitpunkte sind relativ zu "jetzt", damit fixe Artikel realistisch fällig werden.
 */
object DemoData {
  const val HH_LANDSHUT = "hh-landshut"
  const val HH_FAMILY = "hh-familie"

  const val USER_MOE = "u-moe"
  const val USER_ASTRID = "u-astrid"
  const val USER_MAMA = "u-mama"
  const val USER_SAMIR = "u-samir"

  const val M_MOE_LA = "m-moe-la"
  const val M_ASTRID = "m-astrid"
  const val M_MOE_FAM = "m-moe-fam"
  const val M_MAMA = "m-mama"
  const val M_SAMIR = "m-samir"

  /** E-Mail -> userId der Demo-Konten */
  val accounts: Map<String, String> = mapOf(
    "moe@demo.de" to USER_MOE,
    "astrid@demo.de" to USER_ASTRID,
    "mama@demo.de" to USER_MAMA,
    "samir@demo.de" to USER_SAMIR,
  )

  /** Barcode eines realen Produkts, damit Open Food Facts im Demo etwas findet. */
  const val DEMO_BARCODE = "3017620422003"

  fun create(now: Instant): DemoDb {
    fun daysAgo(d: Double): Instant = now.minusSeconds((d * 86_400).toLong())
    fun hoursAgo(h: Double): Instant = now.minusSeconds((h * 3_600).toLong())

    val households = listOf(
      Household(HH_LANDSHUT, "Wohnung Astrid", "LA7Q2K", monthlyBudget = 400.0),
      Household(HH_FAMILY, "Familie", "FAM3X9", monthlyBudget = 650.0),
    )

    val members = listOf(
      Member(M_MOE_LA, HH_LANDSHUT, USER_MOE, "Moe", "de", MemberRole.OWNER),
      Member(M_ASTRID, HH_LANDSHUT, USER_ASTRID, "Astrid", "de", MemberRole.MEMBER, telegramLinked = true),
      Member(M_MOE_FAM, HH_FAMILY, USER_MOE, "Moe", "de", MemberRole.OWNER),
      Member(M_MAMA, HH_FAMILY, USER_MAMA, "Mama", "ar", MemberRole.MEMBER, telegramLinked = true),
      Member(M_SAMIR, HH_FAMILY, USER_SAMIR, "Samir", "de", MemberRole.MEMBER),
    )

    val items = listOf(
      // Landshut
      Item("i-milch", HH_LANDSHUT, "Milch", Categories.FOOD, ItemKind.RECURRING, 5, 2.0, "l",
        lastPrice = 1.09, lastBoughtAt = daysAgo(6.0), createdAt = daysAgo(60.0)),
      Item("i-klopapier", HH_LANDSHUT, "Klopapier", Categories.DRUGSTORE, ItemKind.RECURRING, 21, 1.0, "Pack",
        lastPrice = 3.95, lastBoughtAt = daysAgo(10.0), createdAt = daysAgo(60.0)),
      Item("i-spuelmittel", HH_LANDSHUT, "Spülmittel", Categories.HOUSEHOLD, ItemKind.RECURRING, 30, 1.0, null,
        lastPrice = 1.45, lastBoughtAt = daysAgo(33.0), createdAt = daysAgo(60.0)),
      Item("i-kaffee", HH_LANDSHUT, "Kaffee", Categories.DRINKS, ItemKind.RECURRING, 14, 1.0, "Pack",
        lastPrice = 6.99, lastBoughtAt = daysAgo(3.0), createdAt = daysAgo(60.0)),
      Item("i-bananen", HH_LANDSHUT, "Bananen", Categories.PRODUCE, ItemKind.ONE_OFF, null, 1.0, "kg",
        createdAt = daysAgo(20.0)),
      Item("i-nutella", HH_LANDSHUT, "Nutella", Categories.FOOD, ItemKind.ONE_OFF, null, 1.0, null,
        barcode = DEMO_BARCODE, lastPrice = 4.49, createdAt = daysAgo(15.0)),
      // Familie (Artikelnamen teils auf Arabisch, wie Mama sie per Bot schreibt)
      Item("i-reis", HH_FAMILY, "أرز", Categories.FOOD, ItemKind.RECURRING, 14, 2.0, "kg",
        lastPrice = 2.49, lastBoughtAt = daysAgo(16.0), createdAt = daysAgo(90.0)),
      Item("i-oel", HH_FAMILY, "زيت زيتون", Categories.FOOD, ItemKind.RECURRING, 30, 1.0, "l",
        lastPrice = 8.99, lastBoughtAt = daysAgo(12.0), createdAt = daysAgo(90.0)),
      Item("i-fladenbrot", HH_FAMILY, "خبز عربي", Categories.FOOD, ItemKind.RECURRING, 3, 1.0, "Pack",
        lastPrice = 1.29, lastBoughtAt = daysAgo(1.0), createdAt = daysAgo(90.0)),
      Item("i-tee", HH_FAMILY, "شاي", Categories.DRINKS, ItemKind.RECURRING, 20, 1.0, "Pack",
        lastPrice = 3.49, lastBoughtAt = daysAgo(8.0), createdAt = daysAgo(90.0)),
      Item("i-hummus", HH_FAMILY, "حمص", Categories.FOOD, ItemKind.ONE_OFF, null, 2.0, "Dose",
        createdAt = daysAgo(30.0)),
      Item("i-waschmittel", HH_FAMILY, "Waschmittel", Categories.DRUGSTORE, ItemKind.RECURRING, 28, 1.0, null,
        lastPrice = 5.95, lastBoughtAt = daysAgo(29.0), createdAt = daysAgo(90.0)),
      Item("i-tomaten", HH_FAMILY, "طماطم", Categories.PRODUCE, ItemKind.ONE_OFF, null, 1.0, "kg",
        createdAt = daysAgo(30.0)),
    )

    val entries = listOf(
      // Landshut
      ListEntry("e-1", HH_LANDSHUT, "i-milch", "Milch", 2.0, "l", source = EntrySource.AUTO,
        createdAt = hoursAgo(20.0)),
      ListEntry("e-2", HH_LANDSHUT, null, "Brot", note = "Vollkorn", source = EntrySource.BOT,
        addedBy = M_ASTRID, createdAt = hoursAgo(3.0)),
      ListEntry("e-3", HH_LANDSHUT, "i-bananen", "Bananen", 1.0, "kg", source = EntrySource.APP,
        addedBy = M_ASTRID, createdAt = hoursAgo(2.0)),
      ListEntry("e-4", HH_LANDSHUT, "i-nutella", "Nutella", source = EntrySource.SCAN,
        addedBy = M_MOE_LA, createdAt = hoursAgo(1.0)),
      ListEntry("e-5", HH_LANDSHUT, "i-kaffee", "Kaffee", source = EntrySource.AUTO, status = EntryStatus.DONE,
        createdAt = daysAgo(4.0), doneAt = daysAgo(3.0), doneBy = M_MOE_LA),
      // Familie
      ListEntry("e-6", HH_FAMILY, "i-reis", "أرز", 2.0, "kg", source = EntrySource.BOT,
        addedBy = M_MAMA, createdAt = hoursAgo(5.0)),
      ListEntry("e-7", HH_FAMILY, "i-oel", "زيت زيتون", 1.0, "l", source = EntrySource.BOT,
        addedBy = M_MAMA, createdAt = hoursAgo(5.0)),
      ListEntry("e-8", HH_FAMILY, "i-tomaten", "طماطم", 1.0, "kg", source = EntrySource.APP,
        addedBy = M_SAMIR, createdAt = hoursAgo(4.0)),
      ListEntry("e-9", HH_FAMILY, "i-waschmittel", "Waschmittel", source = EntrySource.AUTO,
        createdAt = hoursAgo(12.0)),
      ListEntry("e-10", HH_FAMILY, "i-fladenbrot", "خبز عربي", source = EntrySource.BOT, status = EntryStatus.DONE,
        addedBy = M_MAMA, createdAt = daysAgo(2.0), doneAt = daysAgo(1.0), doneBy = M_SAMIR),
    )

    val purchases = listOf(
      Purchase("p-1", HH_LANDSHUT, M_MOE_LA, "REWE", 54.30, Categories.FOOD, daysAgo(2.0)),
      Purchase("p-2", HH_LANDSHUT, M_ASTRID, "dm", 18.75, Categories.DRUGSTORE, daysAgo(5.0)),
      Purchase("p-3", HH_LANDSHUT, M_ASTRID, "Wochenmarkt", 12.40, Categories.PRODUCE, daysAgo(9.0)),
      Purchase("p-4", HH_LANDSHUT, M_MOE_LA, "Aldi", 41.10, Categories.FOOD, daysAgo(33.0)),
      Purchase("p-5", HH_LANDSHUT, M_MOE_LA, "Getränke Hoffmann", 23.90, Categories.DRINKS, daysAgo(38.0)),
      Purchase("p-6", HH_LANDSHUT, M_ASTRID, "REWE", 67.20, Categories.FOOD, daysAgo(45.0)),
      Purchase("p-7", HH_FAMILY, M_SAMIR, "Kaufland", 88.60, Categories.FOOD, daysAgo(1.0)),
      Purchase("p-8", HH_FAMILY, M_MAMA, "Orient-Markt", 36.80, Categories.FOOD, daysAgo(4.0),
        source = "bot"),
      Purchase("p-9", HH_FAMILY, M_MOE_FAM, "dm", 22.15, Categories.DRUGSTORE, daysAgo(8.0)),
      Purchase("p-10", HH_FAMILY, M_SAMIR, "Bauhaus", 49.00, Categories.HOUSEHOLD, daysAgo(14.0)),
      Purchase("p-11", HH_FAMILY, M_MAMA, "Orient-Markt", 41.30, Categories.FOOD, daysAgo(34.0)),
      Purchase("p-12", HH_FAMILY, M_SAMIR, "Kaufland", 102.45, Categories.FOOD, daysAgo(40.0)),
    )

    return DemoDb(households, members, items, entries, purchases)
  }
}
