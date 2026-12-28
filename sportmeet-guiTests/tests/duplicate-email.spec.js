import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';
import {LoginPage} from '../pages/LoginPage.js';
import {loadGuiTestsConfig} from '../guiTests-env.js';

// KAN-132: Real Chromium -> React -> REST API
// -> Spring Boot -> test PostgreSQL.
// No mocks. No direct SQL in Playwright.

const {apiPort} = loadGuiTestsConfig();
const apiURL = `http://127.0.0.1:${apiPort}/api/v1/users`;

async function submitRegistration(page, register) {
    const responsePromise = page.waitForResponse(response =>
        response.request().method() === 'POST' &&
        new URL(response.url()).pathname === '/api/v1/users'
    );

    await register.submit();
    return await responsePromise;
}

test.describe('KAN-132: duplicate email registration', () => {

    test('rejects duplicate email and preserves the original account',
        async ({page, context, request}) => {

            const id = randomUUID().replaceAll('-', '').slice(0, 16);

            const original = {
                login: `kan132a${id}`,
                displayName: `KAN-132 Original ${id}`,
                email: `kan132-${id}@example.test`,
                password: 'SafePass123',
                confirmPassword: 'SafePass123',
            };

            const duplicate = {
                login: `kan132b${id}`,
                displayName: `KAN-132 Duplicate ${id}`,
                email: original.email,
                password: 'OtherSafePass123',
                confirmPassword: 'OtherSafePass123',
            };

            // 1. Create the original account through the real UI.
            const register = new RegisterPage(page);

            await register.goto();
            await expect(register.form).toBeVisible();
            await register.fill(original);

            const originalResponse =
                await submitRegistration(page, register);

            expect(originalResponse.status()).toBe(201);

            await expect(register.successScreen).toBeVisible();
            await expect(register.successHeading).toBeVisible();

            // 2-3. Attempt registration with the same email
            // and a different username and password.
            const duplicatePage = await context.newPage();
            const duplicateRegister = new RegisterPage(duplicatePage);

            try {
                await duplicateRegister.goto();
                await expect(duplicateRegister.form).toBeVisible();
                await duplicateRegister.fill(duplicate);

                const duplicateResponse = await submitRegistration(
                    duplicatePage,
                    duplicateRegister
                );

                // 4. Verify rejection by the backend and the UI.
                expect(duplicateResponse.status()).toBe(409);

                await expect(duplicatePage)
                    .toHaveURL(/\/register\/?(?:\?.*)?$/);

                await expect(duplicateRegister.apiError).toBeVisible();
                await expect(duplicateRegister.successScreen)
                    .toHaveCount(0);

                // 5. Verify that the rejected registration
                // did not reserve the new username.
                const retry = await request.post(apiURL, {
                    data: {
                        login: duplicate.login,
                        displayName: duplicate.displayName,
                        email: `kan132-retry-${id}@example.test`,
                        password: duplicate.password,
                    },
                });

                expect(retry.status()).toBe(201);

            } finally {
                await duplicatePage.close();
            }

            // 6. Verify that the original account still works
            // and its identity has not been overwritten.
            const login = new LoginPage(page);

            await expect(register.openLoginAfterSuccess).toBeVisible();
            await register.openLoginAfterSuccess.click();

            await expect(login.modal).toBeVisible();

            await login.fill({
                login: original.login,
                password: original.password,
            });

            await login.submit();

            await expect(login.modal).toBeHidden();
            await expect(page).toHaveURL(/\/$/);

            const userCard = page.locator('.navbar-user-card');

            // Original account still authenticates and shows its identity.
            await expect(userCard).toContainText(original.displayName);
            await expect(userCard).not.toContainText(duplicate.displayName);
        });
});
