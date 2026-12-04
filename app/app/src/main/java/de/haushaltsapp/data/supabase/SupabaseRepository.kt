package de.haushaltsapp.data.supabase

import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.RepositoryException
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemDraft
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.Purchase
import de.haushaltsapp.data.model.PurchaseDraft
import de.haushaltsapp.data.model.UserSession
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Supabase-Backend (supabase-kt 3.x): Auth mit E-Mail/Passwort, Postgrest, Realtime.
 * Row Level Security sorgt serverseitig dafür, dass nur eigene Haushalte sichtbar sind (NF1).
 *
 * Live-Daten: Jeder Flow lädt die Tabelle des Haushalts, abonniert einen Realtime-Kanal auf diese Tabelle
 * (gefiltert nach household_id, Löschungen ungefiltert) und lädt bei jeder Änderung neu. Eigene Schreibzugriffe lösen zusätzlich
 * sofort ein Neuladen aus, damit die Oberfläche nicht auf das Realtime-Echo warten muss.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SupabaseRepository(
  supabaseUrl: String,
  supabaseKey: String,
  scope: CoroutineScope,
) : HouseholdRepository {

  companion object {
    /**
     * JSON-Einstellung für alle Antworten (wie der Standard von supabase-kt, hier ausdrücklich gesetzt):
     * Die DTOs enthalten nicht jede Spalte (z. B. created_at bei Haushalten), unbekannte Felder werden ignoriert.
     * SupabaseDtoTest liest damit echte API-Antworten aus supabase/test_api.py.
     */
    val JSON: Json = Json { ignoreUnknownKeys = true }
  }

  private val client: SupabaseClient = createSupabaseClient(supabaseUrl, supabaseKey) {
    defaultSerializer = KotlinXSerializer(JSON)
    install(Auth)
    install(Postgrest)
    install(Realtime)
  }

  override val isDemo: Boolean = false

  override val session: StateFlow<UserSession?> = client.auth.sessionStatus
    .map { status ->
      when (status) {
        is SessionStatus.Authenticated ->
          status.session.user?.let { UserSession(it.id, it.email ?: "") }
        else -> null
      }
    }
    .stateIn(scope, SharingStarted.Eagerly, null)

  override val sessionRestoring: StateFlow<Boolean> = client.auth.sessionStatus
    .map { it is SessionStatus.Initializing }
    .stateIn(scope, SharingStarted.Eagerly, true)

  /** Tabellenname nach eigenem Schreibzugriff -> betroffene Flows laden neu. */
  private val localChanges = MutableSharedFlow<String>(extraBufferCapacity = 64)
  private val channelCounter = AtomicInteger(0)

  /** Eigene Bewohner-ID je Haushalt (für added_by, done_by, paid_by). */
  private val myMemberIds = ConcurrentHashMap<String, String>()

  private fun currentUserId(): String =
    client.auth.currentUserOrNull()?.id ?: throw RepositoryException("Nicht angemeldet")

  private fun changed(table: String) {
    localChanges.tryEmit(table)
  }

  // ---------------- Auth ----------------

  override suspend fun signIn(email: String, password: String) = call {
    client.auth.signInWith(Email) {
      this.email = email.trim()
      this.password = password
    }
  }

  override suspend fun signUp(email: String, password: String): Boolean = call {
    client.auth.signUpWith(Email) {
      this.email = email.trim()
      this.password = password
    }
    // Ist "Confirm email" im Projekt aktiv, gibt es erst nach dem Bestätigen eine Sitzung.
    client.auth.currentSessionOrNull() != null
  }

  override suspend fun signOut() = call {
    myMemberIds.clear()
    client.auth.signOut()
  }

  // ---------------- Haushalte ----------------

  override fun households(): Flow<List<Household>> =
    session.flatMapLatest { user ->
      if (user == null) flowOf(emptyList())
      else live(table = "households", householdId = null) {
        client.from("households").select {
          order("name", Order.ASCENDING)
        }.decodeList<HouseholdDto>().map { it.toModel() }
      }
    }

  override suspend fun createHousehold(name: String, displayName: String, language: String): Household = call {
    val dto = client.postgrest.rpc(
      "create_household",
      buildJsonObject {
        put("p_name", name.trim())
        put("p_display_name", displayName.trim())
        put("p_language", language)
      },
    ).decodeAs<HouseholdDto>()
    changed("households")
    dto.toModel()
  }

  override suspend fun joinHousehold(inviteCode: String, displayName: String, language: String): Household = call {
    val dto = client.postgrest.rpc(
      "join_household",
      buildJsonObject {
        put("p_code", inviteCode.trim().uppercase())
        put("p_display_name", displayName.trim())
        put("p_language", language)
      },
    ).decodeAs<HouseholdDto>()
    changed("households")
    dto.toModel()
  }

  override suspend fun updateBudget(householdId: String, monthlyBudget: Double?) = call {
    client.from("households").update(buildJsonObject { put("monthly_budget", monthlyBudget) }) {
      filter { eq("id", householdId) }
    }
    changed("households")
  }

  override fun members(householdId: String): Flow<List<Member>> =
    live("members", householdId) {
      client.from("members").select {
        filter { eq("household_id", householdId) }
        order("created_at", Order.ASCENDING)
      }.decodeList<MemberDto>().map { it.toModel() }
    }

  override suspend fun addBotMember(householdId: String, displayName: String, language: String): Member = call {
    val dto = client.postgrest.rpc(
      "add_bot_member",
      buildJsonObject {
        put("p_household", householdId)
        put("p_display_name", displayName.trim())
        put("p_language", language)
      },
    ).decodeAs<MemberDto>()
    changed("members")
    dto.toModel()
  }

  override suspend fun createLinkCode(memberId: String): String = call {
    client.postgrest.rpc("create_link_code", buildJsonObject { put("p_member", memberId) })
      .decodeAs<String>()
  }

  // ---------------- Artikel ----------------

  override fun items(householdId: String): Flow<List<Item>> =
    live("items", householdId) {
      client.from("items").select {
        filter { eq("household_id", householdId) }
        order("name", Order.ASCENDING)
      }.decodeList<ItemDto>().map { it.toModel() }
    }

  override suspend fun saveItem(householdId: String, draft: ItemDraft): Item = call {
    val interval: Int? = if (draft.kind == ItemKind.RECURRING) draft.intervalDays else null
    val unit: String? = draft.unit?.trim()?.ifEmpty { null }
    val barcode: String? = draft.barcode?.trim()?.ifEmpty { null }
    val body = buildJsonObject {
      put("household_id", householdId)
      put("name", draft.name.trim())
      put("category", draft.category)
      put("kind", draft.kind.dbValue)
      put("interval_days", interval)
      put("default_qty", draft.defaultQty)
      put("unit", unit)
      put("barcode", barcode)
    }
    val existingId: String? = draft.id
    val result = if (existingId == null) {
      client.from("items").insert(body) { select() }
    } else {
      client.from("items").update(body) {
        select()
        filter { eq("id", existingId) }
      }
    }
    changed("items")
    result.decodeSingle<ItemDto>().toModel()
  }

  override suspend fun deleteItem(itemId: String) = call {
    client.from("items").delete { filter { eq("id", itemId) } }
    changed("items")
  }

  // ---------------- Einkaufsliste ----------------

  override fun listEntries(householdId: String): Flow<List<ListEntry>> =
    live("list_entries", householdId) {
      client.from("list_entries").select {
        filter { eq("household_id", householdId) }
        order("created_at", Order.DESCENDING)
        limit(300)
      }.decodeList<ListEntryDto>().map { it.toModel() }
    }

  override suspend fun addListEntry(
    householdId: String,
    name: String,
    qty: Double,
    unit: String?,
    source: EntrySource,
    itemId: String?,
  ) = call {
    val addedBy = myMemberId(householdId)
    val cleanUnit: String? = unit?.trim()?.ifEmpty { null }
    client.from("list_entries").insert(
      buildJsonObject {
        put("household_id", householdId)
        put("name", name.trim())
        put("qty", qty)
        put("unit", cleanUnit)
        put("source", source.dbValue)
        put("item_id", itemId)
        put("added_by", addedBy)
      },
    )
    changed("list_entries")
  }

  override suspend fun setEntryDone(entry: ListEntry, done: Boolean) = call {
    // done_at und items.last_bought_at setzt der Trigger list_entries_done
    val body: JsonObject = if (done) {
      buildJsonObject {
        put("status", "done")
        put("done_by", myMemberId(entry.householdId))
      }
    } else {
      buildJsonObject { put("status", "open") }
    }
    client.from("list_entries").update(body) { filter { eq("id", entry.id) } }
    changed("list_entries")
    changed("items")
  }

  override suspend fun deleteEntry(entry: ListEntry) = call {
    client.from("list_entries").delete { filter { eq("id", entry.id) } }
    changed("list_entries")
  }

  override suspend fun refreshAutoList(householdId: String): Int = call {
    val count = client.postgrest.rpc("refresh_auto_list", buildJsonObject { put("p_household", householdId) })
      .decodeAs<Int>()
    if (count > 0) changed("list_entries")
    count
  }

  // ---------------- Einkäufe ----------------

  override fun purchases(householdId: String): Flow<List<Purchase>> =
    live("purchases", householdId) {
      client.from("purchases").select {
        filter { eq("household_id", householdId) }
        order("purchased_at", Order.DESCENDING)
        limit(1000)
      }.decodeList<PurchaseDto>().map { it.toModel() }
    }

  override suspend fun addPurchase(householdId: String, draft: PurchaseDraft) = call {
    val paidBy: String? = draft.paidBy ?: myMemberId(householdId)
    val store: String? = draft.store?.trim()?.ifEmpty { null }
    val note: String? = draft.note?.trim()?.ifEmpty { null }
    client.from("purchases").insert(
      buildJsonObject {
        put("household_id", householdId)
        put("paid_by", paidBy)
        put("store", store)
        put("total", draft.total)
        put("category", draft.category)
        put("purchased_at", draft.purchasedAt.toString())
        put("note", note)
        put("source", "app")
      },
    )
    changed("purchases")
  }

  // ---------------- Hilfsfunktionen ----------------

  private suspend fun myMemberId(householdId: String): String? {
    myMemberIds[householdId]?.let { return it }
    val uid = currentUserId()
    val dto = client.from("members").select {
      filter {
        eq("household_id", householdId)
        eq("user_id", uid)
      }
    }.decodeSingleOrNull<MemberDto>()
    dto?.let { myMemberIds[householdId] = it.id }
    return dto?.id
  }

  /**
   * Lädt [load] sofort, dann bei jeder Realtime-Änderung der Tabelle (gefiltert nach household_id)
   * und nach eigenen Schreibzugriffen. householdId == null: kein Realtime, nur eigene Änderungen.
   */
  private fun <T> live(table: String, householdId: String?, load: suspend () -> List<T>): Flow<List<T>> =
    channelFlow {
      send(call { load() })

      val channel = if (householdId != null) {
        client.channel("$table-$householdId-${channelCounter.incrementAndGet()}")
      } else null
      val remoteChanges: Flow<Unit> = channel?.let { ch ->
        merge(
          ch.postgresChangeFlow<PostgresAction>(schema = "public") {
            this.table = table
            filter("household_id", FilterOperator.EQ, householdId!!)
          }.map { },
          // Delete-Ereignisse lassen sich bei Supabase nicht filtern (kommen mit Filter gar nicht an):
          // ohne Filter abonnieren, sie enthalten nur die ID; danach wird ohnehin per RLS neu geladen.
          ch.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            this.table = table
          }.map { },
        )
      } ?: emptyFlow()
      val ownChanges: Flow<Unit> = localChanges.filter { it == table }.map { }

      launch {
        merge(remoteChanges, ownChanges)
          .conflate()
          .collect {
            // Kurzzeitige Netzfehler beenden den Flow nicht; beim nächsten Ereignis wird erneut geladen.
            runCatching { load() }.onSuccess { send(it) }
          }
      }
      if (channel != null) {
        runCatching { channel.subscribe() }
      }
      try {
        awaitCancellation()
      } finally {
        if (channel != null) {
          withContext(NonCancellable) { runCatching { client.realtime.removeChannel(channel) } }
        }
      }
    }

  /** Führt einen Backend-Aufruf aus und übersetzt Fehler in verständliche Meldungen. */
  private suspend fun <T> call(block: suspend () -> T): T =
    try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: RepositoryException) {
      throw e
    } catch (e: Exception) {
      throw RepositoryException(friendlyMessage(e), e)
    }

  private fun friendlyMessage(e: Exception): String {
    val raw = when (e) {
      is RestException -> listOfNotNull(e.error, e.description).joinToString(": ")
      else -> e.message ?: e::class.simpleName.orEmpty()
    }
    val lower = raw.lowercase()
    return when {
      "invalid invite code" in lower -> "Ungültiger Einladungscode"
      "not allowed" in lower -> "Nicht erlaubt (nur der Besitzer des Haushalts)"
      "not authenticated" in lower -> "Nicht angemeldet"
      "invalid login credentials" in lower -> "E-Mail oder Passwort falsch"
      "email not confirmed" in lower -> "E-Mail-Adresse noch nicht bestätigt"
      "user already registered" in lower -> "Konto existiert bereits"
      "duplicate key" in lower || "23505" in lower -> "Gibt es schon (Name oder Barcode doppelt)"
      "unable to resolve host" in lower || "failed to connect" in lower -> "Keine Verbindung zum Server"
      else -> raw
    }
  }
}
