// PR #25: Login is now a modal on the dashboard or registration page.
// The React /login route is not a functional standalone login form.
export class LoginPage {
    constructor(page) {
        this.page = page;
        this.modal = page.locator('.modal-overlay .modal-content');
        this.form = this.modal.locator('form');
        // LoginForm presently has no test IDs or label/htmlFor linkage.
        // Scope these locators to the modal form to avoid matching other inputs.
        this.login = this.form.locator('input[type="text"]');
        this.password = this.form.locator('input[type="password"]');
        this.submitButton = this.form.locator('button[type="submit"]');
        this.registrationLink = this.modal.getByRole('button', {name: 'Přejít na registraci'});
        this.apiError = this.modal.locator('.dashboard-error-banner[role="alert"]');
    }

    async goto() {
        await this.page.goto('/');
        await this.page.locator('.dashboard-navbar .login-nav-btn').click();
    }

    async fill({login, password}) {
        await this.login.fill(login);
        await this.password.fill(password);
    }

    async submit() {
        await this.submitButton.click();
    }
}
