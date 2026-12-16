$ErrorActionPreference = 'Stop'
$guiTestsDir = $PSScriptRoot
$root = [System.IO.Path]::GetFullPath((Join-Path $guiTestsDir '..'))

if (!(Test-Path -LiteralPath (Join-Path $root 'pom.xml'))) {
    throw 'Wrong location: SportMeet/pom.xml not found.'
}
if (!(Test-Path -LiteralPath (Join-Path $root 'sportmeet-frontend/vite.config.guiTests.js'))) {
    throw 'Missing GUI tests Vite configuration.'
}

# Process environment variables (SERVER_PORT, DB_NAME - the same names the
# Spring Boot backend reads) take priority over the defaults in guiTests.properties,
# also read by guiTests-env.js for vite.config.guiTests.js and playwright.config.js.
$propsPath = Join-Path $guiTestsDir 'guiTests.properties'
if (!(Test-Path -LiteralPath $propsPath)) {
    throw 'Missing sportmeet-guiTests/guiTests.properties.'
}
$props = @{}
foreach ($line in Get-Content -LiteralPath $propsPath) {
    $trimmed = $line.Trim()
    if (!$trimmed -or $trimmed.StartsWith('#')) { continue }
    $key, $value = $trimmed -split '=', 2
    $props[$key.Trim()] = $value.Trim()
}
$apiPort = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { $props['API_PORT'] }
$dbName = if ($env:DB_NAME) { $env:DB_NAME } else { $props['DB_NAME'] }

if (!(Get-NetTCPConnection -LocalPort $apiPort -State Listen -ErrorAction SilentlyContinue)) {
    throw "Backend is not listening on port $apiPort."
}

Write-Host 'GUI tests run against the real backend and create test users.' -ForegroundColor Cyan
Write-Host "Make sure port $apiPort uses ONLY the dedicated test database $dbName." -ForegroundColor Yellow
Write-Host 'Test accounts are NOT removed automatically (no direct SQL in Playwright).' -ForegroundColor Yellow
$confirm = Read-Host "Enter $dbName to acknowledge the test database"
if ($confirm -ne $dbName) {
    throw 'Test database not confirmed. No test was run.'
}

Push-Location -LiteralPath $guiTestsDir
try {
    if (!(Test-Path -LiteralPath 'node_modules/@playwright/test')) {
        & npm ci
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed in sportmeet-guiTests.' }
    }
    if (!(Test-Path -LiteralPath (Join-Path $root 'sportmeet-frontend/node_modules/vite'))) {
        & npm ci --prefix (Join-Path $root 'sportmeet-frontend')
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed in sportmeet-frontend.' }
    }
    & npx playwright install chromium
    if ($LASTEXITCODE -ne 0) { throw 'Chromium installation failed.' }
    & npm test
    if ($LASTEXITCODE -ne 0) {
        throw 'GUI tests failed: inspect the Playwright trace before changing the test.'
    }
} finally {
    Pop-Location
}
