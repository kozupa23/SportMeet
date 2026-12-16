// KAN-128 / PR #25: Page Object for the current SportMeet registration screen.
// Keep selectors here so tests describe user-visible behavior.
export class RegisterPage {
    constructor(page) {
        this.page = page;
        this.form = page.getByTestId('register-form');
        this.login = page.getByTestId('input-login');
        this.displayName = page.getByTestId('input-display-name');
        this.email = page.getByTestId('input-email');
        this.password = page.getByTestId('input-password');
        this.confirmPassword = page.getByTestId('input-confirm-password');
        this.submitButton = page.getByTestId('submit-btn');
        this.showPasswords = page.getByRole('checkbox', {name: 'Zobrazit hesla'});
        this.apiError = page.locator('.register-card > p[role="alert"]');

        // Current frontend shows a confirmation screen; it does not navigate to /login.
        this.successScreen = page.locator('.register-card .success-screen');
        this.successHeading = this.successScreen.getByRole('heading', {name: 'Účet byl vytvořen'});
        this.openLoginAfterSuccess = this.successScreen.getByRole('button', {name: 'Přejít na přihlášení'});
    }

    async goto() {
        await this.page.goto('/register');
    }

    async fill({login, displayName, email, password, confirmPassword}) {
        await this.login.fill(login);
        await this.displayName.fill(displayName);
        await this.email.fill(email);
        await this.password.fill(password);
        await this.confirmPassword.fill(confirmPassword);
    }

    async submit() {
        await this.submitButton.click();
    }

    fieldError(name) {
        const ids = {
            login: 'login-error',
            displayName: 'display_name-error',
            email: 'email-error',
            password: 'password-error',
            confirmPassword: 'confirmPassword-error',
        };
        if (!ids[name]) throw new Error(`Unknown registration field: ${name}`);
        return this.page.locator(`#${ids[name]}`);
    }
}
