// Page Object Model for current React login form (not the legacy /login from PR #6).
export class LoginPage {
  constructor(page) {
    this.page = page;
    this.form = page.getByTestId('login-form');
    this.login = page.getByTestId('input-email'); // Existing frontend test id is named 'email'.
    this.password = page.getByTestId('input-password');
    this.submitButton = page.getByTestId('submit-btn');
    this.registrationLink = page.getByTestId('link-register');
    this.apiError = page.locator('.register-card > p[role="alert"]');
    this.registeredMessage = page.getByRole('status');
  }

  async goto() { await this.page.goto('/login'); }
  async fill({ login, password }) {
    await this.login.fill(login);
    await this.password.fill(password);
  }
  async submit() { await this.submitButton.click(); }
}
