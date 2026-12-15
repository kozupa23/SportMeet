KAN-128 – real, user-facing Playwright E2E test

Flow: browser -> React registration -> real REST backend -> test PostgreSQL ->
confirmation -> login modal -> logged-in user displayed by React.

Test deliberately performs NO SQL calls and NO API mocking.
The Java integration suite owns database assertions and transaction behavior.

Local prerequisites:
1. Switch to test/KAN-128-react-rest-e2e.
2. Start the Spring Boot backend on port 18080 with the disposable
   PostgreSQL database 'sportmeet_test_kan135' (NOT a development/production DB).
3. Run in the SportMeet repository root:
   powershell -NoProfile -ExecutionPolicy Bypass -File .\gui-tests\Start-KAN128-E2E.ps1
4. Confirm the test database name when prompted.

Each invocation creates a distinct test user. No database cleanup is performed
by Playwright; this needs a separate, controlled test-data cleanup procedure.
In GitHub CI, PostgreSQL is a fresh disposable service container each run.

KNOWN APPLICATION BEHAVIOR TO VERIFY:
In the current RegisterForm.jsx, handleLoginSuccess() closes the login dialog
and navigates to '/' without calling the authentication API.
The E2E test correctly fails at the signed-in user assertion until this
registration-to-login path is fixed in the application by its owner.
Do not mock the login, bypass the confirmation action, or weaken assertions
merely to force a green result. Keep the failing trace for the team.

The 10 mocked GUI tests in gui-tests/specs/ are kept separate.
