# Testfälle

Vier Ebenen: Datenbanktests und API-/Realtime-Tests gegen das echte Supabase-Projekt, Unit-Tests der Android-App und manuelle Tests auf dem Gerät.

| Ebene | Werkzeug | Stand 04.12.2026 |
|---|---|---|
| Datenbank (Rechte, RLS, RPCs, Trigger, Bot) | `supabase/test_db.py` | 40/40 |
| Öffentliche API und Realtime (wie die App) | `supabase/test_api.py` | 15/15, Live-Sync 0,5–0,9 s |
| Android-App (Unit-Tests) | `gradlew testDebugUnitTest` | 69/69 |
| Gerät (manuell, M2) | Abschnitt 4 | offen |

## 1. Datenbank (automatisch, `supabase/test_db.py`)

```powershell
bot\.venv\Scripts\python.exe supabase\test_db.py
```

Läuft gegen das echte Supabase-Projekt in **einer Transaktion, die am Ende zurückgerollt wird**. Es bleiben keine Testdaten und keine Testkonten zurück. Drei Nutzer (Moe, Astrid, Mama) werden so simuliert wie bei echten API-Anfragen: JWT-Claims und Rolle `authenticated`, `anon` oder `service_role` (n8n).

Stand 04.12.2026: **40/40 bestanden.** T27 hat eine echte Sicherheitslücke gefunden (siehe unten).

| Nr. | Prüfung | Anf. |
|---|---|---|
| T01 | Haushalt anlegen liefert 6-stelligen Einladungscode | F1 |
| T02 | Wer den Haushalt anlegt, ist Besitzer | F1 |
| T03 | Beitreten per Einladungscode (Groß/Klein und Leerzeichen egal) | F1 |
| T04 | Ungültiger Einladungscode wird abgelehnt | F1 |
| T05 | Moe sieht beide Haushalte | F1, NF1 |
| T06 | Astrid sieht nur ihren Haushalt | NF1 |
| T07 | Mama sieht nur ihren Haushalt | NF1 |
| T08 | Fremde Bewohnerliste ist unsichtbar | NF1 |
| T09 | In fremden Haushalt schreiben wird abgelehnt | NF1 |
| T10 | Nur der Besitzer ändert das Budget (Mitglied: 0 Zeilen) | NF1 |
| T11 | Besitzer ändert das Budget | F8 |
| T12 | Ohne Anmeldung: keine Funktionen aufrufbar | NF1 |
| T13 | Ohne Anmeldung: keine Daten sichtbar | NF1 |
| T14 | Artikelname je Haushalt eindeutig (Groß/Klein egal) | F2 |
| T15 | Gleicher Artikelname in anderem Haushalt erlaubt | F2 |
| T16 | Barcode je Haushalt eindeutig | F3 |
| T17 | Intervall muss zwischen 1 und 365 Tagen liegen | F2 |
| T18 | Listeneintrag wird über den Namen dem Artikel zugeordnet | F4 |
| T19 | Abhaken setzt Zeitpunkt und „zuletzt gekauft“ am Artikel | F4, F5 |
| T20 | Wieder öffnen löscht Zeitpunkt und Person | F4 |
| T21 | Fällige fixe Artikel kommen genau einmal auf die Liste | F5 |
| T22 | Auto-Liste wirkt nur auf eigene Haushalte | F5, NF1 |
| T23 | Täglicher Lauf (service_role, n8n) füllt alle Haushalte | F5 |
| T24 | Nur der Besitzer legt Bewohner ohne App an | F6 |
| T25 | Bewohner ohne App hat kein Konto | F6 |
| T26 | Verknüpfungscode ist 6-stellig | F6 |
| T27 | Fremde Verknüpfungscodes erzeugen ist verboten | F6, NF1 |
| T28 | App-Nutzer können Bot-Funktionen nicht aufrufen | NF1 |
| T29 | `/start <Code>` verknüpft Telegram mit dem Bewohner | F6 |
| T30 | Verknüpfungscode gilt nur einmal | F6 |
| T31 | Unbekannte Telegram-Nutzer gelten als nicht verknüpft | F6 |
| T32 | Bot-Kontext enthält Haushalt, offene Liste und Artikel | F6 |
| T33 | Bot trägt ein und erfasst einen Einkauf | F6, F7 |
| T34 | Bot hakt ab; Unbekanntes löschen ändert nichts | F6 |
| T35 | Bot-Eintrag ist in der App sichtbar (Quelle bot, erledigt von Opa) | F4, F6 |
| T36 | Finanzübersicht zeigt den Bot-Einkauf | F8 |
| T37 | Fremde Ausgaben sind unsichtbar | F8, NF1 |
| T38 | Ein Telegram-Konto in zwei Haushalten: zuletzt verknüpfter ist aktiv | F6 |
| T39 | Haushalt per Bot wechseln, danach landet der Eintrag dort | F6 |
| T40 | Der Wechsel bleibt für die nächste Nachricht gespeichert | F6 |

