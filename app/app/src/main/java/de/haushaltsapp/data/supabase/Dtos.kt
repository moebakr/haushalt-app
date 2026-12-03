package de.haushaltsapp.data.supabase

import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.EntryStatus
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ItemKind
import de.haushaltsapp.data.model.ListEntry
import de.haushaltsapp.data.model.Member
import de.haushaltsapp.data.model.MemberRole
import de.haushaltsapp.data.model.Purchase
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

// Zeilen so, wie PostgREST sie liefert (Spaltennamen aus supabase/schema.sql).
// numeric -> Double, timestamptz -> String (ISO 8601 mit Offset).

@Serializable
data class HouseholdDto(
  val id: String,
  val name: String,
  @SerialName("invite_code") val inviteCode: String,
  val currency: String = "EUR",
  @SerialName("monthly_budget") val monthlyBudget: Double? = null,
) {
  fun toModel() = Household(id, name, inviteCode, currency, monthlyBudget)
}

@Serializable
data class MemberDto(
  val id: String,
  @SerialName("household_id") val householdId: String,
  @SerialName("user_id") val userId: String? = null,
  @SerialName("display_name") val displayName: String,
  val language: String = "de",
  val role: String = "member",
  @SerialName("telegram_user_id") val telegramUserId: Long? = null,
) {
  fun toModel() = Member(
    id = id,
    householdId = householdId,
    userId = userId,
    displayName = displayName,
    language = language,
    role = MemberRole.fromDb(role),
    telegramLinked = telegramUserId != null,
  )
}

@Serializable
data class ItemDto(
  val id: String,
  @SerialName("household_id") val householdId: String,
  val name: String,
  val category: String = "sonstiges",
  val kind: String = "one_off",
  @SerialName("interval_days") val intervalDays: Int? = null,
  @SerialName("default_qty") val defaultQty: Double = 1.0,
  val unit: String? = null,
  val barcode: String? = null,
  @SerialName("last_price") val lastPrice: Double? = null,
  @SerialName("last_bought_at") val lastBoughtAt: String? = null,
  @SerialName("created_at") val createdAt: String? = null,
) {
  fun toModel() = Item(
    id = id,
    householdId = householdId,
    name = name,
    category = category,
    kind = ItemKind.fromDb(kind),
    intervalDays = intervalDays,
    defaultQty = defaultQty,
    unit = unit,
    barcode = barcode,
    lastPrice = lastPrice,
    lastBoughtAt = parseTimestamp(lastBoughtAt),
    createdAt = parseTimestamp(createdAt) ?: Instant.EPOCH,
  )
}

@Serializable
data class ListEntryDto(
  val id: String,
  @SerialName("household_id") val householdId: String,
  @SerialName("item_id") val itemId: String? = null,
  val name: String,
  val qty: Double = 1.0,
  val unit: String? = null,
  val note: String? = null,
  val status: String = "open",
  val source: String = "app",
  @SerialName("added_by") val addedBy: String? = null,
  @SerialName("created_at") val createdAt: String? = null,
  @SerialName("done_at") val doneAt: String? = null,
  @SerialName("done_by") val doneBy: String? = null,
) {
  fun toModel() = ListEntry(
    id = id,
    householdId = householdId,
    itemId = itemId,
    name = name,
    qty = qty,
    unit = unit,
    note = note,
    status = EntryStatus.fromDb(status),
    source = EntrySource.fromDb(source),
    addedBy = addedBy,
    createdAt = parseTimestamp(createdAt) ?: Instant.EPOCH,
    doneAt = parseTimestamp(doneAt),
    doneBy = doneBy,
  )
}

@Serializable
data class PurchaseDto(
  val id: String,
  @SerialName("household_id") val householdId: String,
  @SerialName("paid_by") val paidBy: String? = null,
  val store: String? = null,
  val total: Double,
  val category: String = "lebensmittel",
  @SerialName("purchased_at") val purchasedAt: String? = null,
  val note: String? = null,
  val source: String = "app",
) {
  fun toModel() = Purchase(
    id = id,
    householdId = householdId,
    paidBy = paidBy,
    store = store,
    total = total,
    category = category,
    purchasedAt = parseTimestamp(purchasedAt) ?: Instant.EPOCH,
    note = note,
    source = source,
  )
}

/** Postgres liefert z. B. "2026-12-03T10:15:00.123456+00:00". */
fun parseTimestamp(value: String?): Instant? =
  value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
