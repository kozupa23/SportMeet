// Příklad spuštění v PowerShellu:
//$env:E2E_USER_LOGIN="pavjir" 
//$env:E2E_USER_PASSWORD="Pavjir1978"
//$env:E2E_MEMBER_LOGIN="jirpav" 
//$env:E2E_MEMBER_PASSWORD="Jirpav1978"
//npx playwright test tests/create-group.spec.js

import { test, expect } from '@playwright/test';
import { GroupMembersPage } from '../pages/GroupMembersPage.js';

const GROUP_ID = '1';
const USER_LOGIN = process.env.E2E_USER_LOGIN;
const USER_PASSWORD = process.env.E2E_USER_PASSWORD;

// Doplňte existujícího aktivního uživatele v DB, který ještě není ve skupině GROUP_ID
const CANDIDATE_LOGIN = process.env.E2E_MEMBER_LOGIN;
const CANDIDATE_EMAIL = process.env.E2E_MEMBER_PASSWORD;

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

test.describe('Správa členů skupiny (AddMember / RemoveMember)', () => {
  test.beforeEach(async ({ page }) => {
    test.skip(
      !USER_LOGIN || !USER_PASSWORD,
      'Chybí proměnné prostředí E2E_USER_LOGIN nebo E2E_USER_PASSWORD.'
    );

    await loginViaModal(page, USER_LOGIN, USER_PASSWORD);

    await page.goto(`/groups/${GROUP_ID}/edit`);
    await expect(page.getByTestId('group-edit-form')).toBeVisible({ timeout: 10000 });
  });

  test('přidá nového člena po vyplnění a potvrzení', async ({ page }) => {
    test.skip(
      !CANDIDATE_LOGIN,
      'Nastavte E2E_MEMBER_LOGIN na existujícího aktivního uživatele, který není ve skupině.'
    );

    const membersPage = new GroupMembersPage(page);
    const countBadge = page.getByTestId('group-edit-members-count');
    const countBefore = Number((await countBadge.textContent())?.trim() || '0');

    await membersPage.openAddMemberModal();
    await membersPage.addMember(CANDIDATE_LOGIN, CANDIDATE_EMAIL);

    await expect(page.getByTestId('group-edit-success')).toBeVisible();
    await expect(countBadge).toHaveText(String(countBefore + 1));
  });

  test('zobrazí chybu při nekompletním formuláři v AddMember', async ({ page }) => {
    const membersPage = new GroupMembersPage(page);

    await membersPage.openAddMemberModal();
    await membersPage.prepareAddBtn.click();

    await expect(membersPage.addError).toBeVisible();
  });

  test('odebere vybraného člena po potvrzení', async ({ page }) => {
    const membersPage = new GroupMembersPage(page);

    await membersPage.openRemoveMemberModal();

    const isEmpty = await membersPage.removeEmptyText.isVisible();
    if (isEmpty) {
      test.skip(true, 'Ve skupině není žádný odstranitelný člen (role MEMBER).');
    }

    const options = membersPage.removeSelect.locator('option');
    await expect(options.first()).toBeAttached();
    const firstOptionValue = await options.first().getAttribute('value');
    expect(firstOptionValue).toBeTruthy();

    await membersPage.removeMemberByValue(firstOptionValue);
    await expect(page.getByTestId('group-edit-success')).toBeVisible();
  });
});