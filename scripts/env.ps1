# Shared by setup.ps1 and start.ps1: loads .env and points every tool at the project folder.
$root = Split-Path $PSScriptRoot -Parent

$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    foreach ($line in Get-Content -Encoding utf8 $envFile) {
        if ($line -match '^\s*([A-Z_]+)\s*=\s*(.*?)\s*$' -and $Matches[2] -ne '') {
            [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
        }
    }
}
if (-not $env:LLM_MODEL) { $env:LLM_MODEL = 'translategemma:4b' }
if (-not $env:EMBEDDING_MODEL) { $env:EMBEDDING_MODEL = 'embeddinggemma:300m-qat-q4_0' }

# cmd-based wrappers need these, and some machines have a PATH that cmd cannot resolve them from.
$env:Path = "$env:SystemRoot\System32;$env:SystemRoot\System32\WindowsPowerShell\v1.0;$env:Path"
$env:JAVA_HOME = Join-Path $root '.tools\jdk'
$env:MAVEN_USER_HOME = Join-Path $root '.cache\m2'
$env:MAVEN_ARGS = "-Dmaven.repo.local=$(Join-Path $root '.cache\m2\repository')"
$env:npm_config_cache = Join-Path $root '.cache\npm'
$env:OLLAMA_MODELS = Join-Path $root 'models\ollama'
# Ollama drops an idle model after five minutes, and the first sentence after that would time out.
$env:OLLAMA_KEEP_ALIVE = '-1'

$ollama = Join-Path $root '.tools\ollama\ollama.exe'
$logs = Join-Path $root '.cache\logs'
New-Item -ItemType Directory -Force $logs | Out-Null
$script:started = @()

function Test-Url([string]$Url) {
    try {
        Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 $Url | Out-Null
        return $true
    } catch {
        # Any HTTP answer, even 404, means the service is up.
        return $null -ne $_.Exception.Response
    }
}

function Start-Program([string]$Name, [string]$Exe, [string[]]$Arguments, [string]$Directory, [string]$Url, [int]$TimeoutSeconds) {
    if (Test-Url $Url) {
        Write-Host "${Name}: already running"
        return
    }
    $options = @{
        FilePath = $Exe; WorkingDirectory = $Directory; PassThru = $true; WindowStyle = 'Hidden'
        RedirectStandardOutput = Join-Path $logs "$Name.log"; RedirectStandardError = Join-Path $logs "$Name.err.log"
    }
    if ($Arguments) { $options.ArgumentList = $Arguments }
    $process = Start-Process @options
    $script:started += $process
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while (-not (Test-Url $Url)) {
        if ($process.HasExited -or (Get-Date) -gt $deadline) {
            throw "${Name} did not start. See $logs\$Name.log and $Name.err.log"
        }
        Start-Sleep -Milliseconds 300
    }
    Write-Host "${Name}: ready"
}

function Start-Ollama {
    Start-Program 'ollama' $ollama @('serve') $root 'http://127.0.0.1:11434/api/version' 30
}

# Everything that runs from this project folder, including leftovers of a closed window.
function Get-ProjectProcess {
    Get-CimInstance Win32_Process | Where-Object {
        # Windows leaves ExecutablePath empty for a process that has only just started.
        "$($_.ExecutablePath)".StartsWith("$root\.tools\", 'OrdinalIgnoreCase') -or
        "$($_.CommandLine)".TrimStart('"').StartsWith("$root\.tools\", 'OrdinalIgnoreCase') -or
        ($_.Name -eq 'node.exe' -and $_.CommandLine -and $_.CommandLine.Contains("$root\web\node_modules\vite\"))
    }
}

function Stop-Started {
    foreach ($process in $script:started) {
        # /T also ends child processes, such as Ollama's model runner.
        if ($process.HasExited) { continue }
        # A second Ctrl+C aborts programs that PowerShell runs itself, so start taskkill through .NET.
        $kill = New-Object System.Diagnostics.ProcessStartInfo "$env:SystemRoot\System32\taskkill.exe", "/PID $($process.Id) /T /F"
        $kill.UseShellExecute = $false
        $kill.CreateNoWindow = $true
        [System.Diagnostics.Process]::Start($kill).WaitForExit()
    }
    $script:started = @()
}
