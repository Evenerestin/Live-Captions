# Stops everything that runs from this project folder, for when the start.ps1 window was closed.
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'env.ps1')

$running = @(Get-ProjectProcess)
if ($running.Count -eq 0) { Write-Host 'Nothing is running.' }
foreach ($process in $running) {
    Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue
    Write-Host "Stopped $($process.Name) (PID $($process.ProcessId))"
}
