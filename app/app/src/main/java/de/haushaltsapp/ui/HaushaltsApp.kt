package de.haushaltsapp.ui

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.haushaltsapp.R
import de.haushaltsapp.data.model.Household
import de.haushaltsapp.ui.auth.AuthScreen
import de.haushaltsapp.ui.common.LoadingBox
import de.haushaltsapp.ui.common.LocalSnackbarHostState
import de.haushaltsapp.ui.common.MessageEffect
import de.haushaltsapp.ui.finance.FinanceScreen
import de.haushaltsapp.ui.finance.PurchaseScreen
import de.haushaltsapp.ui.items.ItemEditScreen
import de.haushaltsapp.ui.items.ItemsScreen
import de.haushaltsapp.ui.list.ShoppingListScreen
import de.haushaltsapp.ui.scanner.ScannerScreen
import de.haushaltsapp.ui.settings.SettingsScreen
import de.haushaltsapp.ui.setup.HouseholdSetupScreen

/** Routen der Navigation Compose. */
object Routes {
  const val LIST = "list"
  const val ITEMS = "items"
  const val FINANCE = "finance"
  const val SETTINGS = "settings"
  const val SCANNER = "scanner"
  const val PURCHASE = "purchase"
  const val SETUP = "household_setup"
  const val ITEM_EDIT = "item_edit"
  const val ITEM_EDIT_PATTERN = "$ITEM_EDIT?itemId={itemId}&name={name}&barcode={barcode}&category={category}"

  fun itemEdit(itemId: String? = null, name: String? = null, barcode: String? = null, category: String? = null): String {
    val params = listOfNotNull(
      itemId?.let { "itemId=${Uri.encode(it)}" },
      name?.let { "name=${Uri.encode(it)}" },
      barcode?.let { "barcode=${Uri.encode(it)}" },
      category?.let { "category=${Uri.encode(it)}" },
    )
    return if (params.isEmpty()) ITEM_EDIT else "$ITEM_EDIT?${params.joinToString("&")}"
  }
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector)

private val tabs = listOf(
  Tab(Routes.LIST, R.string.tab_list, Icons.Filled.ShoppingCart),
  Tab(Routes.ITEMS, R.string.tab_items, Icons.Filled.Inventory2),
  Tab(Routes.FINANCE, R.string.tab_finance, Icons.Filled.PieChart),
  Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Filled.Settings),
)

