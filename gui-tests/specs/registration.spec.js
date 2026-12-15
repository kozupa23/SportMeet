import {expect, test} from '../fixtures/guiTest.js';
import {RegisterPage} from '../pages/RegisterPage.js';
import {LoginPage} from '../pages/LoginPage.js';
import {registrationData} from '../fixtures/data.js';
import {mockRegistration} from '../fixtures/apiMocks.js';

test.describe('SportMeet | registration GUI (current React)', () => {
    test('required fields show validation errors', async ({page}) => {
        const form = new RegisterPage(page);
        await form.goto();
        await expect(form.form).toBeVisible();
        for (const field of [form.login, form.displayName, form.email, form.password, form.confirmPassword]) {
            await expect(field).toBeVisible();
        }
        await form.submit();
        for (const field of ['login', 'displayName', 'email', 'password', 'confirmPassword']) {
            await expect(form.fieldError(field)).toBeVisible();
        }
    });

    test('invalid email is rejected', async ({page}) => {
        const form = new RegisterPage(page);
        await form.goto();
        await form.fill(registrationData({email: 'invalid-email'}));
        await form.submit();
        await expect(form.fieldError('email')).toBeVisible();
        await expect(form.email).toHaveAttribute('aria-invalid', 'true');
    });

    test('mismatched passwords are rejected', async ({page}) => {
        const form = new RegisterPage(page);
        await form.goto();
        await form.fill(registrationData({confirmPassword: 'DifferentPass123'}));
        await form.submit();
        await expect(form.fieldError('confirmPassword')).toBeVisible();
    });

    test('weak password is rejected', async ({page}) => {
        const form = new RegisterPage(page);
        await form.goto();
        await form.fill(registrationData({password: 'weakpass', confirmPassword: 'weakpass'}));
        await form.submit();
        await expect(form.fieldError('password')).toBeVisible();
    });

    test('show passwords checkbox toggles the HTML input type', async ({page}) => {
        const form = new RegisterPage(page);
        await form.goto();
        await expect(form.password).toHaveAttribute('type', 'password');
        await form.showPasswords.check();
        await expect(form.password).toHaveAttribute('type', 'text');
        await expect(form.confirmPassword).toHaveAttribute('type', 'text');
        await form.showPasswords.uncheck();
        await expect(form.password).toHaveAttribute('type', 'password');
    });

    test('success (HTTP 201) shows confirmation and opens login modal', async ({page}) => {
        const requests = await mockRegistration(page, 201);
        const form = new RegisterPage(page);
        const data = registrationData();
        await form.goto();
        await form.fill(data);
        await form.submit();
        await expect(form.successHeading).toBeVisible();
        await expect(form.successScreen).toContainText('Nyní se můžete přihlásit');
        await expect(page).toHaveURL(/\/register$/);
        expect(requests).toEqual([{
            method: 'POST', body: {
                login: data.login, displayName: data.displayName, email: data.email, password: data.password,
            }
        }]);
        await form.openLoginAfterSuccess.click();
        const login = new LoginPage(page);
        await expect(login.form).toBeVisible();
    });

    test('duplicate account (HTTP 409) shows error and keeps registration form', async ({page}) => {
        const requests = await mockRegistration(page, 409);
        const form = new RegisterPage(page);
        await form.goto();
        await form.fill(registrationData());
        await form.submit();
        await expect(form.apiError).toContainText('již existuje');
        await expect(form.form).toBeVisible();
        await expect(page).toHaveURL(/\/register$/);
        expect(requests).toHaveLength(1);
    });
});
