package de.haushaltsapp

import android.content.Context
import androidx.core.content.edit
import de.haushaltsapp.data.HouseholdRepository
import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.OpenFoodFactsLookup
import de.haushaltsapp.data.ProductLookup
import de.haushaltsapp.data.demo.DemoRepository
import de.haushaltsapp.data.supabase.SupabaseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Einfache manuelle Dependency Injection: hält die app-weiten Objekte.
 * Supabase wird nur verwendet, wenn SUPABASE_URL und SUPABASE_PUBLISHABLE_KEY in local.properties stehen.
 */
class AppContainer(context: Context) {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val prefs = context.getSharedPreferences("haushalt", Context.MODE_PRIVATE)

  val isDemoMode: Boolean =
    BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()

  val repository: HouseholdRepository =
    if (isDemoMode) DemoRepository(latencyMs = 250)
    else SupabaseRepository(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, appScope)

  val selection = HouseholdSelection(prefs.getString(KEY_SELECTED, null)) { id ->
    prefs.edit { putString(KEY_SELECTED, id) }
  }

  val productLookup: ProductLookup = OpenFoodFactsLookup()

  private companion object {
    const val KEY_SELECTED = "selected_household"
  }
}
