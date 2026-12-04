package de.haushaltsapp.data

import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.supabase.HouseholdDto
import de.haushaltsapp.data.supabase.ItemDto
import de.haushaltsapp.data.supabase.ListEntryDto
import de.haushaltsapp.data.supabase.MemberDto
import de.haushaltsapp.data.supabase.PurchaseDto
import de.haushaltsapp.data.supabase.SupabaseRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Liest echte Antworten der Supabase-API mit den DTOs und der JSON-Einstellung der App.
 * Die Dateien unter src/test/resources/supabase/ erzeugt supabase/test_api.py gegen das echte Projekt;
 * nach Schemaänderungen dort neu erzeugen und diese Tests laufen lassen.
 */
class SupabaseDtoTest {
  private val json = SupabaseRepository.JSON
  private val since2026 = Instant.parse("2026-01-01T00:00:00Z")

  private fun res(name: String): String =
    requireNotNull(javaClass.getResource("/supabase/$name.json")) { "Testdatei $name.json fehlt" }.readText()

  @Test
  fun `Haushalt aus create_household und aus der Tabelle`() {
    val created = json.decodeFromString<HouseholdDto>(res("rpc_create_household")).toModel()
    val list = json.decodeFromString<List<HouseholdDto>>(res("households")).map { it.toModel() }
    assertEquals(listOf(created.id), list.map { it.id })
    assertEquals(6, created.inviteCode.length)
    assertEquals("EUR", created.currency)
  }

  @Test
  fun `Bewohner mit und ohne App, Telegram-Code`() {
    val members = json.decodeFromString<List<MemberDto>>(res("members")).map { it.toModel() }
    assertEquals(3, members.size)
    assertEquals(MemberRole.OWNER, members.first { it.displayName == "Test A" }.role)
    val opa = members.first { it.displayName == "Opa" }
    assertNull(opa.userId)
    assertEquals("ar", opa.language)
    assertEquals(opa.id, json.decodeFromString<MemberDto>(res("rpc_add_bot_member")).toModel().id)
    assertTrue(json.decodeFromString<String>(res("rpc_create_link_code")).matches(Regex("\\d{6}")))
  }

  @Test
  fun `Artikel fix und einmalig`() {
    val items = json.decodeFromString<List<ItemDto>>(res("items")).map { it.toModel() }.associateBy { it.name }
    val milk = items.getValue("Milch")
    assertEquals(ItemKind.RECURRING, milk.kind)
    assertEquals(7, milk.intervalDays)
    assertEquals(2.0, milk.defaultQty, 0.0)
    assertEquals("l", milk.unit)
    assertNotNull("Abhaken setzt zuletzt gekauft", milk.lastBoughtAt)
    val nutella = items.getValue("Nutella")
    assertEquals(ItemKind.ONE_OFF, nutella.kind)
    assertEquals("4008400401621", nutella.barcode)
    assertTrue(items.values.all { it.createdAt.isAfter(since2026) })
  }

  @Test
  fun `Einkaufsliste mit Status, Quelle und Zeitpunkten`() {
    val entries = json.decodeFromString<List<ListEntryDto>>(res("list_entries")).map { it.toModel() }
    val milk = entries.first { it.name == "milch" }
    assertEquals(EntryStatus.DONE, milk.status)
    assertNotNull(milk.doneAt)
    assertNotNull("Trigger ordnet den Artikel zu", milk.itemId)
    val bread = entries.first { it.name == "Brot" }
    assertEquals(1.5, bread.qty, 0.0)
    assertEquals("kg", bread.unit)
    assertEquals(EntrySource.SCAN, bread.source)
    assertEquals(EntryStatus.OPEN, bread.status)
    assertTrue(entries.any { it.source == EntrySource.AUTO && it.name == "Spülmittel" })
    assertTrue(entries.all { it.createdAt.isAfter(since2026) })
  }

  @Test
  fun `Einkauf mit Betrag und Zeitpunkt, Auto-Liste zählt`() {
    val purchase = json.decodeFromString<List<PurchaseDto>>(res("purchases")).single().toModel()
    assertEquals(23.47, purchase.total, 0.001)
    assertEquals("Rewe", purchase.store)
    assertNotNull(purchase.paidBy)
    assertTrue(purchase.purchasedAt.isAfter(since2026))
    assertEquals(1, json.decodeFromString<Int>(res("rpc_refresh_auto_list")))
  }
}
