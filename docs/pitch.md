# Pitch-Entwurf: Haushalts-App (Arbeitstitel)

Mobile Computing WiSe 2026/27 · Mohammed Bakr · Einzelprojekt · Milestone 1 am 04.12.2026

## 1. Idee in einem Satz
Eine Android-App, mit der mehrere Haushalte Einkaufsliste, Vorräte und Ausgaben gemeinsam verwalten. Wer die App nicht nutzen will, meldet Bedarf einfach per Chat- oder Sprachnachricht an einen Bot, in jeder Sprache.

## 2. Pain-Points
1. **Einkaufsbedarf ist verstreut:** Zettel, WhatsApp-Nachrichten, „hab ich mir gemerkt“. Dinge werden vergessen oder doppelt gekauft.
2. **Verbrauchsartikel gehen unbemerkt aus:** Klopapier, Waschmittel, Reis. Gemerkt wird es erst, wenn es leer ist.
3. **Nicht jeder nutzt eine neue App:** Meine Mutter schreibt lieber eine Sprachnachricht auf Arabisch, meine Freundin eine kurze Nachricht. Die Hürde einer neuen App verhindert die Nutzung.
4. **Keine Übersicht über Haushaltskosten:** Wer hat was gekauft, wie viel geben wir im Monat aus, wofür?
5. **Mehrere Haushalte:** Ich bin in zwei Haushalten unterwegs. Listen und Ausgaben müssen sauber getrennt bleiben.

## 3. Personas
Fünf Nutzer in zwei Haushalten:
- **Moe** (App-Nutzer, verwaltet beide Haushalte): pendelt zwischen Haushalt A und B, wechselt in der App den Haushalt, scannt Artikel, erfasst Einkäufe, will die Finanzübersicht.
- **Freundin** (nur Haushalt A): nutzt App und Chat, schreibt kurz: „Milch ist leer“.
- **Mutter** (nur Haushalt B): spricht Arabisch, sieht die App auf **Arabisch (von rechts nach links)** und schickt lieber eine Sprachnachricht: „Wir brauchen Reis und Öl“.
- **Stiefvater** (nur Haushalt B): fragt im Chat: „Was steht noch auf der Liste?“
Jeder sieht nur die Haushalte, in denen er Bewohner ist.

## 4. Use-Cases
| Nr. | Use-Case | Akteur |
|---|---|---|
| UC1 | Haushalt anlegen, Bewohner per Code einladen, Chat-Konto des Bewohners verknüpfen | Moe |
| UC2 | Artikel anlegen: **fix** (wiederkehrend, Intervall) oder **einmalig**, optional per **Barcode-Scan** (Produktname automatisch) | App-Nutzer |
| UC3 | Einkaufsliste ansehen, beim Einkaufen abhaken, live für alle Bewohner | App-Nutzer |
| UC4 | Bedarf per **Chat/Sprachnachricht** melden; der Bot erkennt Artikel und Menge, trägt sie in die Liste des richtigen Haushalts ein und bestätigt | Bewohner ohne App |
| UC5 | Fixe Artikel landen nach Ablauf ihres Intervalls **automatisch** auf der Liste | System |
| UC6 | Einkauf erfassen: gekaufte Artikel, Preis bzw. Gesamtbetrag, Geschäft, wer bezahlt hat | App-Nutzer |
| UC7 | **Finanzübersicht**: Ausgaben je Monat, Kategorie und Bewohner, Budget je Haushalt | App-Nutzer |
| UC8 | Zwischen Haushalten wechseln | App-Nutzer |

## 5. Funktionale Anforderungen
**Muss**
- F1 Konten und mehrere Haushalte mit Bewohnern; Daten strikt je Haushalt getrennt
- F2 Artikel mit Typ fix/einmalig, Kategorie, Menge, Intervall bei fixen Artikeln
- F3 Barcode-Scan mit der Kamera, Produktname über Open Food Facts
- F4 Gemeinsame Einkaufsliste mit Echtzeit-Synchronisierung
- F5 Automatisches Nachtragen fixer Artikel nach Intervall
- F6 Chat-Bot (Telegram) für Text- und Sprachnachrichten, mehrsprachig (DE, AR), schreibt in den richtigen Haushalt
- F7 Einkäufe mit Betrag, Geschäft und Zahler erfassen
- F8 Finanzübersicht je Haushalt (Monat, Kategorie, Bewohner)
- F9 App-Oberfläche auf Deutsch und Arabisch (Rechts-nach-links-Layout), Sprache je Nutzer umstellbar

**Optional**
- O1 WhatsApp statt bzw. zusätzlich zu Telegram (WhatsApp Business Cloud API)
- O2 Kassenbon fotografieren, Betrag und Artikel automatisch erkennen
- O3 Push-Benachrichtigung bei neuen Listeneinträgen
- O4 Offline-Modus mit lokalem Cache
- O5 Auslagen zwischen Bewohnern ausgleichen (wer schuldet wem)
- O6 iOS-Web-App (PWA) auf denselben Daten
- O7 Bot-Abfragen: „Was steht auf der Liste?“, „Wie viel haben wir diesen Monat ausgegeben?“

