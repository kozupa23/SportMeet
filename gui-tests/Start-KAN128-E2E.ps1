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
if (!(Get-NetTCPConnection -LocalPort 18080 -State Listen -ErrorAction SilentlyContinue)) {
    throw 'Backend is not listening on port 18080.'
}

Write-Host 'KAN-128 runs against the real backend and creates a test user.' -ForegroundColor Cyan
Write-Host 'Make sure port 18080 uses ONLY the dedicated test database sportmeet_test_kan135.' -ForegroundColor Yellow
Write-Host 'Test accounts are NOT removed automatically (no direct SQL in Playwright).' -ForegroundColor Yellow
$confirm = Read-Host 'Enter sportmeet_test_kan135 to acknowledge the test database'
if ($confirm -ne 'sportmeet_test_kan135') {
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
