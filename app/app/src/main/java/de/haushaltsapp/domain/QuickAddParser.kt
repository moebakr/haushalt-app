package de.haushaltsapp.domain

/** Ergebnis der Schnelleingabe, z. B. "2 l Milch" -> (2.0, "l", "Milch"). */
data class QuickAdd(val qty: Double, val unit: String?, val name: String)

/**
 * Zerlegt die Schnelleingabe der Einkaufsliste in Menge, Einheit und Name.
 * Beispiele: "Milch", "2 Milch", "2x Milch", "500 g Mehl", "1,5 kg Kartoffeln", "٢ أرز" (arabische Ziffern).
 */
object QuickAddParser {
  private val units = listOf(
    "kg", "g", "mg", "l", "ml", "stk", "stück", "pack", "packung", "packungen", "dose", "dosen",
    "flasche", "flaschen", "becher", "glas", "gläser", "bund", "beutel",
  )
  private val pattern = Regex(
    "^(\\d+(?:[.,]\\d+)?)\\s*(?:x|×)?\\s*(?:(${units.joinToString("|")})\\.?\\s+)?(.+)$",
    RegexOption.IGNORE_CASE,
  )

  fun parse(input: String): QuickAdd? {
    val text = normalizeDigits(input).trim().replace(Regex("\\s+"), " ")
    if (text.isEmpty()) return null
    val match = pattern.matchEntire(text) ?: return QuickAdd(1.0, null, text)
    val qty = match.groupValues[1].replace(',', '.').toDoubleOrNull()
    val unit = match.groupValues[2].ifEmpty { null }
    val name = match.groupValues[3].trim()
    if (qty == null || qty <= 0 || name.isEmpty()) return QuickAdd(1.0, null, text)
    return QuickAdd(qty, unit, name)
  }

  /** Arabisch-indische und andere Unicode-Ziffern in 0-9 umwandeln. */
  fun normalizeDigits(input: String): String = buildString(input.length) {
    for (c in input) {
      if (c.isDigit() && c !in '0'..'9') append(c.digitToInt()) else append(c)
    }
  }
}

/** Zahl aus einem Eingabefeld lesen ("1,5", "1.5", "٣"). */
fun parseDecimal(input: String): Double? =
  QuickAddParser.normalizeDigits(input).trim().replace(',', '.').toDoubleOrNull()

/** Menge ohne überflüssige Nachkommastellen: 2.0 -> "2", 1.5 -> "1.5". */
fun formatQty(qty: Double): String =
  if (qty == Math.floor(qty) && !qty.isInfinite()) qty.toLong().toString() else qty.toString()
