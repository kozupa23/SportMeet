import {expect, test} from '../fixtures/guiTest.js';
import {LoginPage} from '../pages/LoginPage.js';
import {loginData} from '../fixtures/data.js';
import {mockCurrentUser, mockLogin} from '../fixtures/apiMocks.js';

test.describe('SportMeet | login modal GUI (current React)', () => {
    test('form, HTML fields and registration navigation are available', async ({page}) => {
        await mockCurrentUser(page);
        const login = new LoginPage(page);
        await login.goto();
        await expect(login.form).toBeVisible();
        await expect(login.login).toBeVisible();
        await expect(login.password).toBeVisible();
        await expect(login.submitButton).toBeVisible();
        await login.registrationLink.click();
        await expect(page).toHaveURL(/\/register$/);
    });

    test('invalid credentials (HTTP 401) show error and keep login modal open', async ({page}) => {
        const requests = await mockLogin(page, 401);
        await mockCurrentUser(page);
        const login = new LoginPage(page);
        const data = loginData({login: 'nonexistent_gui_user', password: 'WrongPass123'});
        await login.goto();
        await login.fill(data);
        await login.submit();
        await expect(login.apiError).toContainText('Nesprávné');
        await expect(login.form).toBeVisible();
        await expect(page).toHaveURL(/\/$/);
        expect(requests).toEqual([{
            method: 'POST', login: data.login, password: data.password, csrf: 'gui-csrf-token',
        }]);
    });

    test('success (HTTP 200) closes modal and shows logged-in user on dashboard', async ({page}) => {
        const requests = await mockLogin(page, 200);
        await mockCurrentUser(page, () => requests.length > 0);
        const login = new LoginPage(page);
        await login.goto();
        await login.fill(loginData());
        await login.submit();
        await expect(login.modal).toBeHidden();
        await expect(page.locator('.navbar-user-card')).toContainText('Playwright GUI User');
        await expect(page).toHaveURL(/\/$/);
        expect(requests).toHaveLength(1);
    });
});
