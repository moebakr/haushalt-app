package de.haushaltsapp.data

import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.ItemDraft
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.demoRepository
import de.haushaltsapp.NOW
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Prüft, dass das Demo-Repository die Regeln aus supabase/schema.sql nachbildet. */
class DemoRepositoryTest {

  @Test
  fun `jeder sieht nur seine Haushalte (RLS)`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    assertEquals(setOf("Familie", "Wohnung Astrid"), repo.households().first().map { it.name }.toSet())

    repo.signIn("astrid@demo.de", "demo123")
    assertEquals(listOf("Wohnung Astrid"), repo.households().first().map { it.name })
    assertTrue(repo.listEntries(DemoData.HH_FAMILY).first().isEmpty())

    repo.signIn("mama@demo.de", "demo123")
    assertEquals(listOf("Familie"), repo.households().first().map { it.name })
  }

  @Test
  fun `fremder Haushalt kann nicht beschrieben werden`() = runTest {
    val repo = demoRepository()
    repo.signIn("astrid@demo.de", "demo123")
    try {
      repo.addListEntry(DemoData.HH_FAMILY, "Brot")
      fail("Erwartet: RepositoryException")
    } catch (e: RepositoryException) {
      // ok
    }
  }

  @Test
  fun `ohne Anmeldung keine Daten`() = runTest {
    val repo = demoRepository()
    assertTrue(repo.households().first().isEmpty())
  }

  @Test
  fun `Eintrag wird über den Namen dem Artikel zugeordnet`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    repo.addListEntry(DemoData.HH_LANDSHUT, "klopapier")
    val entry = repo.listEntries(DemoData.HH_LANDSHUT).first().last()
    assertEquals("i-klopapier", entry.itemId)
    assertEquals("Pack", entry.unit)
    assertEquals(EntrySource.APP, entry.source)
    assertEquals(DemoData.M_MOE_LA, entry.addedBy)
  }

  @Test
  fun `Abhaken setzt zuletzt gekauft beim Artikel`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    repo.setEntryDone("e-1", true) // Milch
    val entry = repo.listEntries(DemoData.HH_LANDSHUT).first().first { it.id == "e-1" }
    assertEquals(EntryStatus.DONE, entry.status)
    assertEquals(NOW, entry.doneAt)
    assertEquals(NOW, repo.items(DemoData.HH_LANDSHUT).first().first { it.id == "i-milch" }.lastBoughtAt)

    repo.setEntryDone("e-1", false)
    val reopened = repo.listEntries(DemoData.HH_LANDSHUT).first().first { it.id == "e-1" }
    assertEquals(EntryStatus.OPEN, reopened.status)
    assertEquals(null, reopened.doneAt)
  }

  @Test
  fun `fällige fixe Artikel kommen genau einmal auf die Liste (F5)`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    // Spülmittel: Intervall 30, zuletzt vor 33 Tagen gekauft; Milch ist fällig, steht aber schon offen auf der Liste
    assertEquals(1, repo.refreshAutoList(DemoData.HH_LANDSHUT))
    val auto = repo.listEntries(DemoData.HH_LANDSHUT).first().filter { it.source == EntrySource.AUTO && it.status == EntryStatus.OPEN }
    assertEquals(setOf("Milch", "Spülmittel"), auto.map { it.name }.toSet())
    assertEquals(0, repo.refreshAutoList(DemoData.HH_LANDSHUT))
  }

  @Test
  fun `Artikelname und Barcode sind je Haushalt eindeutig`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    val draft = ItemDraft(null, "MILCH", "lebensmittel", ItemKind.ONE_OFF, null, 1.0, null, null)
    try {
      repo.saveItem(DemoData.HH_LANDSHUT, draft)
      fail("doppelter Name")
    } catch (e: RepositoryException) { /* ok */ }
    // im anderen Haushalt erlaubt
    repo.saveItem(DemoData.HH_FAMILY, draft)
    try {
      repo.saveItem(DemoData.HH_LANDSHUT, draft.copy(name = "Nutella 2", barcode = DemoData.DEMO_BARCODE))
      fail("doppelter Barcode")
    } catch (e: RepositoryException) { /* ok */ }
  }

  @Test
  fun `fixer Artikel braucht ein Intervall`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    try {
      repo.saveItem(DemoData.HH_LANDSHUT, ItemDraft(null, "Butter", "lebensmittel", ItemKind.RECURRING, null, 1.0, null, null))
      fail("Intervall fehlt")
    } catch (e: RepositoryException) { /* ok */ }
  }

  @Test
  fun `beitreten per Einladungscode`() = runTest {
    val repo = demoRepository()
    assertTrue(repo.signUp("neu@example.org", "geheim123"))
    assertTrue(repo.households().first().isEmpty())
    val household = repo.joinHousehold("fam3x9", "Oma", "ar")
    assertEquals(DemoData.HH_FAMILY, household.id)
    val me = repo.members(DemoData.HH_FAMILY).first().first { it.displayName == "Oma" }
    assertEquals("ar", me.language)
    try {
      repo.joinHousehold("XXXXXX", "Oma", "ar")
      fail("ungültiger Code")
    } catch (e: RepositoryException) { /* ok */ }
  }

  @Test
  fun `nur der Besitzer legt Bewohner ohne App an`() = runTest {
    val repo = demoRepository()
    repo.signIn("astrid@demo.de", "demo123")
    try {
      repo.addBotMember(DemoData.HH_LANDSHUT, "Opa", "de")
      fail("Astrid ist nicht Besitzerin")
    } catch (e: RepositoryException) { /* ok */ }

    repo.signIn("moe@demo.de", "demo123")
    val opa = repo.addBotMember(DemoData.HH_LANDSHUT, "Opa", "de")
    assertFalse(opa.hasApp)
  }

  @Test
  fun `Telegram-Code verknüpft den Bewohner`() = runTest {
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    val code = repo.createLinkCode(DemoData.M_MOE_LA)
    assertTrue(code.matches(Regex("\\d{6}")))
    assertTrue(repo.simulateTelegramLink(code))
    val me = repo.members(DemoData.HH_LANDSHUT).first().first { it.id == DemoData.M_MOE_LA }
    assertTrue(me.telegramLinked)
    assertFalse("Code nur einmal gültig", repo.simulateTelegramLink(code))
  }

  @Test
  fun `Codes für Bewohner ohne App erzeugt nur der Besitzer`() = runTest {
    // Gegenstück zu supabase/test_db.py T27 (Lücke bei user_id null)
    val repo = demoRepository()
    repo.signIn("moe@demo.de", "demo123")
    val opa = repo.addBotMember(DemoData.HH_LANDSHUT, "Opa", "de")
    repo.signIn("astrid@demo.de", "demo123")
    try {
      repo.createLinkCode(opa.id)
      fail("Astrid ist nicht Besitzerin")
    } catch (e: RepositoryException) { /* ok */ }
  }

  @Test
  fun `neuer Haushalt mit Besitzer und Einladungscode`() = runTest {
    val repo = demoRepository(seed = false)
    repo.signUp("a@b.de", "123456")
    val h = repo.createHousehold("WG", "Ich", "de")
    assertNotNull(h.inviteCode)
    assertEquals(6, h.inviteCode.length)
    assertEquals(listOf(h), repo.households().first())
  }
}
