KAN-128 real E2E test (browser + REST + PostgreSQL)

Requirements:
- Branch test/KAN-128-react-rest-e2e, based on test/playwright-registration
- Backend running on 127.0.0.1:18080 against sportmeet_test_kan135
- Vite test frontend running on 127.0.0.1:5174; config is included
- Existing gui-tests Playwright installation from PR #25

Extract ZIP into the real SportMeet repository root (the folder containing pom.xml).
Run in PowerShell:
  & '.\gui-tests\Start-KAN128-E2E.ps1'

It prompts for test DB password, installs 'pg' only once, and runs exactly
one real E2E test. It automatically deletes only the generated test account.
The mock GUI tests under gui-tests/specs/ are not modified or executed.
Do not commit until the local test passes twice and CI is configured.
