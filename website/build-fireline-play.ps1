[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$webRoot = Join-Path $repoRoot 'fireline-web'
$distribution = Join-Path $webRoot 'build/dist/wasmJs/productionLibrary'
$compilerOutput = Join-Path $webRoot 'build/compileSync/wasmJs/main/productionLibrary/kotlin'
$moduleName = 'opcode-arena-fireline-web'
$assetNames = @(
    "$moduleName.mjs"
    "$moduleName.uninstantiated.mjs"
    "$moduleName.wasm"
)
if (Test-Path -LiteralPath (Join-Path $distribution 'custom-formatters.js') -PathType Leaf) {
    $assetNames += 'custom-formatters.js'
}

$assetSources = foreach ($name in $assetNames) {
    # The optimizer can retain an older loader after a Kotlin/JS interop change.
    # Use the current compiler's modules with the optimized Wasm binary.
    $sourceDir = if ($name.EndsWith('.mjs')) { $compilerOutput } else { $distribution }
    $path = Join-Path $sourceDir $name
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Missing production asset $path. Build :fireline-web:wasmJsNodeProductionLibraryDistribution first."
    }
    $path
}
$assetHashes = foreach ($path in $assetSources) {
    (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
}
$bundleHash = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData(
    [Text.Encoding]::UTF8.GetBytes($assetHashes -join ':')
)).ToLowerInvariant()

$outputRoot = Join-Path $repoRoot 'build'
$playRoot = Join-Path $outputRoot "fireline-play-$bundleHash/play"
$assetRoot = Join-Path $playRoot "assets/$bundleHash"
New-Item -ItemType Directory -Force -Path $assetRoot | Out-Null
foreach ($path in $assetSources) {
    Copy-Item -LiteralPath $path -Destination $assetRoot -Force
}

$html = Get-Content -LiteralPath (Join-Path $webRoot 'console.html') -Raw
$developmentEntry = "./build/compileSync/wasmJs/main/developmentLibrary/kotlin/$moduleName.mjs"
if (-not $html.Contains($developmentEntry)) {
    throw 'Could not find the console entry point in console.html.'
}
$html.Replace($developmentEntry, "./assets/$bundleHash/$moduleName.mjs") |
    Set-Content -LiteralPath (Join-Path $playRoot 'index.html') -Encoding utf8NoBOM
Copy-Item -LiteralPath (Join-Path $webRoot 'hosting/iis/web.config') -Destination $playRoot -Force

$archive = Join-Path $outputRoot 'fireline-play-deploy.zip'
Compress-Archive -LiteralPath $playRoot -DestinationPath $archive -Force
Write-Output $archive
