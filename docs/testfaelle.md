# Testfälle

Drei Ebenen: automatische Datenbanktests gegen das echte Supabase-Projekt, Unit-Tests der Android-App und manuelle Tests auf dem Gerät.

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

## 2. Android-App (automatisch, Unit-Tests)

```powershell
cd app; .\gradlew.bat testDebugUnitTest
```

Stand 04.12.2026: **64 Tests in 11 Klassen, alle grün.**

| Klasse | Tests | Inhalt |
|---|---|---|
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

## 3. Manuell auf dem Gerät (Meilenstein 2)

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
