# Haushalts-App

Einkaufsliste, Vorrat und Ausgaben für mehrere Haushalte. Wer die App nicht öffnen will, schreibt einem Telegram-Bot eine Text- oder Sprachnachricht, in jeder Sprache (getestet für Deutsch und Arabisch). Studienprojekt im Modul Mobile Computing, HAW Landshut, WiSe 2026/27.

## Bestandteile

| Ordner | Inhalt |
|---|---|
| [`app/`](app/) | **Android-App** (Kotlin, Jetpack Compose, Material 3, MVVM). Hauptanwendung. Läuft ohne Backend im Demo-Modus. Details: [app/README.md](app/README.md) |
| [`web/`](web/) | **Web-App für iPhones** (PWA), wird über GitHub Pages veröffentlicht. Noch eine Startseite, die eigentliche App folgt. |
| [`supabase/`](supabase/) | Datenbank: Tabellen, Row Level Security je Haushalt, RPC-Funktionen für App und Bot (`schema.sql`) |
| [`n8n/`](n8n/) | Bot-Logik als n8n-Workflows: Kontext laden, Claude-API erkennt Aktionen, in Supabase schreiben. Erzeugt von `build_workflows.py` |
| [`bot/`](bot/) | Telegram-Brücke in Python: Long-Polling, Sprachnachrichten lokal mit faster-whisper abschreiben, Start-/Stopp-Skripte |
| [`mockup/`](mockup/) | Quelle des klickbaren Mockups (Deutsch und Arabisch) |
| [`docs/`](docs/) | Pitch, Anforderungen, später Designbeschreibung und Testfälle |

## Architektur

```
Android-App ──┐
              ├── supabase-kt / REST ──▶ Supabase (Postgres, Auth, Realtime, RLS)
Web-App ──────┘                                   ▲
                                                  │ RPC bot_context / bot_apply
Telegram ◀──▶ Brücke (Python, lokal) ──▶ n8n (lokal) ──▶ Claude-API
               Whisper für Sprachnachrichten
```

## GitHub Pages

Die Web-App in `web/` wird bei jedem Push auf `main` von `.github/workflows/pages.yml` veröffentlicht.
Einmalig einschalten: **Settings › Pages › Build and deployment › Source: GitHub Actions**.

## Keine Secrets im Repo

API-Keys und Tokens liegen nur im Windows-Anmeldeinformationsspeicher und werden zur Laufzeit gelesen (`bot/start-bot.ps1`). Die Android-App liest Supabase-URL und öffentlichen Key aus `app/local.properties`, die nicht eingecheckt wird.
