package de.haushaltsapp.data

import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemDraft
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.Purchase
import de.haushaltsapp.data.model.PurchaseDraft
import de.haushaltsapp.data.model.UserSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Einzige Schnittstelle der ViewModels zu den Daten.
 * Implementierungen: [de.haushaltsapp.data.demo.DemoRepository] (im Speicher) und
 * [de.haushaltsapp.data.supabase.SupabaseRepository] (Backend, Realtime).
 *
 * Alle Flows liefern den aktuellen Stand und danach jede Änderung (auch von anderen Geräten bzw. vom Bot).
 * Fehler werden als Exception geworfen; die ViewModels zeigen sie an.
 */
interface HouseholdRepository {
  /** true im Demo-Modus (kein Backend konfiguriert). */
  val isDemo: Boolean

  /** null = nicht angemeldet. */
  val session: StateFlow<UserSession?>

  /** true, solange beim Start eine gespeicherte Sitzung noch geladen wird. */
  val sessionRestoring: StateFlow<Boolean>

  suspend fun signIn(email: String, password: String)

  /** @return true, wenn direkt eine Sitzung besteht; false, wenn erst die E-Mail bestätigt werden muss. */
  suspend fun signUp(email: String, password: String): Boolean

  suspend fun signOut()

  // ---------- Haushalte und Bewohner (F1) ----------

  /** Haushalte, in denen der angemeldete Nutzer Bewohner ist. */
  fun households(): Flow<List<Household>>

  suspend fun createHousehold(name: String, displayName: String, language: String): Household

  suspend fun joinHousehold(inviteCode: String, displayName: String, language: String): Household

  suspend fun updateBudget(householdId: String, monthlyBudget: Double?)

  fun members(householdId: String): Flow<List<Member>>

  /** Bewohner ohne App anlegen (nur Besitzer), meldet sich über den Telegram-Bot. */
  suspend fun addBotMember(householdId: String, displayName: String, language: String): Member

  /** 6-stelliger Code für `/start <code>` im Telegram-Bot. */
  suspend fun createLinkCode(memberId: String): String

  // ---------- Artikelstamm (F2, F3) ----------

  fun items(householdId: String): Flow<List<Item>>

  suspend fun saveItem(householdId: String, draft: ItemDraft): Item

  suspend fun deleteItem(itemId: String)

  // ---------- Einkaufsliste (F4, F5) ----------

  fun listEntries(householdId: String): Flow<List<ListEntry>>

  suspend fun addListEntry(
    householdId: String,
    name: String,
    qty: Double = 1.0,
    unit: String? = null,
    source: EntrySource = EntrySource.APP,
    itemId: String? = null,
  )

  suspend fun setEntryDone(entry: ListEntry, done: Boolean)

  suspend fun deleteEntry(entry: ListEntry)

  /** Fällige fixe Artikel auf die Liste setzen. @return Anzahl neuer Einträge */
  suspend fun refreshAutoList(householdId: String): Int

  // ---------- Einkäufe und Finanzen (F7, F8) ----------

  fun purchases(householdId: String): Flow<List<Purchase>>

  suspend fun addPurchase(householdId: String, draft: PurchaseDraft)
}
