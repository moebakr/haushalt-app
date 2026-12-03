package de.haushaltsapp.data.model

import java.time.Instant

/** Angemeldeter Nutzer (Supabase-Auth bzw. Demo-Konto). */
data class UserSession(
  val userId: String,
  val email: String,
)

data class Household(
  val id: String,
  val name: String,
  val inviteCode: String,
  val currency: String = "EUR",
  val monthlyBudget: Double? = null,
)

enum class MemberRole(val dbValue: String) {
  OWNER("owner"), MEMBER("member");

  companion object {
    fun fromDb(value: String?): MemberRole = entries.firstOrNull { it.dbValue == value } ?: MEMBER
  }
}

/** Bewohner eines Haushalts. userId == null: nur über den Telegram-Bot, ohne App-Konto. */
data class Member(
  val id: String,
  val householdId: String,
  val userId: String?,
  val displayName: String,
  val language: String = "de",
  val role: MemberRole = MemberRole.MEMBER,
  val telegramLinked: Boolean = false,
) {
  val hasApp: Boolean get() = userId != null
}

enum class ItemKind(val dbValue: String) {
  /** fix/wiederkehrend, kommt nach [Item.intervalDays] automatisch auf die Liste */
  RECURRING("recurring"),
  /** einmalig */
  ONE_OFF("one_off");

  companion object {
    fun fromDb(value: String?): ItemKind = entries.firstOrNull { it.dbValue == value } ?: ONE_OFF
  }
}

data class Item(
  val id: String,
  val householdId: String,
  val name: String,
  val category: String = Categories.OTHER,
  val kind: ItemKind = ItemKind.ONE_OFF,
  val intervalDays: Int? = null,
  val defaultQty: Double = 1.0,
  val unit: String? = null,
  val barcode: String? = null,
  val lastPrice: Double? = null,
  val lastBoughtAt: Instant? = null,
  val createdAt: Instant = Instant.EPOCH,
) {
  /** Zeitpunkt, ab dem ein fixer Artikel wieder auf die Liste gehört (wie refresh_auto_list in schema.sql). */
  fun dueAt(): Instant? =
    if (kind == ItemKind.RECURRING && intervalDays != null) {
      (lastBoughtAt ?: createdAt).plusSeconds(intervalDays.toLong() * 86_400)
    } else null
}

/** Eingabe für Anlegen/Bearbeiten eines Artikels. id == null: neu. */
data class ItemDraft(
  val id: String? = null,
  val name: String,
  val category: String,
  val kind: ItemKind,
  val intervalDays: Int?,
  val defaultQty: Double,
  val unit: String?,
  val barcode: String?,
)

enum class EntryStatus(val dbValue: String) {
  OPEN("open"), DONE("done");

  companion object {
    fun fromDb(value: String?): EntryStatus = entries.firstOrNull { it.dbValue == value } ?: OPEN
  }
}

/** Woher ein Listeneintrag kommt: App, Chat-Bot, Automatik (fixer Artikel fällig) oder Barcode-Scan. */
enum class EntrySource(val dbValue: String) {
  APP("app"), BOT("bot"), AUTO("auto"), SCAN("scan");

  companion object {
    fun fromDb(value: String?): EntrySource = entries.firstOrNull { it.dbValue == value } ?: APP
  }
}

data class ListEntry(
  val id: String,
  val householdId: String,
  val itemId: String?,
  val name: String,
  val qty: Double = 1.0,
  val unit: String? = null,
  val note: String? = null,
  val status: EntryStatus = EntryStatus.OPEN,
  val source: EntrySource = EntrySource.APP,
  val addedBy: String? = null,
  val createdAt: Instant = Instant.EPOCH,
  val doneAt: Instant? = null,
  val doneBy: String? = null,
)

data class Purchase(
  val id: String,
  val householdId: String,
  val paidBy: String?,
  val store: String?,
  val total: Double,
  val category: String = Categories.FOOD,
  val purchasedAt: Instant,
  val note: String? = null,
  val source: String = "app",
)

data class PurchaseDraft(
  val paidBy: String?,
  val store: String?,
  val total: Double,
  val category: String,
  val purchasedAt: Instant,
  val note: String?,
)

/** Produktinfo aus Open Food Facts. */
data class ProductInfo(
  val barcode: String,
  val name: String,
  val brand: String? = null,
  val quantity: String? = null,
  val category: String? = null,
)

/** Kategorie-Schlüssel, wie sie in der Datenbank stehen (Text, frei erweiterbar). */
object Categories {
  const val FOOD = "lebensmittel"
  const val PRODUCE = "obst_gemuese"
  const val DRINKS = "getraenke"
  const val DRUGSTORE = "drogerie"
  const val HOUSEHOLD = "haushalt"
  const val OTHER = "sonstiges"

  val all = listOf(FOOD, PRODUCE, DRINKS, DRUGSTORE, HOUSEHOLD, OTHER)
}
