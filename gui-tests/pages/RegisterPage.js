// Page Object Model: selectors live here, not in every test.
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
    this.showPasswords = page.getByRole('checkbox', { name: 'Zobrazit hesla' });
    this.apiError = page.locator('.register-card > p[role="alert"]');
  }

  async goto() { await this.page.goto('/register'); }

  async fill({ login, displayName, email, password, confirmPassword }) {
    await this.login.fill(login);
    await this.displayName.fill(displayName);
    await this.email.fill(email);
    await this.password.fill(password);
    await this.confirmPassword.fill(confirmPassword);
  }

  async submit() { await this.submitButton.click(); }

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
