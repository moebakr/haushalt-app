package de.haushaltsapp.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Item
import de.haushaltsapp.ui.appViewModel
import de.haushaltsapp.ui.common.MessageEffect
import java.util.concurrent.Executors

/**
 * Barcode-Scanner (F3). Kamera oben, Ergebnis unten. Ohne Kamera (Emulator, Berechtigung verweigert)
 * kann der Code von Hand eingegeben werden.
 */
@Composable
fun ScannerScreen(
  onCreateItem: (name: String?, barcode: String, category: String?) -> Unit,
  onEditItem: (Item) -> Unit,
) {
  val vm = appViewModel { ScannerViewModel(it.repository, it.selection, it.productLookup) }
  val state by vm.state.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  MessageEffect(message, vm::messageShown)

  val context = LocalContext.current
  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
  }
  val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    hasPermission = granted
  }
  LaunchedEffect(Unit) {
    if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
  }

  Column(Modifier.fillMaxSize().imePadding()) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      if (hasPermission) {
        CameraPreview(onBarcode = vm::onBarcodeDetected, modifier = Modifier.fillMaxSize())
        if (state.scanning) {
          Text(
            stringResource(R.string.scanner_hint),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
          )
        }
      } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
          Text(stringResource(R.string.scanner_no_permission))
          Spacer(Modifier.height(8.dp))
          Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
            Text(stringResource(R.string.scanner_grant_permission))
          }
        }
      }
    }

    state.result?.let { result ->
      ScanResultCard(
        result = result,
        busy = busy,
        onAddToList = vm::addToList,
        onCreateItem = { onCreateItem(result.product?.name, result.barcode, result.product?.category) },
        onEditItem = { result.item?.let(onEditItem) },
        onScanAgain = vm::scanAgain,
      )
    }

    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(
        value = state.manualCode,
        onValueChange = vm::onManualCodeChange,
        label = { Text(stringResource(R.string.scanner_manual)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { vm.submitManualCode() }),
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(8.dp))
      Button(onClick = vm::submitManualCode, enabled = state.manualCode.length >= 6) {
        Text(stringResource(R.string.scanner_lookup))
      }
    }
  }
}

@Composable
private fun ScanResultCard(
  result: ScanResult,
  busy: Boolean,
  onAddToList: () -> Unit,
  onCreateItem: () -> Unit,
  onEditItem: () -> Unit,
  onScanAgain: () -> Unit,
) {
  Card(Modifier.fillMaxWidth().padding(8.dp)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(stringResource(R.string.scanner_code, result.barcode), style = MaterialTheme.typography.labelMedium)
      when {
        result.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.height(24.dp))
          Spacer(Modifier.width(12.dp))
          Text(stringResource(R.string.scanner_looking_up))
        }
        result.item != null -> {
          Text(stringResource(R.string.scanner_known_item, result.item.name), style = MaterialTheme.typography.titleMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddToList, enabled = !busy) { Text(stringResource(R.string.items_add_to_list)) }
            OutlinedButton(onClick = onEditItem) { Text(stringResource(R.string.action_edit)) }
          }
        }
        result.product != null -> {
          val p = result.product
          Text(
            listOfNotNull(p.name, p.brand, p.quantity).joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
          )
          Text(stringResource(R.string.scanner_source_off), style = MaterialTheme.typography.bodySmall)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddToList, enabled = !busy) { Text(stringResource(R.string.items_add_to_list)) }
            OutlinedButton(onClick = onCreateItem) { Text(stringResource(R.string.scanner_create_item)) }
          }
        }
        else -> {
          Text(
            stringResource(if (result.lookupFailed) R.string.scanner_lookup_failed else R.string.scanner_unknown),
            style = MaterialTheme.typography.titleMedium,
          )
          OutlinedButton(onClick = onCreateItem) { Text(stringResource(R.string.scanner_create_item)) }
        }
      }
      TextButton(onClick = onScanAgain) { Text(stringResource(R.string.scanner_again)) }
    }
  }
}

/** CameraX-Vorschau mit Bildanalyse, an den Lebenszyklus des Screens gebunden. */
@Composable
private fun CameraPreview(onBarcode: (String) -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val currentOnBarcode by rememberUpdatedState(onBarcode)
  val previewView = remember { PreviewView(context) }
  val executor = remember { Executors.newSingleThreadExecutor() }
  val analyzer = remember { BarcodeAnalyzer { code -> currentOnBarcode(code) } }
  var cameraError by remember { mutableStateOf(false) }

  DisposableEffect(lifecycleOwner) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    var provider: ProcessCameraProvider? = null
    providerFuture.addListener(
      {
        try {
          val cameraProvider = providerFuture.get()
          provider = cameraProvider
          val preview = Preview.Builder().build()
          preview.setSurfaceProvider(previewView.surfaceProvider)
          val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
          analysis.setAnalyzer(executor, analyzer)
          cameraProvider.unbindAll()
          cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        } catch (e: Exception) {
          cameraError = true
        }
      },
      ContextCompat.getMainExecutor(context),
    )
    onDispose {
      provider?.unbindAll()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      executor.shutdown()
      analyzer.close()
    }
  }

  if (cameraError) {
    Box(modifier, contentAlignment = Alignment.Center) {
      Text(stringResource(R.string.scanner_camera_error), modifier = Modifier.padding(24.dp))
    }
  } else {
    AndroidView(factory = { previewView }, modifier = modifier)
  }
}
