package de.haushaltsapp.data.demo

import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.RepositoryException
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemDraft
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.model.Purchase
import de.haushaltsapp.data.model.PurchaseDraft
import de.haushaltsapp.data.model.UserSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Repository im Speicher für den Demo-Modus und für Tests.
 * Bildet die Regeln aus supabase/schema.sql nach (RLS: nur eigene Haushalte, Trigger beim Abhaken,
 * Zuordnung Eintrag -> Artikel über den Namen, refresh_auto_list).
 *
 * @param clock aktuelle Zeit (in Tests fest)
 * @param latencyMs künstliche Verzögerung je Schreibzugriff, damit Ladezustände sichtbar werden
 * @param seed Demo-Daten laden; false = leere Datenbank
 */
class DemoRepository(
  private val clock: () -> Instant = { Instant.now() },
  private val latencyMs: Long = 0,
  seed: Boolean = true,
) : HouseholdRepository {

  override val isDemo: Boolean = true

  private val _session = MutableStateFlow<UserSession?>(null)
  override val session: StateFlow<UserSession?> = _session.asStateFlow()
  override val sessionRestoring: StateFlow<Boolean> = MutableStateFlow(false)

  private val db = MutableStateFlow(if (seed) DemoData.create(clock()) else DemoDb())
  private val accounts = DemoData.accounts.toMutableMap()
  private val ids = AtomicLong(1000)

  private fun newId(prefix: String) = "$prefix-${ids.incrementAndGet()}"

  private suspend fun pause() {
    if (latencyMs > 0) delay(latencyMs)
  }

  private fun requireUser(): UserSession =
    _session.value ?: throw RepositoryException("Nicht angemeldet")

  /** Eigener Bewohner-Eintrag im Haushalt; entspricht private.is_member(). */
  private fun DemoDb.me(householdId: String): Member {
    val user = requireUser()
    return members.firstOrNull { it.householdId == householdId && it.userId == user.userId }
      ?: throw RepositoryException("Kein Zugriff auf diesen Haushalt")
  }

  private fun DemoDb.requireOwner(householdId: String): Member {
    val me = me(householdId)
    if (me.role != MemberRole.OWNER) throw RepositoryException("Nur der Besitzer darf das")
    return me
  }

  /** Haushalts-IDs, in denen der aktuelle Nutzer Bewohner ist. */
  private fun DemoDb.visibleHouseholdIds(user: UserSession?): Set<String> =
    if (user == null) emptySet()
    else members.filter { it.userId == user.userId }.map { it.householdId }.toSet()

  /** Liest nur, wenn der Nutzer Bewohner ist (sonst leer, wie RLS). */
  private fun <T> visible(householdId: String, select: (DemoDb) -> List<T>): Flow<List<T>> =
    combine(_session, db) { user, d ->
      if (householdId in d.visibleHouseholdIds(user)) select(d) else emptyList()
    }.distinctUntilChanged()

  // ---------------- Auth ----------------

  override suspend fun signIn(email: String, password: String) {
    pause()
    val mail = email.trim().lowercase()
    if (!mail.contains('@')) throw RepositoryException("Ungültige E-Mail-Adresse")
    if (password.length < 6) throw RepositoryException("Passwort zu kurz (mindestens 6 Zeichen)")
    val userId = accounts[mail] ?: throw RepositoryException("Unbekanntes Konto – bitte registrieren")
    _session.value = UserSession(userId, mail)
  }

  override suspend fun signUp(email: String, password: String): Boolean {
    pause()
    val mail = email.trim().lowercase()
    if (!mail.contains('@')) throw RepositoryException("Ungültige E-Mail-Adresse")
    if (password.length < 6) throw RepositoryException("Passwort zu kurz (mindestens 6 Zeichen)")
    if (mail in accounts) throw RepositoryException("Konto existiert bereits")
    val userId = newId("u")
    accounts[mail] = userId
    _session.value = UserSession(userId, mail)
    return true
  }

  override suspend fun signOut() {
    _session.value = null
  }

  // ---------------- Haushalte ----------------

  override fun households(): Flow<List<Household>> =
    combine(_session, db) { user, d ->
      val ids = d.visibleHouseholdIds(user)
      d.households.filter { it.id in ids }.sortedBy { it.name.lowercase() }
    }.distinctUntilChanged()

  override suspend fun createHousehold(name: String, displayName: String, language: String): Household {
    pause()
    val user = requireUser()
    val cleanName = name.trim()
    if (cleanName.isEmpty() || cleanName.length > 60) throw RepositoryException("Name 1–60 Zeichen")
    val household = Household(newId("hh"), cleanName, randomInviteCode())
    val owner = Member(newId("m"), household.id, user.userId, displayName.trim().ifEmpty { "Ich" },
      language, MemberRole.OWNER)
    db.update { it.copy(households = it.households + household, members = it.members + owner) }
    return household
  }

  override suspend fun joinHousehold(inviteCode: String, displayName: String, language: String): Household {
    pause()
    val user = requireUser()
    val code = inviteCode.trim().uppercase()
    val household = db.value.households.firstOrNull { it.inviteCode == code }
      ?: throw RepositoryException("Ungültiger Einladungscode")
    db.update { d ->
      if (d.members.any { it.householdId == household.id && it.userId == user.userId }) d
      else d.copy(members = d.members + Member(newId("m"), household.id, user.userId,
        displayName.trim().ifEmpty { "Ich" }, language))
    }
    return household
  }

  override suspend fun updateBudget(householdId: String, monthlyBudget: Double?) {
    pause()
    db.value.requireOwner(householdId)
    if (monthlyBudget != null && monthlyBudget < 0) throw RepositoryException("Budget darf nicht negativ sein")
    db.update { d ->
      d.copy(households = d.households.map { if (it.id == householdId) it.copy(monthlyBudget = monthlyBudget) else it })
    }
  }

  override fun members(householdId: String): Flow<List<Member>> =
    visible(householdId) { d -> d.members.filter { it.householdId == householdId } }

  override suspend fun addBotMember(householdId: String, displayName: String, language: String): Member {
    pause()
    db.value.requireOwner(householdId)
    val name = displayName.trim()
    if (name.isEmpty() || name.length > 40) throw RepositoryException("Name 1–40 Zeichen")
    val member = Member(newId("m"), householdId, null, name, language)
    db.update { it.copy(members = it.members + member) }
    return member
  }

  override suspend fun createLinkCode(memberId: String): String {
    pause()
    val d = db.value
    val member = d.members.firstOrNull { it.id == memberId } ?: throw RepositoryException("Bewohner nicht gefunden")
    val me = d.me(member.householdId)
    if (member.userId != me.userId && me.role != MemberRole.OWNER) throw RepositoryException("Nicht erlaubt")
    var code: String
    do {
      code = Random.nextInt(0, 1_000_000).toString().padStart(6, '0')
    } while (code in d.linkCodes)
    db.update { db0 ->
      db0.copy(linkCodes = db0.linkCodes.filterValues { it != memberId } + (code to memberId))
    }
    return code
  }

  /** Nur Demo: simuliert, dass der Bot den Code eingelöst hat (für Tests und Vorführung). */
  fun simulateTelegramLink(code: String): Boolean {
    val memberId = db.value.linkCodes[code] ?: return false
    db.update { d ->
      d.copy(
        members = d.members.map { if (it.id == memberId) it.copy(telegramLinked = true) else it },
        linkCodes = d.linkCodes - code,
      )
    }
    return true
  }

  // ---------------- Artikel ----------------

  override fun items(householdId: String): Flow<List<Item>> =
    visible(householdId) { d -> d.items.filter { it.householdId == householdId }.sortedBy { it.name.lowercase() } }

  override suspend fun saveItem(householdId: String, draft: ItemDraft): Item {
    pause()
    val d = db.value
    d.me(householdId)
    val name = draft.name.trim()
    if (name.isEmpty() || name.length > 80) throw RepositoryException("Name 1–80 Zeichen")
    if (draft.defaultQty <= 0) throw RepositoryException("Menge muss größer 0 sein")
    val interval = if (draft.kind == ItemKind.RECURRING) draft.intervalDays else null
    if (draft.kind == ItemKind.RECURRING && (interval == null || interval !in 1..365)) {
      throw RepositoryException("Intervall 1–365 Tage")
    }
    val barcode = draft.barcode?.trim()?.ifEmpty { null }
    val others = d.items.filter { it.householdId == householdId && it.id != draft.id }
    if (others.any { it.name.equals(name, ignoreCase = true) }) throw RepositoryException("Artikel \"$name\" gibt es schon")
    if (barcode != null && others.any { it.barcode == barcode }) throw RepositoryException("Barcode ist schon einem Artikel zugeordnet")

    val existing = draft.id?.let { id -> d.items.firstOrNull { it.id == id && it.householdId == householdId } }
    val item = (existing ?: Item(newId("i"), householdId, name, createdAt = clock())).copy(
      name = name,
      category = draft.category,
      kind = draft.kind,
      intervalDays = interval,
      defaultQty = draft.defaultQty,
      unit = draft.unit?.trim()?.ifEmpty { null },
      barcode = barcode,
    )
    db.update { db0 ->
      if (existing == null) db0.copy(items = db0.items + item)
      else db0.copy(items = db0.items.map { if (it.id == item.id) item else it })
    }
    return item
  }

  override suspend fun deleteItem(itemId: String) {
    pause()
    val item = db.value.items.firstOrNull { it.id == itemId } ?: return
    db.value.me(item.householdId)
    // on delete set null wie im Schema
    db.update { d ->
      d.copy(
        items = d.items.filterNot { it.id == itemId },
        entries = d.entries.map { if (it.itemId == itemId) it.copy(itemId = null) else it },
      )
    }
  }

  // ---------------- Einkaufsliste ----------------

  override fun listEntries(householdId: String): Flow<List<ListEntry>> =
    visible(householdId) { d -> d.entries.filter { it.householdId == householdId } }

  override suspend fun addListEntry(
    householdId: String,
    name: String,
    qty: Double,
    unit: String?,
    source: EntrySource,
    itemId: String?,
  ) {
    pause()
    val d = db.value
    val me = d.me(householdId)
    val clean = name.trim()
    if (clean.isEmpty() || clean.length > 80) throw RepositoryException("Name 1–80 Zeichen")
    if (qty <= 0) throw RepositoryException("Menge muss größer 0 sein")
    // Trigger list_entry_link_item: Artikel über den Namen zuordnen
    val linked = if (itemId != null) d.items.firstOrNull { it.id == itemId }
    else d.items.firstOrNull { it.householdId == householdId && it.name.equals(clean, ignoreCase = true) }
    val entry = ListEntry(
      id = newId("e"),
      householdId = householdId,
      itemId = linked?.id ?: itemId,
      name = clean,
      qty = qty,
      unit = unit?.trim()?.ifEmpty { null } ?: linked?.unit,
      source = source,
      addedBy = me.id,
      createdAt = clock(),
    )
    db.update { it.copy(entries = it.entries + entry) }
  }

  override suspend fun setEntryDone(entry: ListEntry, done: Boolean) = setEntryDone(entry.id, done)

  /** Abhaken über die ID (auch für Tests). */
  suspend fun setEntryDone(entryId: String, done: Boolean) {
    pause()
    val d = db.value
    val entry = d.entries.firstOrNull { it.id == entryId } ?: throw RepositoryException("Eintrag nicht gefunden")
    val me = d.me(entry.householdId)
    val now = clock()
    // Trigger list_entry_done: Zeitpunkt setzen, beim Artikel "zuletzt gekauft" aktualisieren
    val updated = if (done) entry.copy(status = EntryStatus.DONE, doneAt = entry.doneAt ?: now, doneBy = me.id)
    else entry.copy(status = EntryStatus.OPEN, doneAt = null, doneBy = null)
    db.update { db0 ->
      db0.copy(
        entries = db0.entries.map { if (it.id == entryId) updated else it },
        items = if (done && entry.status != EntryStatus.DONE && entry.itemId != null) {
          db0.items.map { if (it.id == entry.itemId) it.copy(lastBoughtAt = updated.doneAt) else it }
        } else db0.items,
      )
    }
  }

  override suspend fun deleteEntry(entry: ListEntry) {
    pause()
    val stored = db.value.entries.firstOrNull { it.id == entry.id } ?: return
    db.value.me(stored.householdId)
    db.update { d -> d.copy(entries = d.entries.filterNot { it.id == stored.id }) }
  }

  override suspend fun refreshAutoList(householdId: String): Int {
    val d = db.value
    d.me(householdId)
    val now = clock()
    val due = d.items.filter { item ->
      item.householdId == householdId &&
        item.dueAt()?.let { !it.isAfter(now) } == true &&
        d.entries.none { it.itemId == item.id && it.status == EntryStatus.OPEN }
    }
    if (due.isEmpty()) return 0
    val newEntries = due.map { item ->
      ListEntry(newId("e"), householdId, item.id, item.name, item.defaultQty, item.unit,
        source = EntrySource.AUTO, createdAt = now)
    }
    db.update { it.copy(entries = it.entries + newEntries) }
    return newEntries.size
  }

  // ---------------- Einkäufe ----------------

  override fun purchases(householdId: String): Flow<List<Purchase>> =
    visible(householdId) { d ->
      d.purchases.filter { it.householdId == householdId }.sortedByDescending { it.purchasedAt }
    }

  override suspend fun addPurchase(householdId: String, draft: PurchaseDraft) {
    pause()
    val me = db.value.me(householdId)
    if (draft.total < 0) throw RepositoryException("Betrag darf nicht negativ sein")
    val purchase = Purchase(
      id = newId("p"),
      householdId = householdId,
      paidBy = draft.paidBy ?: me.id,
      store = draft.store?.trim()?.ifEmpty { null },
      total = draft.total,
      category = draft.category,
      purchasedAt = draft.purchasedAt,
      note = draft.note?.trim()?.ifEmpty { null },
    )
    db.update { it.copy(purchases = it.purchases + purchase) }
  }

  private fun randomInviteCode(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    var code: String
    do {
      code = (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
    } while (db.value.households.any { it.inviteCode == code })
    return code
  }

  /** Aktueller Datenstand, für Tests. */
  fun snapshot(): DemoDb = db.value
}
