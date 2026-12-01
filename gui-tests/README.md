# SportMeet GUI tests (clean, isolated Playwright)

The current React frontend runs at `/register` and `/login` on port 5173.
The legacy test in PR #6 targeted an old login page on port 8080 and is not reused.

## Requirements
- Node.js 22+ and npm
- Windows PowerShell or PowerShell 7
- Stop `npm run dev` before a fresh reinstall to avoid `EPERM` on native Vite/Rolldown libraries.

## Installation and first run (from SportMeet root)

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\gui-tests\Start-GuiTests.ps1 -Fresh
```

The script installs packages into `sportmeet-frontend/node_modules` and the dedicated
`gui-tests/node_modules`, not the root `node_modules`. It downloads Chromium once.
It automatically starts and stops Vite via Playwright `webServer`.

## Repeatability check

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\gui-tests\Start-GuiTests.ps1 -Repeat
```

Expect 10 passed first, then 30 passed after `--repeat-each=3`.
Mock API responses guarantee no real user creation and no PostgreSQL writes.
Each test uses a new browser context, and there is no shared application state.

## Structure
- `pages`: Page Object Model, selectors and form operations
- `fixtures`: API response mocks, isolated context, test input data
- `specs`: seven registration and three login GUI scenarios
- `playwright.config.js`: Chromium and auto-start Vite; tests limited to specs/
- `Start-GuiTests.ps1`: one entry point; no external npx cache fallback

## Scope and team integration
This suite does NOT replace KAN-128..KAN-136 backend/API/PostgreSQL tests.
It leaves SportMeet React components, the root Playwright configuration, and
PR #6 alone. It doesn't load the prior attempts under tests/e2e.

Do not commit the earlier broken `playwright.gui.config.ts`, `tests/e2e`, or
`tests/pages` / `tests/fixtures` generated in earlier attempts. Back them up
before cleaning your working tree; verify `git status` carefully.
