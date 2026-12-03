package de.haushaltsapp.ui.scanner

import de.haushaltsapp.R
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.ProductLookup
import de.haushaltsapp.data.model.EntrySource
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.data.model.ProductInfo
import de.haushaltsapp.ui.common.BaseViewModel
import de.haushaltsapp.ui.common.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

data class ScanResult(
  val barcode: String,
  val loading: Boolean = true,
  /** Artikel des Haushalts mit diesem Barcode, falls vorhanden. */
  val item: Item? = null,
  /** Produkt aus Open Food Facts, falls kein eigener Artikel existiert. */
  val product: ProductInfo? = null,
  val lookupFailed: Boolean = false,
) {
  /** Name, der vorgeschlagen bzw. auf die Liste gesetzt wird. */
  val displayName: String? get() = item?.name ?: product?.name
}

data class ScannerUiState(
  val scanning: Boolean = true,
  val result: ScanResult? = null,
  val manualCode: String = "",
)

/**
 * Barcode-Scanner (F3): erkennt den Code (CameraX + ML Kit im Screen), sucht zuerst im Artikelstamm
 * des Haushalts, sonst bei Open Food Facts. Danach: auf die Liste setzen oder als Artikel anlegen.
 */
class ScannerViewModel(
  private val repository: HouseholdRepository,
  private val selection: HouseholdSelection,
  private val lookup: ProductLookup,
) : BaseViewModel() {

  private val _state = MutableStateFlow(ScannerUiState())
  val state: StateFlow<ScannerUiState> = _state.asStateFlow()

  /** Vom Kamera-Analyzer aufgerufen (Hintergrund-Thread möglich); doppelte Treffer werden ignoriert. */
  fun onBarcodeDetected(raw: String) {
    val barcode = raw.trim()
    if (barcode.isEmpty()) return
    var accepted = false
    _state.update { s ->
      if (!s.scanning) s
      else {
        accepted = true
        s.copy(scanning = false, result = ScanResult(barcode))
      }
    }
    if (!accepted) return
    val hid = selection.selectedId.value ?: return

    launchCatching(showBusy = false) {
      val item = repository.items(hid).first().firstOrNull { it.barcode == barcode }
      if (item != null) {
        setResult(ScanResult(barcode, loading = false, item = item))
        return@launchCatching
      }
      val product = try {
        lookup.lookup(barcode)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        setResult(ScanResult(barcode, loading = false, lookupFailed = true))
        return@launchCatching
      }
      setResult(ScanResult(barcode, loading = false, product = product))
    }
  }

  private fun setResult(result: ScanResult) {
    _state.update { s -> if (s.result?.barcode == result.barcode) s.copy(result = result) else s }
  }

  fun onManualCodeChange(v: String) = _state.update { it.copy(manualCode = v.filter { c -> c.isDigit() }.take(14)) }

  fun submitManualCode() {
    val code = _state.value.manualCode
    if (code.length >= 6) {
      _state.update { it.copy(manualCode = "") }
      onBarcodeDetected(code)
    }
  }

  /** Gescanntes Produkt auf die Einkaufsliste setzen (Quelle "scan"), danach weiter scannen. */
  fun addToList() {
    val result = _state.value.result ?: return
    val hid = selection.selectedId.value ?: return
    val name = result.displayName ?: return
    launchCatching {
      val item = result.item
      if (item != null) {
        repository.addListEntry(hid, item.name, item.defaultQty, item.unit, EntrySource.SCAN, item.id)
      } else {
        repository.addListEntry(hid, name, 1.0, null, EntrySource.SCAN)
      }
      showMessage(UiText.res(R.string.items_added_to_list, name))
      scanAgain()
    }
  }

  fun scanAgain() = _state.update { it.copy(scanning = true, result = null) }
}
