// Příklad spuštění v PowerShellu:
// $env:E2E_USER_LOGIN="pavjir"
// $env:E2E_USER_PASSWORD="Pavjir1978"
// $env:E2E_GROUP_ID="1"
// $env:E2E_MEMBER_LOGIN="jirpav"
// $env:E2E_MEMBER_PASSWORD="Jirpav1978"
// npx playwright test tests/group-edit-changes.spec.js

import { test, expect } from '@playwright/test';
import { GroupEditPage } from '../pages/GroupEditPage.js';

const GROUP_ID = process.env.E2E_GROUP_ID || '1';
const OWNER_LOGIN = process.env.E2E_USER_LOGIN;
const OWNER_PASSWORD = process.env.E2E_USER_PASSWORD;
const MEMBER_LOGIN = process.env.E2E_MEMBER_LOGIN;
const MEMBER_PASSWORD = process.env.E2E_MEMBER_PASSWORD;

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

test.describe('Úprava údajů skupiny (GroupEdit)', () => {
  test.beforeEach(async () => {
    test.skip(
      !OWNER_LOGIN || !OWNER_PASSWORD,
      'Chybí proměnné prostředí E2E_USER_LOGIN nebo E2E_USER_PASSWORD.'
    );
  });

  test('otevře formulář s aktuálními údaji, uloží změnu a zachová ji po obnovení stránky', async ({
    page,
  }) => {
    const editPage = new GroupEditPage(page);
    await loginViaModal(page, OWNER_LOGIN, OWNER_PASSWORD);

    await editPage.goto(GROUP_ID);
    await expect(editPage.form).toBeVisible({ timeout: 10000 });
    await expect(editPage.nameInput).not.toHaveValue('');

    const originalName = await editPage.nameInput.inputValue();
    const originalDescription = await editPage.descriptionInput.inputValue();
    const originalVisibility = await editPage.visibilitySelect.inputValue();

    const updatedName = `${originalName.slice(0, 60)} [E2E ${Date.now()}]`;
    const updatedDescription = originalDescription
      ? `${originalDescription} (upraveno E2E)`
      : 'Popis doplněný E2E testem.';
    const updatedVisibility = originalVisibility === 'PUBLIC' ? 'PRIVATE' : 'PUBLIC';

    const patchPromise = page.waitForResponse(
      (res) =>
        res.url().includes(`/api/v1/groups/${encodeURIComponent(GROUP_ID)}`) &&
        res.request().method() === 'PATCH'
    );

    await editPage.fillAndSave({
      name: updatedName,
      description: updatedDescription,
      visibility: updatedVisibility,
    });

    const patchResponse = await patchPromise;
    expect(patchResponse.ok()).toBeTruthy();

    await expect(editPage.successAlert).toBeVisible({ timeout: 10000 });
    await expect(editPage.nameInput).toHaveValue(updatedName);
    await expect(editPage.descriptionInput).toHaveValue(updatedDescription);
    await expect(editPage.visibilitySelect).toHaveValue(updatedVisibility);

    await editPage.reload();
    await expect(editPage.form).toBeVisible({ timeout: 10000 });
    await expect(editPage.nameInput).toHaveValue(updatedName);
    await expect(editPage.descriptionInput).toHaveValue(updatedDescription);
    await expect(editPage.visibilitySelect).toHaveValue(updatedVisibility);

    // Obnovení původních hodnot, aby test nezanechal špinavá data
    await editPage.fillAndSave({
      name: originalName,
      description: originalDescription,
      visibility: originalVisibility,
    });
    await expect(editPage.successAlert).toBeVisible({ timeout: 10000 });
  });

  test('zobrazí validační chybu při prázdném názvu nebo samotných mezerách', async ({ page }) => {
    const editPage = new GroupEditPage(page);
    await loginViaModal(page, OWNER_LOGIN, OWNER_PASSWORD);

    await editPage.goto(GROUP_ID);
    await expect(editPage.form).toBeVisible({ timeout: 10000 });

    const originalName = await editPage.nameInput.inputValue();

    await editPage.fillAndSave({ name: '   ' });
    await expect(editPage.formErrorAlert).toBeVisible({ timeout: 10000 });

    // Vrátíme původní název a ověříme, že neplatná hodnota se neuložila
    await editPage.nameInput.fill(originalName);
    await editPage.reload();
    await expect(editPage.nameInput).toHaveValue(originalName);
  });

  test('uživatel bez role OWNER nemůže upravit skupinu přes UI ani přímým API požadavkem', async ({
    page,
  }) => {
    test.skip(
      !MEMBER_LOGIN || !MEMBER_PASSWORD,
      'Chybí proměnné prostředí E2E_MEMBER_LOGIN nebo E2E_MEMBER_PASSWORD.'
    );

    const editPage = new GroupEditPage(page);
    await loginViaModal(page, MEMBER_LOGIN, MEMBER_PASSWORD);

    await editPage.goto(GROUP_ID);
    await expect(editPage.loading).toBeHidden({ timeout: 10000 });

    const hasError = await editPage.errorBox.isVisible().catch(() => false);
    if (hasError) {
      await expect(editPage.errorBox).toBeVisible();
    } else {
      await expect(editPage.form).toHaveCount(0);
    }

    const apiResponse = await page.request.patch(
      `/api/v1/groups/${encodeURIComponent(GROUP_ID)}`,
      {
        data: { name: 'Nepovolená změna' },
      }
    );
    expect([400, 401, 403, 404, 405]).toContain(apiResponse.status());
  });

  test('souběžné úpravy ve dvou kontextech řeší konflikt verzí a umožní obnovu dat', async ({
    browser,
  }) => {
    const contextA = await browser.newContext();
    const contextB = await browser.newContext();

    const pageA = await contextA.newPage();
    const pageB = await contextB.newPage();

    const editPageA = new GroupEditPage(pageA);
    const editPageB = new GroupEditPage(pageB);

    try {
      await loginViaModal(pageA, OWNER_LOGIN, OWNER_PASSWORD);
      await loginViaModal(pageB, OWNER_LOGIN, OWNER_PASSWORD);

      await editPageA.goto(GROUP_ID);
      await editPageB.goto(GROUP_ID);

      await expect(editPageA.form).toBeVisible({ timeout: 10000 });
      await expect(editPageB.form).toBeVisible({ timeout: 10000 });

      const originalName = await editPageA.nameInput.inputValue();
      const nameFromA = `${originalName.slice(0, 55)} [Session A ${Date.now()}]`;
      const nameFromB = `${originalName.slice(0, 55)} [Session B ${Date.now()}]`;

      // Session A uloží změnu jako první
      await editPageA.fillAndSave({ name: nameFromA });
      await expect(editPageA.successAlert).toBeVisible({ timeout: 10000 });

      // Session B se pokusí uložit zastaralou verzi
      await editPageB.fillAndSave({ name: nameFromB });
      await expect(editPageB.conflictAlert).toBeVisible({ timeout: 10000 });

      // Obnova aktuálních dat v Session B a opětovné uložení
      await editPageB.reloadLatestBtn.click();
      await expect(editPageB.nameInput).toHaveValue(nameFromA, { timeout: 10000 });

      await editPageB.fillAndSave({ name: nameFromB });
      await expect(editPageB.successAlert).toBeVisible({ timeout: 10000 });

      // Vrácení původního názvu
      await editPageB.fillAndSave({ name: originalName });
      await expect(editPageB.successAlert).toBeVisible({ timeout: 10000 });
    } finally {
      await contextA.close();
      await contextB.close();
    }
  });
});