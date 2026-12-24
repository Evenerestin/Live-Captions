# Starts everything and opens the sender page. Press Ctrl+C to stop. If the window was closed
# instead, run stop.ps1.
param([switch]$NoBrowser)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'env.ps1')

$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$relay = Join-Path $root '.tools\moq-relay\moq-relay.exe'
$jar = Join-Path $root 'backend\target\backend-0.1.0.jar'
foreach ($file in $java, $relay, $jar) {
    if (-not (Test-Path $file)) { throw "$file is missing. Run scripts\setup.ps1 first." }
}

try {
    if ($env:TRANSLATION_ENABLED -ne 'false') { Start-Ollama }
    Start-Program 'relay' $relay @('relay.toml') $root 'http://127.0.0.1:4443/certificate.sha256' 15
    Start-Program 'backend' $java @('-jar', 'target\backend-0.1.0.jar') (Join-Path $root 'backend') 'http://127.0.0.1:8080/' 60
    Start-Program 'web' (Get-Command node.exe).Source @("`"$root\web\node_modules\vite\bin\vite.js`"") (Join-Path $root 'web') 'http://localhost:5173/' 30
    Write-Host "`nSender:  http://localhost:5173/publish.html"
    Write-Host "Viewer:  http://localhost:5173/watch.html"
    Write-Host "Logs:    $logs"
    Write-Host 'The first translation after a cold start may be slow while the model loads.'
    Write-Host 'Press Ctrl+C to stop.'
    if (-not $NoBrowser) { Start-Process 'http://localhost:5173/publish.html' }
    while ($true) {
        foreach ($process in $script:started) {
            if ($process.HasExited) { throw "A service stopped unexpectedly (PID $($process.Id)). See $logs" }
        }
        Start-Sleep -Seconds 1
    }
} finally {
    Stop-Started
}