## 6. Nicht-funktionale Anforderungen
- NF1 Datenschutz: Bewohner sehen nur ihre eigenen Haushalte (Row Level Security)
- NF2 Änderungen erscheinen bei allen Bewohnern in unter 2 Sekunden
- NF3 Bedienbar beim Einkaufen: große Tap-Flächen, einhändig, Abhaken mit einem Tap
- NF4 Bot antwortet in der Sprache des Bewohners, Sprachnachrichten bis ca. 1 Minute
- NF5 Läuft auf dem Demo-Gerät (Android-Mindestversion je nach Gerät)
- NF6 Wartbarkeit: klare Schichtenarchitektur (MVVM), testbare ViewModels

## 7. Lösungsidee und Architektur
```
 Android-App (Kotlin, Jetpack Compose, MVVM)
        │  supabase-kt (REST + Realtime)
        ▼
 Supabase: Postgres · Auth · Realtime · Row Level Security
        ▲
        │  REST (RPC-Funktionen bot_context / bot_apply)
 n8n (lokal):  Webhook → Kontext laden → Claude-API erkennt Aktionen als JSON
               → in Supabase schreiben → Antwort in der Sprache des Bewohners
        ▲
        │  HTTP nur auf 127.0.0.1
 Telegram-Brücke (Python, lokal): holt Nachrichten per Long-Polling,
               schreibt Sprachnachrichten mit Whisper lokal ab (Grafikkarte)
```
- **App:** Jetpack Compose, Navigation Compose, ViewModel + StateFlow, Coroutines, CameraX + ML Kit Barcode Scanning, Open Food Facts API, Ressourcen `values` und `values-ar` für Deutsch/Arabisch
- **Bot:** kein öffentlicher Server nötig: Die Brücke fragt Telegram selbst ab. Sprachmodell über die Claude-API (strukturierte JSON-Ausgabe), Spracherkennung lokal mit faster-whisper
- **Automatik (F5):** n8n-Zeitplan ruft täglich `refresh_auto_list` auf: fixe Artikel, deren Intervall seit dem letzten Kauf abgelaufen ist, kommen auf die Liste
- **Datenmodell (grob):** Haushalt, Bewohner (mit Chat-ID und Sprache), Artikel, Listeneintrag (Quelle: App/Bot/Auto), Einkauf, Einkaufsposition
- **Abgrenzung:** Bestehende Apps decken jeweils nur einen Teil ab: Einkaufsliste, Vorratsverwaltung oder Ausgaben-Teilen. Neu ist die Kombination mehrerer Haushalte mit Eingabe per Chat/Sprache, ohne dass jeder Bewohner die App bedienen muss.

## 8. Mock-ups
Screens: Einkaufsliste · Barcode-Scanner · Vorrat (fix/einmalig, fällige Artikel) · Einkauf erfassen · Finanzübersicht · Mehr (Sprache, Bewohner, Einladungscode, Telegram verbinden) · Bot-Verlauf (Beispiel DE und AR) · Haushalt wechseln.
Klickbares Mockup (auch auf dem iPhone vorführbar): https://claude.ai/artifact/NzArUBKGXXcxQGDGdTLDeP, drei Prototypen aus Sicht von Moe (Deutsch, zwei Haushalte), Mutter (Arabisch) und Freundin (ein Haushalt), dazu alle Screens auf Deutsch und Arabisch.

## 9. Milestones
| MS | Termin | Inhalt |
|---|---|---|
| M1 | 04.12.2026 | Pitch, Definition M2/M3 |
| M2 | 18.12.2026 | **Kern-App:** Datenmodell und Login, zwei Haushalte mit Bewohnern, Artikel fix/einmalig, Einkaufsliste mit Echtzeit-Sync, Barcode-Scan, Deutsch/Arabisch (F1–F4, F9) |
| M3 | Anfang Jan. (mit Weber abstimmen) | **Bot und Automatik:** Telegram-Bot mit Text und Sprache, DE/AR, automatische Liste für fixe Artikel, Einkäufe erfassen (F5–F7) |
| M4 | bis 10.01.2027 | **Fertig:** Finanzübersicht (F8), Tests, Designbeschreibung, Folien, Demo auf dem Gerät |

## 10. Risiken
- **Umfang allein in rund 5 Wochen:** klare Trennung Muss/Optional, Bot und Finanzen bewusst nach der Kern-App
- **WhatsApp-API aufwendig** (eigene Nummer, Meta-Business-Konto): deshalb zuerst Telegram, WhatsApp optional
- **Spracherkennung Arabisch:** Whisper erkennt Arabisch; der Bot zeigt das Transkript mit an, Fallback ist eine Textnachricht
- **Bot läuft auf meinem PC:** ist der PC aus, antwortet der Bot nicht; die App selbst funktioniert weiter. Später auf einen kleinen Server umziehbar
- **Kosten der Claude-API:** pro Nachricht wenige Cent oder weniger; Ausgabenlimit in der Anthropic-Konsole gesetzt

## 11. Fragen an Herrn Weber
1. Zwischen dem 18.12. und dem 15.01. liegt kein Praktikum, die Abgabe ist am 10.01. Wie werden M3 und M4 abgenommen (Sprechstunde, Zoom)?
2. Ist ein Backend-as-a-Service (Supabase) plus n8n in Ordnung? Bewertet wird vor allem die App, richtig?
3. Wann finden die Projektpräsentationen statt?