/** Einstieg: Anmeldung -> Haushalt anlegen/beitreten -> Haupt-App. */
@Composable
fun HaushaltsApp() {
  val appViewModel = appViewModel { AppViewModel(it.repository, it.selection) }
  val state by appViewModel.state.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val message by appViewModel.message.collectAsStateWithLifecycle()

  CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
    MessageEffect(message, appViewModel::messageShown)
    val households = state.households
    when {
      state.restoring -> LoadingBox()
      state.session == null -> AuthScreen()
      households == null -> LoadingBox()
      households.isEmpty() -> HouseholdSetupScreen(onDone = {}, onBack = null)
      else -> MainScaffold(
        households = households,
        selected = state.selected ?: households.first(),
        isDemo = state.isDemo,
        onSelectHousehold = appViewModel::selectHousehold,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(
  households: List<Household>,
  selected: Household,
  isDemo: Boolean,
  onSelectHousehold: (String) -> Unit,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val route = backStackEntry?.destination?.route ?: Routes.LIST
  val isTopLevel = tabs.any { it.route == route }

  Scaffold(
    snackbarHost = { SnackbarHost(LocalSnackbarHostState.current) },
    topBar = {
      if (isTopLevel) {
        TopAppBar(
          title = {
            HouseholdSwitcher(
              households = households,
              selected = selected,
              isDemo = isDemo,
              onSelect = onSelectHousehold,
              onAddHousehold = { navController.navigate(Routes.SETUP) },
            )
          },
          actions = {
            if (route == Routes.LIST || route == Routes.ITEMS) {
              IconButton(onClick = { navController.navigate(Routes.SCANNER) }) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = stringResource(R.string.scanner_title))
              }
            }
          },
        )
      } else {
        TopAppBar(
          title = { Text(stringResource(subScreenTitle(route)), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          navigationIcon = {
            IconButton(onClick = { navController.popBackStack() }) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
          },
        )
      }
    },
    bottomBar = {
      if (isTopLevel) {
        NavigationBar {
          tabs.forEach { tab ->
            NavigationBarItem(
              selected = route == tab.route,
              onClick = { navController.navigateToTab(tab.route) },
              icon = { Icon(tab.icon, contentDescription = null) },
              label = { Text(stringResource(tab.label)) },
            )
          }
        }
      }
    },
    floatingActionButton = {
      when (route) {
        Routes.ITEMS -> FloatingActionButton(onClick = { navController.navigate(Routes.itemEdit()) }) {
          Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.items_add))
        }
        Routes.FINANCE -> FloatingActionButton(onClick = { navController.navigate(Routes.PURCHASE) }) {
          Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.purchase_add))
        }
        else -> Unit
      }
    },
  ) { innerPadding ->
    NavHost(
      navController = navController,
      startDestination = Routes.LIST,
      modifier = Modifier.padding(innerPadding),
    ) {
      composable(Routes.LIST) {
        ShoppingListScreen(onRecordPurchase = { navController.navigate(Routes.PURCHASE) })
      }
      composable(Routes.ITEMS) {
        ItemsScreen(onEditItem = { navController.navigate(Routes.itemEdit(itemId = it.id)) })
      }
      composable(Routes.FINANCE) { FinanceScreen() }
      composable(Routes.SETTINGS) {
        SettingsScreen(onAddHousehold = { navController.navigate(Routes.SETUP) })
      }
      composable(Routes.SCANNER) {
        ScannerScreen(
          onCreateItem = { name, barcode, category ->
            navController.navigate(Routes.itemEdit(name = name, barcode = barcode, category = category))
          },
          onEditItem = { navController.navigate(Routes.itemEdit(itemId = it.id)) },
        )
      }
      composable(
        Routes.ITEM_EDIT_PATTERN,
        arguments = listOf("itemId", "name", "barcode", "category").map { arg ->
          navArgument(arg) {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          }
        },
      ) { entry ->
        val args = entry.arguments
        ItemEditScreen(
          itemId = args?.getString("itemId"),
          prefillName = args?.getString("name"),
          prefillBarcode = args?.getString("barcode"),
          prefillCategory = args?.getString("category"),
          onDone = { navController.popBackStack() },
        )
      }
      composable(Routes.PURCHASE) {
        PurchaseScreen(onDone = { navController.popBackStack() })
      }
      composable(Routes.SETUP) {
        HouseholdSetupScreen(onDone = { navController.popBackStack() }, onBack = { navController.popBackStack() })
      }
    }
  }
}

private fun NavHostController.navigateToTab(route: String) {
  navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
  }
}

@StringRes
private fun subScreenTitle(route: String): Int = when {
  route == Routes.SCANNER -> R.string.scanner_title
  route == Routes.PURCHASE -> R.string.purchase_title
  route == Routes.SETUP -> R.string.setup_title
  route.startsWith(Routes.ITEM_EDIT) -> R.string.item_edit_title
  else -> R.string.app_name
}

/** Haushalt wechseln (UC8): Name in der Top-Bar, Auswahl als Menü. */
@Composable
private fun HouseholdSwitcher(
  households: List<Household>,
  selected: Household,
  isDemo: Boolean,
  onSelect: (String) -> Unit,
  onAddHousehold: () -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  Box {
    TextButton(onClick = { expanded = true }) {
      Row {
        Icon(Icons.Filled.Home, contentDescription = null)
        Text(
          text = " " + selected.name + if (isDemo) " · " + stringResource(R.string.demo_badge) else "",
          style = MaterialTheme.typography.titleLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.household_switch))
      }
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      households.forEach { household ->
        DropdownMenuItem(
          text = { Text(household.name) },
          leadingIcon = {
            if (household.id == selected.id) Icon(Icons.Filled.Check, contentDescription = null)
          },
          onClick = {
            expanded = false
            onSelect(household.id)
          },
        )
      }
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(stringResource(R.string.household_add)) },
        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
        onClick = {
          expanded = false
          onAddHousehold()
        },
      )
    }
  }
}
