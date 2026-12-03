# Haushalts-App – Android

Android-App des Studienprojekts (Mobile Computing, WiSe 2026/27). Kotlin, Jetpack Compose, Material 3, MVVM.
Läuft ohne Backend im **Demo-Modus** (Daten im Speicher) und mit Supabase, sobald URL und Key in `local.properties` stehen.

## Aufbau

```
app/                        Gradle-Root (in Android Studio diesen Ordner öffnen)
├─ settings.gradle.kts, build.gradle.kts, gradle.properties
├─ gradle/libs.versions.toml  Versionskatalog (AGP/Kotlin/Compose wie Webers Playground)
├─ gradle/wrapper/…, gradlew(.bat)  Gradle 9.8.2 (aus dem Playground übernommen)
├─ local.properties.example  Vorlage für SUPABASE_URL / SUPABASE_PUBLISHABLE_KEY
└─ app/                      Modul :app
   ├─ build.gradle.kts
   └─ src/
      ├─ main/java/de/haushaltsapp/
      │  ├─ MainActivity.kt, HaushaltsApplication.kt, AppContainer.kt (manuelle DI)
      │  ├─ data/
      │  │  ├─ HouseholdRepository.kt     Schnittstelle für alle Daten
      │  │  ├─ demo/DemoRepository.kt     im Speicher, bildet schema.sql nach (RLS, Trigger, refresh_auto_list)
      │  │  ├─ demo/DemoData.kt           2 Haushalte, 5 Personen, arabische Artikelnamen, Quellen app/bot/auto/scan
      │  │  ├─ supabase/SupabaseRepository.kt  supabase-kt: Auth, Postgrest, Realtime, RPCs
      │  │  ├─ supabase/Dtos.kt           Zeilen wie PostgREST sie liefert
      │  │  ├─ ProductLookup.kt           Open Food Facts (Barcode -> Produktname)
      │  │  └─ HouseholdSelection.kt      aktiver Haushalt (geteilt von allen ViewModels)
      │  ├─ domain/                       reine Logik: Schnelleingabe-Parser, Finanzberechnung
      │  └─ ui/                           Screens (Compose) + ViewModels (StateFlow)
      │     ├─ HaushaltsApp.kt            Navigation, Top-Bar mit Haushaltswechsel, Bottom-Bar
      │     ├─ auth/ setup/ list/ items/ scanner/ finance/ settings/
      │     └─ common/ theme/
      ├─ main/res/values/strings.xml      Deutsch (Standard)
      ├─ main/res/values-ar/strings.xml   Arabisch (vollständig, RTL automatisch)
      └─ test/java/de/haushaltsapp/       Unit-Tests (JUnit 4 + kotlinx-coroutines-test)
```

### Architektur

- **MVVM**: Jeder Screen hat ein ViewModel mit einem `StateFlow<…UiState>`; der Screen sammelt ihn mit
  `collectAsStateWithLifecycle()` und ruft nur Methoden des ViewModels auf (unidirektionaler Datenfluss).
- **Repository-Muster**: ViewModels kennen nur `HouseholdRepository`. `AppContainer` wählt beim Start
  `DemoRepository` (BuildConfig-Felder leer) oder `SupabaseRepository`.
- **Live-Daten (F4, NF2)**: Alle Lesezugriffe sind `Flow`s. Supabase: Realtime-Kanal je Tabelle und Haushalt
  (`postgresChangeFlow`, Filter `household_id=eq.<id>`), bei jeder Änderung wird neu geladen. Eigene Änderungen lösen
  zusätzlich sofort ein Neuladen aus. Demo: `MutableStateFlow`, alle ViewModels sehen Änderungen sofort.
- **Haushaltswechsel (UC8)**: `HouseholdSelection` hält die ID des aktiven Haushalts (in SharedPreferences
  gespeichert). Die ViewModels hängen per `flatMapLatest` daran, ein Wechsel lädt alle Screens um.
