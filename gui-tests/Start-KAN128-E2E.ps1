$ErrorActionPreference = 'Stop'
$guiDir = $PSScriptRoot
$root = [System.IO.Path]::GetFullPath((Join-Path $guiDir '..'))

if (!(Test-Path -LiteralPath (Join-Path $root 'pom.xml'))) {
    throw 'Wrong location: SportMeet/pom.xml not found.'
}
if (!(Test-Path -LiteralPath (Join-Path $root 'sportmeet-frontend\vite.config.e2e.js'))) {
    throw 'Missing test-only Vite config.'
}
if (!(Test-Path -LiteralPath (Join-Path $guiDir 'node_modules\playwright\cli.js'))) {
    throw 'GUI Playwright installation missing. Run the existing Start-GuiTests.ps1 first.'
}
if (!(Get-NetTCPConnection -LocalPort 18080 -State Listen -ErrorAction SilentlyContinue)) {
    throw 'Test backend on port 18080 is not running. Do not start E2E against port 8080.'
}

Push-Location -LiteralPath $guiDir
try {
    if (!(Test-Path -LiteralPath '.\node_modules\pg\package.json')) {
        Write-Host 'Installing PostgreSQL test driver in gui-tests...' -ForegroundColor Cyan
        & npm.cmd install --save-dev 'pg@8'
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL npm package install failed.' }
    }

    $secure = Read-Host 'Test PostgreSQL password (sportmeet_kan135)' -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        $env:SPORTMEET_E2E_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
        $secure.Dispose()
    }

    Write-Host 'Running KAN-128 against REAL API (18080) and test DB...' -ForegroundColor Cyan
    & node '.\node_modules\playwright\cli.js' test --config=playwright.e2e.config.js
    if ($LASTEXITCODE -ne 0) { throw 'KAN-128 E2E test failed.' }
} finally {
    Remove-Item Env:\SPORTMEET_E2E_DB_PASSWORD -ErrorAction SilentlyContinue
    Pop-Location
}
