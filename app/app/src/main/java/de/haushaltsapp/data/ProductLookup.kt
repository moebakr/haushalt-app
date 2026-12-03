package de.haushaltsapp.data

import de.haushaltsapp.data.model.Categories
import de.haushaltsapp.data.model.ProductInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** Produktname zu einem Barcode nachschlagen (F3). */
interface ProductLookup {
  /** @return null, wenn das Produkt unbekannt ist. Wirft bei Netzwerkfehlern. */
  suspend fun lookup(barcode: String): ProductInfo?
}

/**
 * Open Food Facts API v2, ohne Schlüssel. Laut Nutzungsbedingungen mit eigenem User-Agent.
 * Doku: https://openfoodfacts.github.io/openfoodfacts-server/api/
 */
class OpenFoodFactsLookup(
  private val userAgent: String = "HaushaltsApp/0.2 (Android; Studienprojekt)",
) : ProductLookup {

  override suspend fun lookup(barcode: String): ProductInfo? = withContext(Dispatchers.IO) {
    val code = barcode.filter { it.isDigit() }
    if (code.isEmpty()) return@withContext null
    val url = URL(
      "https://world.openfoodfacts.org/api/v2/product/$code.json" +
        "?fields=product_name,product_name_de,product_name_ar,generic_name,brands,quantity,categories_tags",
    )
    val connection = url.openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = 8_000
      connection.readTimeout = 8_000
      connection.setRequestProperty("User-Agent", userAgent)
      connection.setRequestProperty("Accept", "application/json")
      when (connection.responseCode) {
        404 -> null // Produkt unbekannt
        in 200..299 -> parse(code, connection.inputStream.bufferedReader().use { it.readText() })
        else -> throw RepositoryException("Open Food Facts: HTTP ${connection.responseCode}")
      }
    } finally {
      connection.disconnect()
    }
  }

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    /** Antwort von Open Food Facts auswerten. Öffentlich für Unit-Tests. */
    fun parse(barcode: String, body: String, preferredLanguage: String = "de"): ProductInfo? {
      val root = json.parseToJsonElement(body).jsonObject
      val status = (root["status"] as? JsonPrimitive)?.intOrNull
      if (status != 1) return null
      val product = root["product"] as? JsonObject ?: return null
      fun field(name: String): String? =
        (product[name] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

      val name = field("product_name_$preferredLanguage")
        ?: field("product_name")
        ?: field("product_name_de")
        ?: field("generic_name")
        ?: return null
      val brand = field("brands")?.split(',')?.firstOrNull()?.trim()
      val tags = (product["categories_tags"])?.let { el ->
        runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }.getOrNull()
      }.orEmpty()
      return ProductInfo(
        barcode = barcode,
        name = name,
        brand = brand,
        quantity = field("quantity"),
        category = guessCategory(tags),
      )
    }

    /** Grobe Zuordnung der Open-Food-Facts-Kategorien auf die App-Kategorien. */
    fun guessCategory(tags: List<String>): String {
      val t = tags.joinToString(" ")
      return when {
        "beverages" in t || "drinks" in t || "waters" in t || "coffees" in t || "teas" in t -> Categories.DRINKS
        "fruits" in t || "vegetables" in t -> Categories.PRODUCE
        tags.isEmpty() -> Categories.OTHER
        else -> Categories.FOOD
      }
    }
  }
}
