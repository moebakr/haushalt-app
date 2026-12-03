<#
Beendet n8n und die Telegram-Brücke, die start-bot.ps1 gestartet hat.
Aufruf: powershell -ExecutionPolicy Bypass -File .\projects\haushalts-app\bot\stop-bot.ps1
#>
param([switch]$Quiet)
$pidFile = Join-Path $env:LOCALAPPDATA 'haushalts-bot\pids.json'
if (-not (Test-Path $pidFile)) { if (-not $Quiet) { Write-Host 'Nichts zu beenden.' }; return }
$pids = Get-Content $pidFile -Raw | ConvertFrom-Json
foreach ($name in 'bridge', 'n8n') {
    $id = $pids.$name
    if (-not $id) { continue }
    $p = Get-Process -Id $id -ErrorAction SilentlyContinue
    # nur beenden, wenn es noch der gestartete Prozess ist (node bzw. python)
    if ($p -and $p.ProcessName -in 'node', 'python', 'pythonw') {
        Stop-Process -Id $id -Force
        if (-not $Quiet) { Write-Host "$name beendet (PID $id)" }
    }
}
Remove-Item $pidFile -Force