- **Coroutines**: `viewModelScope` für alles Asynchrone, Netzwerk in `Dispatchers.IO` (Open Food Facts) bzw. in
  supabase-kt/Ktor; Fehler landen als Snackbar-Meldung (`BaseViewModel.launchCatching`).
- **Manuelle DI**: `AppContainer` + `appViewModel { … }` (ViewModel-Factory mit `viewModelFactory { initializer { … } }`).
- **Automatik (F5)**: Beim Öffnen der Liste und beim Haushaltswechsel ruft die App `refresh_auto_list` auf;
  zusätzlich soll der Zeitplan in n8n die RPC regelmäßig für alle Haushalte aufrufen.

### Screens

| Screen | Anforderungen | Inhalt |
|---|---|---|
| Anmelden/Registrieren | F1 | E-Mail/Passwort; im Demo-Modus Schnellanmeldung als Moe, Astrid, Mama, Samir |
| Haushalt anlegen/beitreten | F1, UC1 | neuer Haushalt (RPC `create_household`) oder Einladungscode (`join_household`) |
| Einkaufsliste | F4, F5, NF3 | live, ganze Zeile = Tap zum Abhaken, Wischen nach links = Löschen mit „Rückgängig“, Symbol je Quelle (App/Bot/Automatik/Scan), Schnell-Hinzufügen („2 l Milch“) mit Vorschlägen aus dem Artikelstamm |
| Artikel | F2, F5 | Filter fix/einmalig, Fälligkeit, „auf die Liste“, fällige fixe Artikel nachtragen |
| Artikel bearbeiten | F2 | fix (Intervall in Tagen)/einmalig, Kategorie, Menge, Einheit, Barcode |
| Barcode-Scanner | F3 | CameraX + ML Kit; eigener Artikel per Barcode, sonst Open Food Facts; „auf die Liste“ oder „als Artikel anlegen“; Code auch von Hand (Emulator) |
| Haushalt wechseln | UC8 | Name in der Top-Bar antippen |
| Finanzen | F8, UC7 | Monat wählen, Summe gegen Budget, je Kategorie, je Bewohner, Einkäufe des Monats |
| Einkauf erfassen | F7, UC6 | Betrag, Geschäft, Kategorie, Zahler, Datum, Notiz |
| Einstellungen | UC1, F6 | Sprache DE/AR, Einladungscode anzeigen/teilen, Bewohner, „Telegram verbinden“ (`create_link_code`), Bewohner ohne App (`add_bot_member`), Abmelden |

### Bibliotheken

| Bibliothek | Version | Zweck |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | wie Playground (eingebautes Kotlin, kein `kotlin-android`-Plugin nötig) |
| Kotlin (Compose- und Serialization-Compiler-Plugin) | 2.4.21 | wie Playground |
| Compose BOM | 2026.09.00 | Compose UI, Material 3 (1.4.0), Material Icons Extended |
| activity-compose / core-ktx | 1.13.0 / 1.19.1 | wie Playground |
| lifecycle (runtime-compose, viewmodel-compose) | 2.11.0 | ViewModel, `collectAsStateWithLifecycle` |
| navigation-compose | 2.10.2 | Navigation (String-Routen) |
| appcompat | 1.8.0 | Sprachwechsel in der App (`AppCompatDelegate.setApplicationLocales`) |
| CameraX (core, camera2, lifecycle, view) | 1.7.0 | Kamera-Vorschau und Bildanalyse |
| ML Kit Barcode Scanning | 17.3.0 | Barcode-Erkennung auf dem Gerät (Modell in der App, offline) |
| supabase-kt (BOM) | 3.9.0 | postgrest-kt, auth-kt, realtime-kt |
| Ktor Client OkHttp | 3.6.0 | HTTP/WebSocket-Engine für supabase-kt (gleiche Version wie supabase-kt) |
| kotlinx-serialization-json | 1.11.0 | DTOs, Open-Food-Facts-JSON |
| JUnit 4, kotlinx-coroutines-test | 4.13.2, 1.11.0 | Unit-Tests |