**Gefundener Fehler (T27):** `create_link_code` prüfte `m.user_id = auth.uid()`. Bewohner ohne App haben `user_id = null`, dadurch war die ganze Bedingung `null` und die Ausnahme wurde nie ausgelöst. Jeder angemeldete Nutzer hätte für fremde Bot-Bewohner einen Telegram-Code erzeugen und über den Bot in deren Haushalt schreiben können. Behoben mit `coalesce(..., false)` in `schema.sql` und `supabase/migrations/20261204_create_link_code_fix.sql`. Das Demo-Repository der App hatte den Fehler nicht; ein passender Unit-Test sichert das jetzt ab.

## 2. Öffentliche API und Realtime (automatisch, `supabase/test_api.py`)

```powershell
bot\.venv\Scripts\python.exe supabase\test_api.py
```

Geht den Weg der App: Registrierung, Data API (PostgREST) mit echtem Nutzer-Token, Realtime über WebSocket mit denselben zwei Abos wie `SupabaseRepository` (gefiltert nach Haushalt, Löschungen ungefiltert). Zwei feste Testkonten `test-a@haushalt-app.test` und `test-b@haushalt-app.test` ohne Passwort; die Sitzungen entstehen über einen Admin-Magic-Link mit dem Secret Key aus dem Windows-Tresor. Der Testhaushalt wird am Ende gelöscht, das Konto aus API-01 ebenfalls. Nebenbei speichert der Test echte API-Antworten als Testdaten für die App (`app/app/src/test/resources/supabase/`, geprüft von `SupabaseDtoTest`).

| Nr. | Prüfung | Anf. |
|---|---|---|
| API-01 | Registrieren liefert sofort eine Sitzung („Confirm email“ aus) | F1 |
| API-02 | Ohne Anmeldung liefert die Data API keine Haushalte | NF1 |
| API-03 | Ohne Anmeldung kein Haushalt anlegbar | NF1 |
| API-04 | Testkonten angemeldet | F1 |
| API-05 | Haushalt über die Data API anlegen | F1 |
| API-06 | Zweites Konto tritt per Einladungscode bei | F1 |
| API-07 | Realtime-Abo mit Nutzer-Token aktiv (beide Abos) | F4 |
| API-08 | Neuer Eintrag kommt live beim anderen Konto an | F4 |
| API-09 | … in unter 2 Sekunden inkl. Speichern (gemessen 0,92 s) | NF2 |
| API-10 | Abhaken kommt live an (0,71 s) | F4, NF2 |
| API-11 | Löschen kommt live an (0,52 s) | F4, NF2 |
| API-12 | Ohne Anmeldung kommen keine Live-Daten an (RLS gilt auch für Realtime) | NF1 |
| API-13 | Lösch-Ereignisse verraten höchstens die ID | NF1 |
| API-14 | Besitzer löscht den Testhaushalt mit allen Einträgen | F1 |
| API-15 | Echte API-Antworten als Testdaten für die App gespeichert | NF6 |

