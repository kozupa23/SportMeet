
import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';
import {loadGuiTestsConfig} from '../guiTests-env.js';

// KAN-130: Real React UI and Spring Boot API.
// No mocks. No direct SQL in Playwright.
const {apiPort} = loadGuiTestsConfig();
const apiURL = `http://127.0.0.1:${apiPort}/api/v1/users`;

const invalidEmails = [
    ['missing @', 'user.example.cz'],
    ['missing local part', '@example.cz'],
    ['missing domain', 'user@'],
    ['missing domain dot', 'user@example'],
    ['multiple @ signs', 'user@@example.cz'],
    ['space in local part', 'us er@example.cz'],
    ['space in domain', 'user@exa mple.cz'],
    ['more than 254 characters', 'a'.repeat(245) + '@example.cz'],
];

const validEmails = [
    ['standard', id => `user-${id}@example.cz`],
    ['dot and plus', id => `first.last+${id}@example.com`],
    ['uppercase', id => `USER-${id}@EXAMPLE.CZ`],
    ['surrounding spaces', id => `  Mixed.Case-${id}@Example.CZ  `],
    ['subdomain', id => `user-${id}@mail.example.cz`],
];

function registrationData(email) {
    const id = randomUUID().replaceAll('-', '').slice(0, 16);
    return {
        login: `kan130${id}`,
        displayName: 'KAN-130 Test User',
        email,
        password: 'SafePassword123',
        confirmPassword: 'SafePassword123',
    };
}

test.describe('KAN-130: registration email validation', () => {

    for (const [scenario, email] of invalidEmails) {
        test(`rejects ${scenario}`, async ({page, request}) => {
            const data = registrationData(email);
            const register = new RegisterPage(page);
            const uiPosts = [];

            page.on('request', req => {
                if (req.method() === 'POST' &&
                    new URL(req.url()).pathname === '/api/v1/users') {
                    uiPosts.push(req.url());
                }
            });

            // UI: invalid registration must not reach the API.
            await register.goto();
            await expect(register.form).toBeVisible();
            await register.fill(data);
            await register.submit();

            await expect(register.email).toHaveAttribute('aria-invalid', 'true');
            await expect(register.fieldError('email')).toBeVisible();
            await expect(register.successScreen).toHaveCount(0);
            expect(uiPosts).toEqual([]);

            // API: bypass the UI and test the real backend directly.
            const response = await request.post(apiURL, {
                data: {
                    login: data.login,
                    displayName: data.displayName,
                    email: data.email,
                    password: data.password,
                },
            });

            expect(response.status()).toBe(400);
            const problem = await response.json();
            expect(problem.title).toBe('Invalid registration data');
            expect(problem.detail).toBeTruthy();
            expect(JSON.stringify(problem)).not.toContain(email);

            // Verify that invalid registration did not reserve the login.
            const retry = await request.post(apiURL, {
                data: {
                    login: data.login,
                    displayName: data.displayName,
                    email: `${data.login}@example.test`,
                    password: data.password,
                },
            });

            expect(retry.status()).toBe(201);
        });
    }

    for (const [scenario, createEmail] of validEmails) {
        test(`accepts ${scenario}`, async ({page}) => {
            const id = randomUUID().replaceAll('-', '').slice(0, 12);
            const data = registrationData(createEmail(id));
            const register = new RegisterPage(page);

            await register.goto();
            await expect(register.form).toBeVisible();
            await register.fill(data);

            // Actual browser request through React and Vite proxy.
            const responsePromise = page.waitForResponse(response =>
                response.request().method() === 'POST' &&
                new URL(response.url()).pathname === '/api/v1/users'
            );

            await register.submit();
            const response = await responsePromise;

            expect(response.status()).toBe(201);

            // Verify the real user-visible registration result.
            await expect(register.successScreen).toBeVisible();
            await expect(register.successHeading).toBeVisible();
            await expect(register.form).toHaveCount(0);
        });
    }
});
