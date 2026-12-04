# Haushalts-App – Studienprojekt Mobile Computing (WiSe 2026/27)

Einzelprojekt von Moe für Mobile Computing bei M.Sc. Yannick Weber (HAW Landshut). Arbeitstitel „Haushalts-App“.

## Idee
Haushalts-Organisation für **mehrere Haushalte** (Moes Haushalt bzw. der seiner Freundin, der Haushalt seiner Mutter):
- Artikel anlegen: **fix/wiederkehrend** (Intervall) oder **einmalig**, auch per **Barcode-Scan**
- gemeinsame Einkaufsliste je Haushalt, live synchron; fixe Artikel kommen **automatisch** auf die Liste
- Einkäufe erfassen (wer, wo, wie viel) und **Finanzübersicht** je Haushalt
- Bewohner ohne App melden per **Chat-Bot (n8n)**: Text oder Sprachnachricht, in jeder Sprache (z. B. Arabisch); der Bot trägt in die Liste des richtigen Haushalts ein

## Nutzer (5)
Moe (Bewohner in beiden Haushalten, wechselt in der App), Astrid (Freundin, nur Haushalt A „Wohnung Astrid“), Mama (nur Haushalt B, **App auf Arabisch/RTL**, schickt Sprachnachrichten), Stiefvater (nur Haushalt B). Jeder sieht nur seine Haushalte (RLS).

