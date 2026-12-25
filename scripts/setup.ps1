# Downloads pinned tools and models into the project folder (about 6 GB) and builds the project.
# Nothing is installed system-wide. Safe to run again: finished steps are skipped.
param(
    [ValidateSet('jdk', 'relay', 'asr', 'vad', 'sounds', 'ollama', 'llm', 'build')]
    [string[]]$Only = @('jdk', 'relay', 'asr', 'vad', 'sounds', 'ollama', 'llm', 'build')
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent

. (Join-Path $PSScriptRoot 'env.ps1')
$tar = Join-Path $env:SystemRoot 'System32\tar.exe'

$items = @{
    jdk    = @{
        Url    = 'https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip'
        Sha256 = 'bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2'
        Dest   = '.tools\jdk'; Strip = 1
    }
    relay  = @{
        Url    = 'https://github.com/moq-dev/moq/releases/download/moq-relay-v0.22.4/moq-relay-v0.22.4-x86_64-pc-windows-msvc.zip'
        Sha256 = '728c583eb5b0a69f0492f6960036cea1c066e1d0b62dfcdcabaf08302b05aac5'
        Dest   = '.tools\moq-relay'; Strip = 0
    }
    asr    = @{
        Url    = 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemotron-3.5-asr-streaming-0.6b-560ms-int8-2026-06-11.tar.bz2'
        Sha256 = 'c6bf5e0df765f9d5b43bc9e0536d4b4b3e7d40bdf5ecf13e45f134c51c05ae3a'
        Dest   = 'models\nemotron-3.5-560ms'; Strip = 1
    }
    vad    = @{
        Url    = 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx'
        Sha256 = '9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6'
        Dest   = 'models\silero-vad'; File = 'silero_vad.onnx'
    }
    sounds = @{
        Url    = 'https://github.com/k2-fsa/sherpa-onnx/releases/download/audio-tagging-models/sherpa-onnx-ced-mini-audio-tagging-2024-04-19.tar.bz2'
        Sha256 = 'bec8bfa0af2c20ec3a9e7c6dd6c92d0fb6e96d6b25370ebe7a48e7283a60a02c'
        Dest   = 'models\ced-mini'; Strip = 1
    }
    ollama = @{
        Url    = 'https://github.com/ollama/ollama/releases/download/v0.40.25/ollama-windows-amd64.zip'
        Sha256 = '200af8fb0c11526e1f35fff6302edd18908e571da77d30a228eeed49a73b0ec1'
        Dest   = '.tools\ollama'; Strip = 0
    }
}

foreach ($name in $Only | Where-Object { $items.ContainsKey($_) }) {
    $item = $items[$name]
    $dest = Join-Path $root $item.Dest
    $marker = Join-Path $dest '.installed'
    if ((Test-Path $marker) -and ((Get-Content $marker) -eq $item.Sha256)) {
        Write-Host "${name}: already installed"
        continue
    }
    $downloads = Join-Path $root '.cache\downloads'
    New-Item -ItemType Directory -Force $downloads, $dest | Out-Null
    $archive = Join-Path $downloads "$name-$($item.Sha256.Substring(0, 12)).archive"
    Write-Host "${name}: downloading"
    curl.exe -fsSL --retry 3 -C - -o $archive $item.Url
    if ($LASTEXITCODE -ne 0) { throw "${name}: download failed (curl exit $LASTEXITCODE)" }
    $hash = (Get-FileHash -Algorithm SHA256 $archive).Hash.ToLowerInvariant()
    if ($hash -ne $item.Sha256) {
        Remove-Item $archive
        throw "${name}: checksum mismatch, got $hash"
    }
    if ($item.File) {
        Move-Item -Force $archive (Join-Path $dest $item.File)
    } else {
        & $tar -xf $archive -C $dest --strip-components $item.Strip
        if ($LASTEXITCODE -ne 0) { throw "${name}: extraction failed" }
        Remove-Item $archive
    }
    Set-Content -Encoding ascii $marker $item.Sha256
    Write-Host "${name}: ready"
}

if ($Only -contains 'llm') {
    Start-Ollama
    foreach ($model in $env:LLM_MODEL, $env:EMBEDDING_MODEL) {
        & $ollama pull $model
        if ($LASTEXITCODE -ne 0) { throw "llm: downloading $model failed" }
    }
    Stop-Started
}

if ($Only -contains 'build') {
    # Windows cannot replace a program file that is in use.
    if (Get-ProjectProcess | Where-Object Name -eq 'java.exe') {
        throw 'build: the app is still running. Run scripts\stop.ps1 first.'
    }
    Push-Location (Join-Path $root 'backend')
    try {
        & .\mvnw.cmd -q -B package
        if ($LASTEXITCODE -ne 0) { throw 'build: backend failed' }
    } finally { Pop-Location }
    Push-Location (Join-Path $root 'web')
    try {
        npm.cmd ci --no-audit --no-fund
        if ($LASTEXITCODE -ne 0) { throw 'build: npm ci failed' }
    } finally { Pop-Location }
}
Write-Host 'Setup finished. Run scripts\start.ps1 next.'
