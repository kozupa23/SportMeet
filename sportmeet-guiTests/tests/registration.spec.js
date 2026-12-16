import {randomUUID} from 'node:crypto';
import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';
import {LoginPage} from '../pages/LoginPage.js';

// KAN-128: Real Chromium -> React -> REST API -> Spring Boot -> test PostgreSQL.
// This is a USER-FACING E2E test: no API mocks and no direct database queries.
// Test accounts use a unique identity and require a disposable test database.
test('KAN-128: a newly registered user can log in and see their identity', async ({page}) => {
    const suffix = randomUUID().replaceAll('-', '').slice(0, 20);
    const data = {
        login: `kan128e2e${suffix}`,
        displayName: `KAN-128 User ${suffix}`,
        email: `kan128-${suffix}@example.test`,
        password: 'SafePass123',
        confirmPassword: 'SafePass123',
    };

    const register = new RegisterPage(page);
    await register.goto();
    await expect(register.form).toBeVisible();
    await register.fill(data);
    await register.submit();

    // Verify the visible registration result, not a SQL row or a mocked API body.
    await expect(register.successHeading).toBeVisible();
    await expect(register.openLoginAfterSuccess).toBeVisible();

    // The confirmation screen offers this login action to the actual user.
    // A defect in the current RegisterForm handler may prevent authentication.
    const login = new LoginPage(page);
    await register.openLoginAfterSuccess.click();
    await expect(login.modal).toBeVisible();
    await login.fill({login: data.login, password: data.password});
    await login.submit();

    await expect(login.modal).toBeHidden();
    await expect(page).toHaveURL(/\/$/);

    // The session must be authenticated: verify the same newly-created user
    // using what React renders after fetching the signed-in user.
    const userCard = page.locator('.navbar-user-card');
    await expect(userCard).toContainText(data.displayName);
    await expect(userCard).toContainText(data.email);
});