## Entscheidungen
- **Android nativ: Kotlin + Jetpack Compose** (Kursinhalt). iOS nativ verworfen: braucht Mac/Xcode, Sideloading mit kostenloser Apple-ID läuft nach 7 Tagen ab.
- Demo in der Präsentation muss auf einem **physischen Android-Gerät** laufen.
- App zweisprachig: `values` (de) und `values-ar` (ar, RTL), Sprache je Nutzer.
- iOS-Web-App (PWA) nur als klickbares Mockup bzw. optionale Zusatzanforderung.
- Backend: **Supabase**, Projekt `haushalts-app` (Ref `iunurbwyekxpcekstzxx`, eu-west-1, Micro) in der Organisation „Moe“ (Pro seit 03.12.2026, versehentlich gebucht; Plan: bis 07.12. finanzatelier pausieren und „Moe“ auf Free stellen, Widerruf an support@supabase.com). Der Supabase-Connector bleibt auf der alten Organisation (AutoSuchApp, finanzatelier); dieses Projekt wird über `supabase\db.py` verwaltet (Session-Pooler, Passwort aus Tresor: `apply`, `check`, `backup`, `restore`). Schemaänderungen: `schema.sql` anpassen **und** als Datei in `supabase\migrations\` mit `db.py apply` einspielen. Integrationstest `supabase\test_db.py` (40 Fälle, zurückgerollte Transaktion, Testfälle in `docs\testfaelle.md`) nach jeder Schemaänderung laufen lassen, danach `supabase\test_api.py` (Data API + Realtime mit den Testkonten `test-a`/`test-b@haushalt-app.test`, ohne Passwort, Sitzung per Admin-Magic-Link; erneuert die Testdaten für `SupabaseDtoTest`) und die Gradle-Tests. Auth: „Confirm email“ ist aus (seit 04.12.2026). Backups nach `E:\Backups\haushalts-app\`, täglich 03:30 per Windows-Aufgabe „Haushalts-App Backup“ (pythonw, verpasste Läufe werden nachgeholt, Log `%LOCALAPPDATA%\haushalts-bot\backup.log`). Secret Keys (`sb_secret_…`) lehnt Supabase bei Browser-User-Agent mit 401 ab: eigenen User-Agent setzen.
- Bot: **Telegram** (WhatsApp optional). Kein öffentlicher Port: Python-Brücke (`bot\bridge.py`) pollt Telegram, schreibt Sprachnachrichten lokal mit faster-whisper ab (GTX 1080 Ti, CPU-Fallback) und ruft den lokalen n8n-Webhook auf. n8n-Workflow: `bot_context` → **Claude-API** (strukturierte JSON-Ausgabe, Modell in `bot\settings.json`, Standard `claude-opus-5-5`; `claude-haiku-5-5` deutlich günstiger, Wahl liegt bei Moe) → `bot_apply` → Antwort. Codex/ChatGPT- oder Claude-Abo sind als API für n8n nicht nutzbar.
- n8n 2.50.6 global per npm, nur 127.0.0.1:5678, Daten in `~\.n8n`, Logs in `%LOCALAPPDATA%\haushalts-bot`. Keys nur per Umgebungsvariable aus dem Windows-Tresor (`bot\start-bot.ps1`), Webhook-Secret wird bei jedem Start neu erzeugt. Workflows werden aus `n8n\build_workflows.py` erzeugt und per `n8n import:workflow` eingespielt; Änderungen dort machen, nicht nur in der n8n-Oberfläche.

## Termine
- **04.12.2026, 12:50, J119:** Pitch nachholen = Milestone 1 (Weber ab 12:00 da). Vorlesung ist am selben Tag dorthin verschoben.
- **18.12.2026:** Praktikum, Milestone 2
- **10.01.2027, 23:59:** Abgabe als ZIP in Moodle (Code + Testdaten, 1–2 Seiten Designbeschreibung in 12 pt mit umgesetzten optionalen Anforderungen und „was ich anders machen würde“, Folien, Testfälle)
- **13.01.2027, 10:30–12:00 oder 15.01.2027, 12:50–16:00:** Projektpräsentation mit Demo (Termin in Moodle „Terminwahl Projektpräsentation“ wählen, offen bis 10.01.2027); 15.01. ist auch das letzte Praktikum
- **25.01.–13.02.2027:** Prüfungszeitraum, darin die **Klausur** (genauer Termin im Prüfungsplan der Fakultät, für WiSe 2026/27 Stand 04.12. noch nicht veröffentlicht)

## Prüfung und Bewertung
Modul **IM130 Mobile Computing**, Pflichtmodul Master Informatik, 5 ECTS. Laut Studien- und Prüfungsplan (Stand 25.11.2026) und Webers Einführungsfolien eine **Portfolioprüfung**:
- **Klausur, 90 Minuten: 65 %** der Modulnote. Hilfsmittel: 1 DIN-A4-Blatt, beliebig beschrieben oder bedruckt. Stoff: Skripte (Kotlin, Android-Grundlagen, Jetpack Compose, Concurrency, …).
- **Studienprojekt (Ausarbeitung): 35 %**, innerhalb des Projekts je 25 %: Themenfindung (Pain-Points, Use-Cases, funktionale/nicht-funktionale Anforderungen, Mock-ups, Lösungsideen) · Dokumentation · Präsentation · Umsetzung (Milestones M1–M4).
- Praktikum: kein Leistungsnachweis, nur Feedbackgespräche zu den Milestones.
Prüfungsanmeldung war 05.–12.11.2026 in PRIMUSS (Moe prüft, ob er angemeldet ist).

## Quellen
- Kursarchiv: `C:\Users\Moe\OneDrive\Uni OneDrive Ordner\Moodle-Archiv\2026_27 WiSe Mobile Computing (Weber)\` (Skripte: Kotlin, Android-Grundlagen, Jetpack Compose, Concurrency; Projekt-PDF unter `03 Projekt\`)
- Webers Beispiele: `...\Moodle-Archiv\_Web\github.com\AcidSepp\` (`kotlin-examples.zip`, `mobileComputing-playground.zip`)
- Setup-Anleitung: `...\Moodle-Archiv\_Web\acidsepp.github.io\sites\mobileComputingWindows.md`

## Ordner
Git-Repo: https://github.com/moebakr/haushalt-app (öffentlich, Branch `main`). Keine Secrets und keine persönlichen Notizen committen (`docs/heute-abend.md` ist ignoriert). Pages: Moes GitHub-Konto hat eine Abrechnungssperre (Actions-Jobs starten nicht, Kosten 0 $), deshalb kommt die Web-App aus dem Branch `gh-pages` (= Inhalt von `web\`, Pages-Quelle „Deploy from a branch“, `gh-pages` / root) auf https://moebakr.github.io/haushalt-app/. Nach Änderungen in `web\` aktualisieren: `git push origin "$(git subtree split --prefix=web):gh-pages"`. `.github\workflows\pages.yml` bleibt für später (Quelle „GitHub Actions“), wenn die Sperre weg ist.
- `web\` iPhone-Web-App (PWA, seit 04.12.2026 funktionsfähig): Anmelden, Haushalte, Einkaufsliste mit Live-Sync, DE/AR; supabase-js@2 vom CDN, `quickadd.js` = Port von QuickAddParser. Lokal testen: `.claude\launch.json` im PC-Manager („web-app“, Port 5173)
- Demo-APK ohne Backend: `gradlew.bat assembleDebug -Pdemo`; fertige APKs (DEMO/LIVE) in `OneDrive\Haushalts-App APK\`
- `docs\` Pitch (`pitch.md`), Checkliste (`heute-abend.md`), später Designbeschreibung, Testfälle
- `app\` Android-Projekt (Kotlin/Compose, Demo-Repository ohne Backend lauffähig)
- `supabase\schema.sql` Datenbank, RLS, RPCs für App und Bot
- `n8n\` Workflow-Generator und `workflows\*.json`
- `bot\` Telegram-Brücke, `settings.json` (Supabase-URL, Modelle, keine Secrets), `start-bot.ps1` / `stop-bot.ps1`, eigenes `.venv`
- `mockup\design-canvas\` Quelle des klickbaren Mockups (Design-Canvas https://claude.ai/artifact/NzArUBKGXXcxQGDGdTLDeP)

## Secrets (Windows-Tresor, Dienst pc-manager)
`anthropic-api-key`, `telegram-bot-token`, `haushalt-supabase-secret-key`, `haushalt-supabase-db-password` (setzt Moe selbst).

## Offen
- Anthropic-Key und Telegram-Token fehlen noch, dann Bot Ende-zu-Ende testen
- Android-Testgerät für die Demo
- Android-App baut (63 Unit-Tests grün) und läuft im Emulator (Android Studio installiert, VT-x im BIOS an, AVD `Medium_Phone_API_37.0`); Konto in der App legt Moe selbst an
- Autostart von n8n und Brücke bei Windows-Anmeldung (Aufgabenplanung), falls gewünscht
