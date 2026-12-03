package de.haushaltsapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddParserTest {
  @Test
  fun `nur Name ergibt Menge 1`() {
    assertEquals(QuickAdd(1.0, null, "Milch"), QuickAddParser.parse("Milch"))
  }

  @Test
  fun `Menge vor dem Namen`() {
    assertEquals(QuickAdd(2.0, null, "Milch"), QuickAddParser.parse("2 Milch"))
    assertEquals(QuickAdd(3.0, null, "Äpfel"), QuickAddParser.parse("3x Äpfel"))
  }

  @Test
  fun `Menge mit Einheit und Komma`() {
    assertEquals(QuickAdd(500.0, "g", "Mehl"), QuickAddParser.parse("500 g Mehl"))
    assertEquals(QuickAdd(1.5, "kg", "Kartoffeln"), QuickAddParser.parse("1,5 kg Kartoffeln"))
    assertEquals(QuickAdd(2.0, "l", "Milch"), QuickAddParser.parse("2l Milch"))
  }

  @Test
  fun `Wort das mit einer Einheit beginnt ist keine Einheit`() {
    assertEquals(QuickAdd(2.0, null, "Lauch"), QuickAddParser.parse("2 Lauch"))
  }

  @Test
  fun `arabische Ziffern und arabischer Name`() {
    assertEquals(QuickAdd(2.0, "kg", "أرز"), QuickAddParser.parse("٢ kg أرز"))
    assertEquals(QuickAdd(1.0, null, "زيت زيتون"), QuickAddParser.parse("زيت زيتون"))
  }

  @Test
  fun `leere Eingabe`() {
    assertNull(QuickAddParser.parse("   "))
  }

  @Test
  fun `Zahlen lesen und formatieren`() {
    assertEquals(1.5, parseDecimal("1,5")!!, 0.0001)
    assertEquals(3.0, parseDecimal("٣")!!, 0.0001)
    assertNull(parseDecimal("abc"))
    assertEquals("2", formatQty(2.0))
    assertEquals("1.5", formatQty(1.5))
  }
}
