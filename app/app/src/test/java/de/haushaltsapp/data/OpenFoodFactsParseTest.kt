package de.haushaltsapp.data

import de.haushaltsapp.data.model.Categories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenFoodFactsParseTest {
  @Test
  fun `liest Name, Marke und Kategorie`() {
    val body = """
      {"code":"3017620422003","status":1,"product":{
        "product_name":"Nutella","product_name_de":"Nutella Nuss-Nougat-Creme",
        "brands":"Ferrero, Nutella","quantity":"400 g",
        "categories_tags":["en:breakfasts","en:spreads","en:sweet-spreads"]}}
    """.trimIndent()
    val info = OpenFoodFactsLookup.parse("3017620422003", body)!!
    assertEquals("Nutella Nuss-Nougat-Creme", info.name)
    assertEquals("Ferrero", info.brand)
    assertEquals("400 g", info.quantity)
    assertEquals(Categories.FOOD, info.category)
  }

  @Test
  fun `unbekanntes Produkt ergibt null`() {
    assertNull(OpenFoodFactsLookup.parse("123", """{"status":0,"status_verbose":"product not found"}"""))
  }

  @Test
  fun `Getränke werden erkannt`() {
    assertEquals(Categories.DRINKS, OpenFoodFactsLookup.guessCategory(listOf("en:beverages", "en:waters")))
  }
}