## 3. Android-App (automatisch, Unit-Tests)

```powershell
cd app; .\gradlew.bat testDebugUnitTest
```

Stand 04.12.2026: **69 Tests in 12 Klassen, alle grün.**

| Klasse | Tests | Inhalt |
|---|---|---|
| `SupabaseDtoTest` | 5 | Echte API-Antworten (aus `test_api.py`) mit den DTOs und der JSON-Einstellung der App lesen |
| `DemoRepositoryTest` | 13 | Demo-Backend bildet die Regeln aus `schema.sql` nach (RLS, Eindeutigkeit, Auto-Liste, Codes) |
| `ShoppingListViewModelTest` | 8 | Auto-Ergänzung, Schnelleingabe, Abhaken mit einem Tap, Löschen mit Rückgängig, Haushaltswechsel, Live-Änderungen anderer |
| `QuickAddParserTest` | 7 | „2 l Milch“, „500 g Mehl“, arabische Ziffern |
| `ItemsViewModelTest` | 7 | Filter, Überfällige oben, anlegen/ändern/löschen, Pflichtfelder, vom Scanner vorbelegt |
| `ScannerViewModelTest` | 6 | Bekannter Barcode ohne Internet, Open Food Facts, Netzwerkfehler, Handeingabe |
| `SettingsViewModelTest` | 5 | Einladungscode, Bewohner ohne App, Telegram-Code, Rechte, Abmelden |
| `AppViewModelTest` | 4 | Anmeldestatus, zwei Haushalte wechseln, fremde Auswahl korrigieren, Abmelden |
| `AuthAndSetupViewModelTest` | 4 | Eingabeprüfung, Anmelden, Registrieren, Haushalt anlegen/beitreten |
| `FinanceViewModelTest` | 4 | Monatsübersicht mit Budget, Monat wechseln, Budget nur Besitzer, Einkauf erfassen |
| `OpenFoodFactsParseTest` | 3 | Antwort von Open Food Facts lesen |
| `FinanceCalculatorTest` | 3 | Summen je Kategorie und Bewohner |

## 4. Manuell auf dem Gerät (Meilenstein 2)

Voraussetzung: App mit echtem Supabase-Projekt (`local.properties`), zwei Geräte oder Gerät + Emulator.

| Nr. | Schritte | Erwartet | Anf. |
|---|---|---|---|
| M01 | Registrieren mit neuer E-Mail, ggf. Bestätigungslink öffnen, anmelden | Startet in „Haushalt anlegen oder beitreten“ | F1 |
| M02 | Haushalt „Wohnung“ anlegen | Einladungscode wird angezeigt | F1 |
| M03 | Zweites Gerät: anderes Konto, mit dem Code beitreten | Gleicher Haushalt, beide Bewohner sichtbar | F1 |
| M04 | Gerät 1: „2 l Milch“ eingeben | Erscheint auf Gerät 2 in unter 2 s | F4, NF2 |
| M05 | Gerät 2: Milch abhaken; danach einen Eintrag löschen | Beides auf Gerät 1 in unter 2 s | F4, NF2 |
| M06 | Fixen Artikel mit Intervall anlegen, bearbeiten | Gespeichert, Intervall Pflicht | F2 |
| M07 | Barcode einer Nutella scannen | Name von Open Food Facts vorausgefüllt | F3 |
| M08 | Moe tritt zweitem Haushalt bei, oben umschalten | Liste wechselt, fremde Einträge unsichtbar | F1, NF1 |
| M09 | Sprache auf Arabisch stellen | Oberfläche arabisch, von rechts nach links | F9 |
| M10 | Flugmodus an, Eintrag hinzufügen, Flugmodus aus | Verständliche Fehlermeldung, danach normal weiter | NF3 |
