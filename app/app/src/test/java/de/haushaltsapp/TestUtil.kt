package de.haushaltsapp

import de.haushaltsapp.data.HouseholdSelection
import de.haushaltsapp.data.demo.DemoData
import de.haushaltsapp.data.demo.DemoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.Instant

/** Ersetzt Dispatchers.Main (viewModelScope) durch einen Test-Dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
  private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
  override fun starting(description: Description) {
    Dispatchers.setMain(dispatcher)
  }

  override fun finished(description: Description) {
    Dispatchers.resetMain()
  }
}

/** Feste "Jetzt"-Zeit, damit Fälligkeiten reproduzierbar sind. */
val NOW: Instant = Instant.parse("2026-12-15T10:00:00Z")

fun demoRepository(seed: Boolean = true) = DemoRepository(clock = { NOW }, latencyMs = 0, seed = seed)

/** Demo-Repository mit angemeldetem Nutzer und gewähltem Haushalt. */
suspend fun loggedIn(
  email: String = "moe@demo.de",
  householdId: String = DemoData.HH_LANDSHUT,
): Pair<DemoRepository, HouseholdSelection> {
  val repo = demoRepository()
  repo.signIn(email, "demo123")
  return repo to HouseholdSelection(householdId)
}