## In Android Studio öffnen

1. Android Studio (aktuelle Version, muss AGP 9.5 unterstützen) über die JetBrains Toolbox installieren,
   beim ersten Start das SDK-Setup durchlaufen (Lizenzen dort selbst bestätigen).
2. **File → Open** und den Ordner `projects\haushalts-app\app` wählen (nicht `app\app`).
3. Gradle-Sync abwarten. Das Projekt nutzt wie Webers Playground den Gradle-Wrapper 9.8.2 und JDK 25
   (`gradle/gradle-daemon-jvm.properties`). Fehlende SDK-Plattform 37 bietet Android Studio zum Installieren an.
4. Android Studio legt `local.properties` mit `sdk.dir` selbst an.

### Supabase verbinden (optional)

Ohne Einträge läuft die App im Demo-Modus. Für das echte Backend in `app\local.properties` ergänzen
(Vorlage: `local.properties.example`):

```
SUPABASE_URL=https://<projekt-ref>.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_...
```

Nur den **Publishable Key** (früher „anon key“) eintragen, nie den Secret/service_role-Key. `local.properties` wird
nicht eingecheckt. Danach **Sync** und neu bauen (die Werte landen in `BuildConfig`).
Voraussetzung im Supabase-Projekt: `supabase/schema.sql` eingespielt; Auth → E-Mail-Anmeldung aktiv. Ist
„Confirm email“ an, zeigt die App nach dem Registrieren einen Hinweis.

## Starten

- **Emulator:** Device Manager → „Small Phone“ (siehe Webers Anleitung). Kamera im Emulator ist eine Testszene;
  den Barcode im Scanner unten von Hand eingeben, z. B. `3017620422003` (bekannter Demo-Artikel) oder einen anderen EAN.
- **Gerät (Demo):** Entwickleroptionen + USB-Debugging aktivieren, per USB verbinden, oben das Gerät wählen, ▶.
- Demo-Anmeldung: Buttons auf dem Anmeldebildschirm oder `moe@demo.de` / `astrid@demo.de` / `mama@demo.de` /
  `samir@demo.de` mit beliebigem Passwort ab 6 Zeichen. Die Namen „Samir“ (Stiefvater) und die Haushaltsnamen sind
  Platzhalter in `DemoData.kt`.
- Sprache: Einstellungen → „العربية“; die App startet die Activity neu und spiegelt das Layout (RTL).

## Tests

```
.\gradlew.bat testDebugUnitTest
```

oder in Android Studio Rechtsklick auf `app/src/test` → *Run Tests*. Testfälle (für die Abgabe):

| Testklasse | prüft |
|---|---|
| `DemoRepositoryTest` | RLS-Nachbildung (jeder sieht nur seine Haushalte), Zuordnung Eintrag→Artikel, Abhaken setzt „zuletzt gekauft“, `refresh_auto_list` genau einmal, Eindeutigkeit Name/Barcode, Beitreten per Code, nur Besitzer legt Bot-Bewohner an, Telegram-Code |
| `ShoppingListViewModelTest` | Automatik beim Öffnen, Schnell-Hinzufügen, Abhaken mit einem Tap, Löschen + Rückgängig, Vorschläge, Haushaltswechsel, Live-Änderungen anderer (Bot), Aufräumen |
| `ItemsViewModelTest` | Sortierung nach Fälligkeit, Filter, auf die Liste, Validierung, Anlegen fix, vom Scanner vorbelegt, Bearbeiten/Löschen |
| `ScannerViewModelTest` | eigener Artikel per Barcode, Open Food Facts (Fake), Doppel-Treffer ignorieren, Quelle `scan`, Netzwerkfehler, Handeingabe |
| `FinanceViewModelTest` | Monatssumme, Vormonat, Budget (nur Besitzer), Einkauf erfassen |
| `SettingsViewModelTest` | Einladungscode, Telegram-Code, Bewohner ohne App, Rechte, Abmelden |
| `AuthAndSetupViewModelTest`, `AppViewModelTest` | Eingabeprüfung, Anmelden, Registrieren + Haushalt anlegen, Beitreten, Haushaltswechsel |
| `QuickAddParserTest`, `FinanceCalculatorTest`, `OpenFoodFactsParseTest` | reine Logik |

