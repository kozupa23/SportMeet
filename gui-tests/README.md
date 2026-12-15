# SportMeet GUI tests – current React (PR #25)

These are **isolated GUI tests with mocked API responses**. They exercise HTML
validation, the registration confirmation screen, the login modal, and error
rendering in the real Chromium browser. They **do not create database rows** and
must not be used as evidence of database integrity.

## Current React behavior

- `/register` displays the registration form. After mocked HTTP 201 the same
  route displays `Účet byl vytvořen`, followed by a button opening the login modal.
- Login is a modal on the home page (`/`), **not** a standalone `/login` form.
- A successful mocked login closes the modal and displays a user card on the
  dashboard. The initial `GET /users/me` returns HTTP 401 until login succeeds.

## Run locally

From the SportMeet repository root:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\gui-tests\Start-GuiTests.ps1
```

For repeatability:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\gui-tests\Start-GuiTests.ps1 -Repeat
```

Expected: 7 registration scenarios + 3 login scenarios = **10 tests**.
Playwright auto-starts Vite on port 5173. Stop any existing Vite server on this
port to ensure tests are run against the intended source.

## Structure

- `pages/` – Page Object Model; central selectors
- `specs/` – seven registration and three login GUI scenarios
- `fixtures/` – isolated, mocked responses and test values
- `playwright.config.js` – Chromium and Vite
- `Start-GuiTests.ps1` – safe local runner

## Scope and known frontend behavior to review

The registration screen's `handleLoginSuccess` callback currently closes the
login modal and navigates to `/` **without invoking the authentication API**.
This may prevent a user from truly signing in directly after registration.
Do not change the team's React source as part of this test-only PR. Verify and
report this behavior in a later real end-to-end user journey.

The full real-app scenario (register -> authenticate -> view account) belongs
in a separate Playwright E2E PR. REST/database integrity checks remain in
Java integration tests and, where useful, Postman collections.
