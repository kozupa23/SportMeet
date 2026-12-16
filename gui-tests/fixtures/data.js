// Data is fresh per call. All GUI write requests are mocked; no DB test users are created.
export function registrationData(overrides = {}) {
    return {
        login: 'playwright_gui_user',
        displayName: 'Playwright GUI User',
        email: 'playwright-gui@example.test',
        password: 'SafePass123',
        confirmPassword: 'SafePass123',
        ...overrides,
    };
}

export function loginData(overrides = {}) {
    return {
        login: 'playwright_gui_user',
        password: 'SafePass123',
        ...overrides,
    };
}
