import {expect, test} from '@playwright/test';
import {RegisterPage} from '../pages/RegisterPage.js';

// KAN-129: required registration fields on the real React UI; no mocks, no SQL.
// Invalid input must be rejected client-side without POST /api/v1/users.
const valid = {
    login: 'kan129_user',
    displayName: 'KAN-129 Test User',
    email: 'kan129@example.test',
    password: 'ValidPass123',
    confirmPassword: 'ValidPass123',
};
const fields = Object.keys(valid);

test.describe('KAN-129: required registration fields', () => {
    let register;
    let registrationPosts;

    test.beforeEach(async ({page}) => {
        register = new RegisterPage(page);
        registrationPosts = [];
        page.on('request', request => {
            if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/v1/users') {
                registrationPosts.push(request.url());
            }
        });
        await register.goto();
        await expect(register.form).toBeVisible();
    });

    async function expectRejected(page, invalidFields) {
        for (const field of invalidFields) {
            await expect(register[field]).toHaveAttribute('aria-invalid', 'true');
            await expect(register.fieldError(field)).toBeVisible();
        }
        await expect(page).toHaveURL(/\/register\/?(?:\?.*)?$/);
        await expect(register.successScreen).toHaveCount(0);
        expect(registrationPosts, 'Invalid registration must not POST /api/v1/users').toEqual([]);
    }

    test('empty form shows all errors and sends no POST', async ({page}) => {
        await register.submit();
        await expectRejected(page, fields);
    });

    for (const field of fields) {
        test(`missing ${field} prevents submission`, async ({page}) => {
            await register.fill({...valid, [field]: ''});
            await register.submit();
            await expectRejected(page, [field]);
        });
    }
});
