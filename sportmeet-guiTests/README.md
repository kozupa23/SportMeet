# SportMeet GUI tests (Playwright)

Full end-to-end tests against the **real application**:
Chromium -> React (Vite) -> REST API -> Spring Boot -> test PostgreSQL.
No API mocks and no direct SQL. Database assertions and transaction behavior
belong to the Java integration tests.

## Structure

- `tests/` – end-to-end GUI scenarios (`*.spec.js`)
- `pages/` – Page Object Model; keep selectors here
- `playwright.config.js` – Chromium; auto-starts Vite with `sportmeet-frontend/vite.config.guiTests.js`
- `guiTests.properties` – default `API_PORT`, `WEB_PORT`, `DB_NAME`
- `guiTests-env.js` – reads `guiTests.properties`; env vars `SERVER_PORT`, `GUI_TESTS_WEB_PORT`, `DB_NAME` win
- `Start-GuiTests.ps1` – safe local runner (checks backend, confirms test DB)

## Run locally

1. Start PostgreSQL and the Spring Boot backend against a **dedicated test
   database** (never a development/production DB), e.g.:

   ```powershell
   $env:SERVER_PORT=8080; $env:DB_NAME='sportmeet_test_kan135'; .\mvnw spring-boot:run -pl sportmeet-app
   ```

2. From the repository root, in the **same shell** (so env vars match):

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File .\sportmeet-guiTests\Start-GuiTests.ps1
   ```

   The script installs dependencies when missing, checks the backend port and
   asks you to confirm the test database name.

Playwright starts Vite on `WEB_PORT` (default 5174) itself and reuses an
already running server on that port. Your normal dev server on 5173 is unaffected.

### Running directly

From `sportmeet-guiTests/` (after `npm ci` and `npx playwright install chromium`):

```powershell
npm test                                    # all tests
npx playwright test tests/required-fields.spec.js   # one file
npx playwright test -g "missing email"      # tests matching a title
npx playwright test --headed                # visible browser
npx playwright test --ui                    # UI mode
npx playwright test --debug                 # step through
```

## Test data

Each run of the registration test creates a distinct user. Playwright performs
no database cleanup; use a disposable test database.

## Known application behavior to verify

In the current `RegisterForm.jsx`, `handleLoginSuccess()` closes the login
dialog and navigates to `/` without calling the authentication API.
`tests/registration.spec.js` correctly fails at the signed-in user assertion
until this registration-to-login path is fixed in the application.
Do not mock the login, bypass the confirmation action, or weaken assertions
merely to force a green result.
