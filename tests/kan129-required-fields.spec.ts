import { test, expect, type Page } from '@playwright/test';

// KAN-129: Actual React registration UI; no HTTP mocks and no direct SQL.
const frontendUrl = process.env.SPORTMEET_FRONTEND_URL ?? 'http://127.0.0.1:5173';
const endpoint = '/api/v1/users';

const validInputs = {
  'input-login': 'kan129_user',
  'input-display-name': 'KAN-129 Test User',
  'input-email': 'kan129@example.test',
  'input-password': 'ValidPass123',
  'input-confirm-password': 'ValidPass123',
} as const;

type InputTestId = keyof typeof validInputs;

const requiredFields: ReadonlyArray<{
  label: string;
  inputTestId: InputTestId;
  errorId: string;
}> = [
  { label: 'login', inputTestId: 'input-login', errorId: 'login-error' },
  { label: 'display name', inputTestId: 'input-display-name', errorId: 'display_name-error' },
  { label: 'email', inputTestId: 'input-email', errorId: 'email-error' },
  { label: 'password', inputTestId: 'input-password', errorId: 'password-error' },
  { label: 'password confirmation', inputTestId: 'input-confirm-password', errorId: 'confirmPassword-error' },
];

async function fillValidRegistration(page: Page): Promise<void> {
  for (const [testId, value] of Object.entries(validInputs)) {
    await page.getByTestId(testId).fill(value);
  }
}

function watchRegistrationRequests(page: Page): string[] {
  const requests: string[] = [];
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === endpoint) {
      requests.push(request.url());
    }
  });
  return requests;
}

async function expectNoRegistration(page: Page, requests: string[]): Promise<void> {
  await expect(page).toHaveURL(/\/register\/?(?:\?.*)?$/);
  await expect(page.locator('.success-screen')).toHaveCount(0);
  expect(requests, 'Invalid registration must not POST /api/v1/users').toEqual([]);
}

test.describe('KAN-129: required registration fields (real frontend, no mocks)', () => {
    test.skip(!!process.env.CI, 'Local E2E only: requires running frontend and backend.');
  test.beforeEach(async ({ page }) => {
    await page.goto(`${frontendUrl}/register`);
    await expect(page.getByTestId('register-form')).toBeVisible();
  });

  test('empty form shows all five errors and sends no POST', async ({ page }) => {
    const requests = watchRegistrationRequests(page);
    await page.getByTestId('submit-btn').click();

    for (const field of requiredFields) {
      await expect(page.getByTestId(field.inputTestId)).toHaveAttribute('aria-invalid', 'true');
      await expect(page.locator(`[id="${field.errorId}"]`)).toBeVisible();
    }

    await expectNoRegistration(page, requests);
  });

  for (const field of requiredFields) {
    test(`missing ${field.label} prevents submission`, async ({ page }) => {
      await fillValidRegistration(page);
      await page.getByTestId(field.inputTestId).fill('');
      const requests = watchRegistrationRequests(page);
      await page.getByTestId('submit-btn').click();

      await expect(page.getByTestId(field.inputTestId)).toHaveAttribute('aria-invalid', 'true');
      await expect(page.locator(`[id="${field.errorId}"]`)).toBeVisible();
      await expectNoRegistration(page, requests);
    });
  }
});
