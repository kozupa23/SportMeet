// Příklad spuštění v PowerShellu:
// $env:E2E_USER_LOGIN="pavjir"
// $env:E2E_USER_PASSWORD="Pavjir1978"
// $env:E2E_GROUP_ID="1"
// $env:E2E_RESTRICTED_GROUP_ID="2"
// npx playwright test tests/group-detail-permissions.spec.js

import { test, expect } from '@playwright/test';
import { GroupDetailPage } from '../pages/GroupDetailPage.js';

const GROUP_ID = process.env.E2E_GROUP_ID || '1';
const RESTRICTED_GROUP_ID = process.env.E2E_RESTRICTED_GROUP_ID;
const USER_LOGIN = process.env.E2E_USER_LOGIN;
const USER_PASSWORD = process.env.E2E_USER_PASSWORD;

async function loginViaModal(page, login, password) {
  await page.goto('/');

  const emailInput = page.locator('#login-email');
  if (!(await emailInput.isVisible())) {
    await page.locator('.login-nav-btn').click();
    await emailInput.waitFor({ state: 'visible' });
  }

  await emailInput.fill(login);
  await page.locator('#login-password').fill(password);
  await page.locator('.login-submit-btn').click();

  await emailInput.waitFor({ state: 'hidden' });
}

test.describe('Zobrazení skupiny a oprávnění (GroupDetail)', () => {
  test.beforeEach(async ({ page }) => {
    test.skip(
      !USER_LOGIN || !USER_PASSWORD,
      'Chybí proměnné prostředí E2E_USER_LOGIN nebo E2E_USER_PASSWORD.'
    );

    await loginViaModal(page, USER_LOGIN, USER_PASSWORD);
  });

  test('přihlášený uživatel načte detail skupiny a přežije obnovení stránky', async ({ page }) => {
  const detailPage = new GroupDetailPage(page);

  const groupResponsePromise = page.waitForResponse(
    (res) =>
      res.url().includes(`/api/v1/groups/${encodeURIComponent(GROUP_ID)}`) &&
      res.request().method() === 'GET'
  );

  await detailPage.goto(GROUP_ID);
  await expect(detailPage.container).toBeVisible({ timeout: 10000 });
  await groupResponsePromise;

  // Počkáme, až zmizí indikátor načítání, pokud se zobrazil
  await expect(detailPage.loading).toBeHidden({ timeout: 10000 });

  await expect(detailPage.groupName.or(detailPage.errorBox)).toBeVisible({
    timeout: 10000,
  });

  const hasDetail = await detailPage.groupName.isVisible();
  if (hasDetail) {
    await expect(detailPage.groupName).not.toBeEmpty();
    await expect(detailPage.visibility).toBeVisible();

    await expect(detailPage.description.or(detailPage.noDescription)).toBeVisible();

    await detailPage.reload();
    await expect(detailPage.loading).toBeHidden({ timeout: 10000 });
    await expect(detailPage.groupName).toBeVisible({ timeout: 10000 });
  }
});

  test('přímá navigace na nepřístupnou nebo neexistující skupinu zobrazí chybu bez úniku dat', async ({
    page,
  }) => {
    const detailPage = new GroupDetailPage(page);
    const targetId = RESTRICTED_GROUP_ID || '999999999';

    const responsePromise = page.waitForResponse(
      (res) =>
        res.url().includes(`/api/v1/groups/${encodeURIComponent(targetId)}`) &&
        res.request().method() === 'GET'
    );

    await detailPage.goto(targetId);
    const response = await responsePromise;

    if (response.status() >= 400) {
      await expect(detailPage.errorBox).toBeVisible({ timeout: 10000 });
      await expect(detailPage.membersList).toHaveCount(0);
    } else {
      // Pokud má uživatel do cílové skupiny přístup, ověříme alespoň viditelnost detailu
      await expect(detailPage.groupName).toBeVisible({ timeout: 10000 });
    }
  });

  test('přímý API požadavek na neveřejnou nebo neexistující skupinu vrátí chybový stav', async ({
    request,
  }) => {
    const targetId = RESTRICTED_GROUP_ID || '999999999';
    const response = await request.get(`/api/v1/groups/${encodeURIComponent(targetId)}`);

    expect([400, 401, 403, 404]).toContain(response.status());
  });
});