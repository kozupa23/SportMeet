param([switch]$Fresh, [switch]$Repeat)
$ErrorActionPreference = 'Stop'
$guiDir = $PSScriptRoot
$root = [System.IO.Path]::GetFullPath((Join-Path $guiDir '..'))
$frontend = Join-Path $root 'sportmeet-frontend'
$playwrightCli = Join-Path $guiDir 'node_modules\playwright\cli.js'
$viteCli = Join-Path $frontend 'node_modules\vite\bin\vite.js'

if (!(Test-Path -LiteralPath (Join-Path $root 'pom.xml'))) {
    throw 'Wrong location: SportMeet/pom.xml not found.'
}

function Invoke-NpmCi([string]$folder) {
    Push-Location -LiteralPath $folder
    try {
        & npm ci
        if ($LASTEXITCODE -ne 0) { throw ('npm ci failed in ' + $folder) }
    } finally { Pop-Location }
}

# Never pass a UTF-8/Czech absolute path through git stdout or a native CLI argument.
# Set-Location and Push-Location preserve real Unicode paths inside PowerShell.
Write-Host 'Using isolated dependencies under gui-tests.' -ForegroundColor Cyan
if (!(Test-Path -LiteralPath $viteCli)) {
    Write-Host 'Installing Vite frontend packages...' -ForegroundColor Yellow
    Invoke-NpmCi $frontend
}
if ($Fresh -or !(Test-Path -LiteralPath $playwrightCli)) {
    Write-Host 'Installing Playwright packages in gui-tests...' -ForegroundColor Yellow
    Invoke-NpmCi $guiDir
}
if (!(Test-Path -LiteralPath $playwrightCli)) { throw 'Playwright CLI missing after npm ci.' }
if (!(Test-Path -LiteralPath $viteCli)) { throw 'Vite CLI missing after npm ci.' }

Push-Location -LiteralPath $guiDir
try {
    & node '.\node_modules\playwright\cli.js' install chromium
    if ($LASTEXITCODE -ne 0) { throw 'Chromium installation failed.' }
    if ($Repeat) {
        Write-Host 'Checking test repeatability (30 runs)...' -ForegroundColor Cyan
        & npm run test:repeat
    } else {
        Write-Host 'Running 10 Playwright GUI tests...' -ForegroundColor Cyan
        & npm test
    }
    if ($LASTEXITCODE -ne 0) { throw 'GUI tests failed; inspect the first test failure.' }
} finally { Pop-Location }
