package de.haushaltsapp.ui

import de.haushaltsapp.MainDispatcherRule
import de.haushaltsapp.data.ProductLookup
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.ProductInfo
import de.haushaltsapp.loggedIn
import de.haushaltsapp.ui.scanner.ScannerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class ScannerViewModelTest {
  @get:Rule
  val mainRule = MainDispatcherRule()

  /** Fake statt Open Food Facts: kennt genau ein Produkt, zählt Aufrufe. */
  private class FakeLookup(private val fail: Boolean = false) : ProductLookup {
    var calls = 0
    override suspend fun lookup(barcode: String): ProductInfo? {
      calls++
      if (fail) throw IOException("offline")
      return if (barcode == "4006040000000") ProductInfo(barcode, "Mineralwasser", "Quelle", "6 x 1,5 l", "getraenke") else null
    }
  }

  @Test
  fun `bekannter Barcode findet den eigenen Artikel ohne Internet`() = runTest {
    val (repo, selection) = loggedIn()
    val lookup = FakeLookup()
    val vm = ScannerViewModel(repo, selection, lookup)
    vm.onBarcodeDetected(DemoData.DEMO_BARCODE)

    val result = vm.state.value.result!!
    assertFalse(result.loading)
    assertEquals("Nutella", result.item?.name)
    assertEquals(0, lookup.calls)
    assertFalse(vm.state.value.scanning)
  }

  @Test
  fun `unbekannter Barcode fragt Open Food Facts`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ScannerViewModel(repo, selection, FakeLookup())
    vm.onBarcodeDetected("4006040000000")
    val result = vm.state.value.result!!
    assertNull(result.item)
    assertEquals("Mineralwasser", result.product?.name)
    assertEquals("Mineralwasser", result.displayName)
  }

  @Test
  fun `weitere Treffer während ein Ergebnis angezeigt wird werden ignoriert`() = runTest {
    val (repo, selection) = loggedIn()
    val lookup = FakeLookup()
    val vm = ScannerViewModel(repo, selection, lookup)
    vm.onBarcodeDetected("4006040000000")
    vm.onBarcodeDetected("4006040000000")
    vm.onBarcodeDetected("1111111111111")
    assertEquals(1, lookup.calls)
    assertEquals("4006040000000", vm.state.value.result?.barcode)
  }

  @Test
  fun `auf die Liste setzen mit Quelle scan und weiter scannen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ScannerViewModel(repo, selection, FakeLookup())
    vm.onBarcodeDetected("4006040000000")
    vm.addToList()

    val entry = repo.listEntries(DemoData.HH_LANDSHUT).first().first { it.name == "Mineralwasser" }
    assertEquals(EntrySource.SCAN, entry.source)
    assertTrue(vm.state.value.scanning)
    assertNull(vm.state.value.result)
  }

  @Test
  fun `Netzwerkfehler wird angezeigt statt abzustürzen`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ScannerViewModel(repo, selection, FakeLookup(fail = true))
    vm.onBarcodeDetected("4006040000000")
    assertTrue(vm.state.value.result!!.lookupFailed)
    vm.scanAgain()
    assertTrue(vm.state.value.scanning)
  }

  @Test
  fun `Barcode von Hand eingeben`() = runTest {
    val (repo, selection) = loggedIn()
    val vm = ScannerViewModel(repo, selection, FakeLookup())
    vm.onManualCodeChange("40-0604 0000000x")
    assertEquals("4006040000000", vm.state.value.manualCode)
    vm.submitManualCode()
    assertEquals("Mineralwasser", vm.state.value.result?.product?.name)
  }
}