## Beim ersten Build prüfen

Das Projekt wurde ohne Android SDK geschrieben und noch **nie kompiliert**. Diese Stellen zuerst ansehen, falls der Build
oder Start scheitert:

1. **Gradle-Sync / Versionen:** AGP 9.5.3 + Kotlin 2.4.21 + Gradle 9.8.2 stammen aus Webers Playground. Meldet
   Android Studio „AGP version not supported“, Android Studio aktualisieren (nicht AGP herunterstufen).
2. **Serialization-Plugin mit eingebautem Kotlin von AGP 9:** `org.jetbrains.kotlin.plugin.serialization` 2.4.21 in
   `app/build.gradle.kts`. Falls es mit dem eingebauten Kotlin kollidiert, die Fehlermeldung prüfen.
3. **Java 17 statt 11:** `compileOptions` steht auf 17 (supabase-kt/Ktor). Fehler „Cannot inline bytecode built
   with JVM target …“ deuten auf eine falsche JVM-Zielversion hin.
4. **supabase-kt 3.9.0** (`SupabaseRepository.kt`): APIs gegen die Quelltexte geprüft (`signInWith(Email)`,
   `from().select{}`, `postgrest.rpc()`, `channel().postgresChangeFlow<PostgresAction>()`). Im Demo-Modus wird die
   Klasse nicht instanziiert, Laufzeitfehler dort zeigen sich erst mit Backend.
5. **CameraX/ML Kit** (`ScannerScreen.kt`, `BarcodeAnalyzer.kt`): `ProcessCameraProvider.getInstance()` liefert eine
   `ListenableFuture` (Guava). Falls „Cannot access class ListenableFuture“ kommt, `com.google.guava:listenablefuture`
   bzw. `androidx.concurrent:concurrent-futures-ktx` ergänzen. `@androidx.annotation.OptIn(ExperimentalGetImage::class)`
   kann Lint-Warnungen erzeugen.
6. **Material 3 1.4:** `SwipeToDismissBox(onDismiss = …)` und `TopAppBar` (Opt-in `ExperimentalMaterial3Api`) sind
   gegen die Quellen geprüft; Warnungen zu veralteten APIs sind unkritisch.
7. **Sprachwechsel:** `MainActivity` ist eine `AppCompatActivity` mit AppCompat-Theme, `locales_config.xml` und
   `AppLocalesMetadataHolderService` im Manifest. Unter Android 13+ erscheint die Sprache auch in den
   System-Einstellungen der App.
8. **Fehlermeldungen aus dem Repository** (z. B. „Ungültiger Einladungscode“) sind derzeit nur deutsch, auch in der
   arabischen Oberfläche.
9. **Realtime:** `list_entries`, `items`, `purchases`, `members` müssen in der Publication `supabase_realtime` sein
   (steht in `schema.sql`). Die Haushaltsliste selbst wird nicht live aktualisiert (nur nach eigenen Aktionen).

## Offen / nächste Schritte

- Einkauf direkt aus abgehakten Listeneinträgen erzeugen (`purchase_items`, `purchase_id` am Eintrag)
- Offline-Cache (O4), Push bei neuen Einträgen (O3), Ausgleich zwischen Bewohnern (O5)
- Datumsauswahl im Einkauf (aktuell heute/gestern/vorgestern)
- Instrumentierte UI-Tests (Compose UI Test) für Liste und Scanner
