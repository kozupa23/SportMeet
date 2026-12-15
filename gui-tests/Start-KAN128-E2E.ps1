$ErrorActionPreference = 'Stop'
$guiDir = $PSScriptRoot
$root = [System.IO.Path]::GetFullPath((Join-Path $guiDir '..'))

if (!(Test-Path -LiteralPath (Join-Path $root 'pom.xml'))) {
    throw 'Wrong location: SportMeet/pom.xml not found.'
}
$branch = (& git -C $root branch --show-current).Trim()
if ($branch -ne 'test/KAN-128-react-rest-e2e') {
    throw 'Wrong branch. Switch to test/KAN-128-react-rest-e2e.'
}
if (!(Test-Path -LiteralPath (Join-Path $root 'sportmeet-frontend/vite.config.e2e.js'))) {
    throw 'Missing E2E Vite configuration.'
}
if (!(Test-Path -LiteralPath (Join-Path $guiDir 'node_modules/playwright/cli.js'))) {
    throw 'Playwright is missing. Run Start-GuiTests.ps1 once to install it.'
}

# Single source of truth for API_PORT/DB_NAME: process environment variables
# (same names the Spring Boot backend reads: SERVER_PORT, DB_NAME) take
# priority over the defaults in e2e.properties, also read by vite.config.e2e.js
# and playwright.e2e.config.js. Start the backend with these env vars set in
# the same shell to have everything match automatically.
$propsPath = Join-Path $guiDir 'e2e.properties'
if (!(Test-Path -LiteralPath $propsPath)) {
    throw 'Missing gui-tests/e2e.properties.'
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

Write-Host 'KAN-128 runs against the real backend and creates a test user.' -ForegroundColor Cyan
Write-Host "Make sure port $apiPort uses ONLY the dedicated test database $dbName." -ForegroundColor Yellow
Write-Host 'Test accounts are NOT removed automatically (no direct SQL in Playwright).' -ForegroundColor Yellow
$confirm = Read-Host "Enter $dbName to acknowledge the test database"
if ($confirm -ne $dbName) {
    throw 'Test database not confirmed. No test was run.'
}

Push-Location -LiteralPath $guiDir
try {
    & node (Join-Path $guiDir 'node_modules/playwright/cli.js') test --config=playwright.e2e.config.js
    if ($LASTEXITCODE -ne 0) {
        throw 'KAN-128 E2E failed: inspect the Playwright trace before changing the test.'
    }
} finally {
    Pop-Location
}
