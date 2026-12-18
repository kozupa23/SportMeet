// Příklad spuštění v PowerShellu:
//npx playwright test tests/duplicate-case-registration.spec.js

import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';

function createSuffix() {
    return randomUUID().replaceAll('-', '').slice(0, 12);
}

function buildUser({login, displayName, email, password = 'SafePass123'}) {
    return {
        login,
        displayName,
        email,
        password,
        confirmPassword: password,
    };
}

async function expectDuplicateRejected(page, register) {
    await expect(page).toHaveURL(/\/register\/?(?:\?.*)?$/);
    await expect(register.successScreen).toHaveCount(0);
    await expect(register.apiError).toBeVisible();
}

test.describe('Case-insensitive duplicate username and email (1-6)', () => {
    test('1-3: existing username Sportovec01 rejects sportovec01 and SPORTOVEC01', async ({page}) => {
        const register = new RegisterPage(page);
        const runId = createSuffix();
        const baseUsername = `Sportovec01_${runId}`;

        // 1. Existuje účet s uživatelským jménem Sportovec01 (s unikátním sufixem kvůli izolaci běhů)
        await register.goto();
        await expect(register.form).toBeVisible();
        await register.fill(
            buildUser({
                login: baseUsername,
                displayName: `Sportovec ${runId}`,
                email: `base-sportovec-${runId}@example.cz`,
            }),
        );
        await register.submit();
        await expect(register.successHeading).toBeVisible();

        // 2. a 3. Odmítnutí variant lišících se pouze velikostí písmen
        for (const variantLogin of [baseUsername.toLowerCase(), baseUsername.toUpperCase()]) {
            const attemptId = createSuffix();
            await register.goto();
            await expect(register.form).toBeVisible();
            await register.fill(
                buildUser({
                    login: variantLogin,
                    displayName: `Variant ${attemptId}`,
                    email: `variant-user-${attemptId}@example.cz`,
                }),
            );
            await register.submit();
            await expectDuplicateRejected(page, register);
        }
    });

    test('4-6: existing email Hrac@example.cz rejects hrac@example.cz and HRAC@EXAMPLE.CZ', async ({page}) => {
        const register = new RegisterPage(page);
        const runId = createSuffix();
        const baseEmail = `Hrac.${runId}@example.cz`;

        // 4. Existuje účet s e-mailem Hrac@example.cz (s unikátním sufixem kvůli izolaci běhů)
        await register.goto();
        await expect(register.form).toBeVisible();
        await register.fill(
            buildUser({
                login: `hrac_${runId}`,
                displayName: `Hrac ${runId}`,
                email: baseEmail,
            }),
        );
        await register.submit();
        await expect(register.successHeading).toBeVisible();

        // 5. a 6. Odmítnutí variant e-mailu lišících se pouze velikostí písmen
        for (const variantEmail of [baseEmail.toLowerCase(), baseEmail.toUpperCase()]) {
            const attemptId = createSuffix();
            await register.goto();
            await expect(register.form).toBeVisible();
            await register.fill(
                buildUser({
                    login: `other_${attemptId}`,
                    displayName: `Other Player ${attemptId}`,
                    email: variantEmail,
                }),
            );
            await register.submit();
            await expectDuplicateRejected(page, register);
        }
    });
});