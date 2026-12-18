// Příklad spuštění v PowerShellu:
//$env:E2E_USER_LOGIN="pavjir" 
//$env:E2E_USER_PASSWORD="Pavjir1978"
//npx playwright test tests/create-group.spec.js

import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {LoginPage} from '../pages/LoginPage.js';

function suffix() {
    return randomUUID().replaceAll('-', '').slice(0, 10);
}

async function signInViaModal(page) {
    const loginValue = process.env.E2E_USER_LOGIN || process.env.E2E_USER_EMAIL;
    const password = process.env.E2E_USER_PASSWORD;
    test.skip(!loginValue || !password, 'Chybí přihlašovací údaje v proměnných prostředí.');

    const loginPage = new LoginPage(page);
    await expect(loginPage.modal).toBeVisible();
    await loginPage.fill({login: loginValue, password});
    await loginPage.submit();
    await expect(loginPage.modal).toBeHidden();
}

test.describe('CreateGroupForm – tvorba skupiny a základní stavy', () => {
    test('nepřihlášený uživatel vidí upozornění a nemůže odeslat formulář', async ({page}) => {
        await page.goto('/groups/create');

        const form = page.getByTestId('create-group-form');
        await expect(form).toBeVisible();
        await expect(page.getByRole('status')).toBeVisible();
        await expect(page.getByTestId('submit-create-group-btn')).toBeDisabled();
    });

    test('validace povinného názvu skupiny zablokuje odeslání', async ({page}) => {
        await page.goto('/groups/create');
        await page.locator('.group-auth-notice button').click();
        await signInViaModal(page);

        const nameInput = page.getByTestId('input-group-name');
        await nameInput.fill('   ');
        await nameInput.blur();

        await expect(nameInput).toHaveAttribute('aria-invalid', 'true');
        await expect(page.locator('#group-name-error')).toBeVisible();
    });

    test('vytvoří veřejnou skupinu bez popisu (hraniční případ popisu)', async ({page}) => {
        const id = suffix();
        const groupName = `Veřejná skupina ${id}`;

        await page.goto('/groups/create');
        await page.locator('.group-auth-notice button').click();
        await signInViaModal(page);

        await page.getByTestId('input-group-name').fill(`  ${groupName}  `);
        await page.getByTestId('radio-visibility-public').check();

        const [createResponse] = await Promise.all([
            page.waitForResponse(
                (res) =>
                    res.url().includes('/api/v1/groups') &&
                    res.request().method() === 'POST',
            ),
            page.getByTestId('submit-create-group-btn').click(),
        ]);

        expect(createResponse.status()).toBeGreaterThanOrEqual(200);
        expect(createResponse.status()).toBeLessThan(300);

        const confirmation = page.getByTestId('group-created-confirmation');
        await expect(confirmation).toBeVisible();
        await expect(confirmation).toContainText(groupName);
    });

    test('vytvoří soukromou skupinu s popisem a umožní přechod na detail', async ({page}) => {
        const id = suffix();
        const groupName = `Soukromá skupina ${id}`;

        await page.goto('/groups/create');
        await page.locator('.group-auth-notice button').click();
        await signInViaModal(page);

        await page.getByTestId('input-group-name').fill(groupName);
        await page.getByTestId('input-group-description').fill(`Popis skupiny ${id}`);
        await page.getByTestId('radio-visibility-private').check();

        await page.getByTestId('submit-create-group-btn').click();
        await expect(page.getByTestId('group-created-confirmation')).toBeVisible();

        await page.getByTestId('go-to-group-detail-btn').click();
        await expect(page).toHaveURL(/\/groups\/.+/);
    });
});