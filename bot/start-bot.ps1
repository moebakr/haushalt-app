<#
Startet den Haushalts-Bot: n8n (nur auf 127.0.0.1:5678) und die Telegram-Brücke.

Aufruf (aus C:\Users\Moe\PC-Manager):
  powershell -ExecutionPolicy Bypass -File .\projects\haushalts-app\bot\start-bot.ps1

Secrets kommen aus dem Windows-Anmeldeinformationsspeicher (Dienst pc-manager) und landen nur als
Umgebungsvariablen in den beiden Prozessen, nie in Dateien, Logs oder Kommandozeilen:
  anthropic-api-key, haushalt-supabase-secret-key, telegram-bot-token
Fehlt eines, startet n8n trotzdem (z. B. für die Ersteinrichtung), der Bot meldet dann Fehler.
Läuft schon eine Instanz, wird sie vorher beendet (stop-bot.ps1).
#>
$ErrorActionPreference = 'Stop'
$botDir = $PSScriptRoot
$appDir = Split-Path -Parent $botDir
$pcmDir = 'C:\Users\Moe\PC-Manager'
$pcmPy = Join-Path $pcmDir '.venv\Scripts\python.exe'
$botPy = Join-Path $botDir '.venv\Scripts\python.exe'
$logDir = Join-Path $env:LOCALAPPDATA 'haushalts-bot'
$pidFile = Join-Path $logDir 'pids.json'
New-Item -ItemType Directory -Force $logDir | Out-Null

& (Join-Path $botDir 'stop-bot.ps1') -Quiet

function Get-PcmSecret([string]$Name) {
    $code = "import sys, keyring; sys.stdout.write(keyring.get_password('pc-manager', sys.argv[1]) or '')"
    $value = & $pcmPy -c $code $Name
    if (-not $value) { Write-Warning "Secret '$Name' fehlt. Setzen: powershell -ExecutionPolicy Bypass -File .\scripts\secret-set.ps1 -Name $Name" }
    return $value
}

$settings = Get-Content (Join-Path $botDir 'settings.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if (-not $settings.supabase_url) { Write-Warning 'supabase_url in bot\settings.json ist leer: der Bot kann Supabase noch nicht erreichen.' }

# --- Werte für beide Prozesse (werden an die Kindprozesse vererbt) ---
$env:HAUSHALT_SUPABASE_URL = "$($settings.supabase_url)".TrimEnd('/')
$env:HAUSHALT_BOT_MODEL = $settings.model
$env:WHISPER_MODEL = $settings.whisper_model
$env:ANTHROPIC_API_KEY = Get-PcmSecret 'anthropic-api-key'
$env:HAUSHALT_SUPABASE_SERVICE_KEY = Get-PcmSecret 'haushalt-supabase-secret-key'
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:BOT_WEBHOOK_SECRET = [Convert]::ToBase64String($bytes)   # gilt nur bis zum nächsten Start

# --- n8n-Einstellungen ---
$env:N8N_LISTEN_ADDRESS = '127.0.0.1'
$env:N8N_HOST = 'localhost'
$env:N8N_PORT = '5678'
$env:N8N_PROTOCOL = 'http'
$env:N8N_BLOCK_ENV_ACCESS_IN_NODE = 'false'      # Workflows lesen die Keys per $env
$env:N8N_DIAGNOSTICS_ENABLED = 'false'
$env:N8N_PERSONALIZATION_ENABLED = 'false'
$env:EXECUTIONS_DATA_PRUNE = 'true'
$env:EXECUTIONS_DATA_MAX_AGE = '168'               # Ausführungen 7 Tage aufheben
$env:GENERIC_TIMEZONE = 'Europe/Berlin'
$env:TZ = 'Europe/Berlin'
$env:N8N_LOG_OUTPUT = 'file'
$env:N8N_LOG_FILE_LOCATION = Join-Path $logDir 'n8n.log'

$n8nBin = Join-Path (& npm root -g) 'n8n\bin\n8n'
if (-not (Test-Path $n8nBin)) { throw 'n8n ist nicht installiert (npm install -g n8n).' }
$node = (Get-Command node).Source
$n8n = Start-Process -FilePath $node -ArgumentList "`"$n8nBin`"", 'start' -WindowStyle Hidden -PassThru
$pids = [ordered]@{ n8n = $n8n.Id; bridge = $null }

Write-Host 'Warte auf n8n ...'
$ready = $false
for ($i = 0; $i -lt 90; $i++) {
    Start-Sleep -Seconds 2
    try { Invoke-WebRequest 'http://127.0.0.1:5678/healthz' -UseBasicParsing -TimeoutSec 2 | Out-Null; $ready = $true; break } catch { }
    if ($n8n.HasExited) { break }
}
if (-not $ready) { $pids | ConvertTo-Json | Set-Content $pidFile -Encoding UTF8; throw "n8n ist nicht hochgekommen, siehe $logDir\n8n.log" }
Write-Host 'n8n läuft: http://localhost:5678'

# --- Telegram-Brücke ---
$names = & $pcmPy (Join-Path $pcmDir 'scripts\pcm_secrets.py') --list
if (-not (Test-Path $botPy)) {
    Write-Warning 'Brücke nicht gestartet: bot\.venv fehlt.'
} elseif ($names -notcontains 'telegram-bot-token') {
    Write-Warning 'Brücke nicht gestartet: Secret telegram-bot-token fehlt.'
} else {
    $bridge = Start-Process -FilePath $botPy -ArgumentList "`"$(Join-Path $botDir 'bridge.py')`"" -WindowStyle Hidden -PassThru
    $pids.bridge = $bridge.Id
    Write-Host 'Telegram-Brücke läuft.'
}

$pids | ConvertTo-Json | Set-Content $pidFile -Encoding UTF8
Write-Host "Logs: $logDir   Stoppen: bot\stop-bot.ps1"
