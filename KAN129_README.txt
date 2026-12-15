KAN-129 | SportMeet required registration fields
===============================================

Branch: test/KAN-129-required-fields-e2e (created from main).
PR base: main.

Unpack tests/kan129-required-fields.spec.ts into SportMeet repository root.
Do not overwrite or add the existing untracked gui-tests/ directory.

1. Start PostgreSQL and the actual Spring Boot backend as previously configured.
2. Start the frontend in another terminal from SportMeet/sportmeet-frontend:
   npm run dev -- --host 127.0.0.1 --port 5173 --strictPort

3. From SportMeet repo root:
   npx playwright test tests/kan129-required-fields.spec.ts --project=chromium --config=playwright.config.ts --reporter=line

   If using frontend port 5174, set:
   $env:SPORTMEET_FRONTEND_URL = 'http://127.0.0.1:5174'

4. Stage ONLY this test:
   git add -- tests/kan129-required-fields.spec.ts
   git diff --cached --name-status

The tests use the real UI, check validation and no HTTP POST to /api/v1/users.
Six scenarios: all fields empty and each of the five fields individually empty.
No mocks. No direct SQL. Existing production files unchanged.

NOTE: The main branch Vite config routes /api to localhost:8080.
For this invalid-input test, no registration HTTP requests should occur.
Before positive API E2E tests, ensure frontend proxy points at actual backend port.
