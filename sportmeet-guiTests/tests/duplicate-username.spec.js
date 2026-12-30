import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';
import {loadGuiTestsConfig} from '../guiTests-env.js';

// KAN-131: Real React -> REST API -> Spring Boot -> PostgreSQL.
// No API mocks. Database integrity is tested separately in CI.

const {apiPort} = loadGuiTestsConfig();
const apiURL = `http://127.0.0.1:${apiPort}/api/v1/users`;

const scenarios = [
    ['exact duplicate login', login => login],
    ['case-insensitive duplicate login', login => login.toUpperCase()],
];

for (const [scenario, duplicateLogin] of scenarios) {
    test(`KAN-131: rejects ${scenario}`, async ({page, request}) => {
        const id = randomUUID().replaceAll('-', '').slice(0, 16);
        const login = `kan131${id}`;
        const password = 'SafePassword123';

        // Create the original ACTIVE account using the real backend.
        const firstResponse = await request.post(apiURL, {
            data: {
                login,
                displayName: 'Original KAN-131 User',
                email: `original-${id}@example.test`,
                password,
            },
        });

        expect(firstResponse.status()).toBe(201);

        // Attempt a second registration through the real React UI.
        const register = new RegisterPage(page);
        await register.goto();
        await expect(register.form).toBeVisible();

        await register.fill({
            login: duplicateLogin(login),
            displayName: 'Duplicate KAN-131 User',
            email: `different-${id}@example.test`,
            password,
            confirmPassword: password,
        });

        const responsePromise = page.waitForResponse(response =>
            response.request().method() === 'POST' &&
            new URL(response.url()).pathname === '/api/v1/users'
        );

        await register.submit();
        const response = await responsePromise;

        // The backend must reject the duplicate login.
        expect(response.status()).toBe(409);

        // React must display an error, not a success screen.
        await expect(register.apiError).toHaveText(/\S/);
        await expect(register.successScreen).toHaveCount(0);
        await expect(register.form).toBeVisible();
    });
}
