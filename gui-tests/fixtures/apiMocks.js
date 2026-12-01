// API routes are in-browser mocks. They capture requests but cannot change a real database.
export async function mockRegistration(page, status = 201) {
  const requests = [];
  await page.route('**/api/v1/users', async route => {
    requests.push({
      method: route.request().method(),
      body: route.request().postDataJSON(),
    });
    await route.fulfill({
      status,
      contentType: 'application/json',
      body: JSON.stringify(status === 409
        ? { title: 'Conflict' }
        : { id: 123, login: 'playwright_gui_user' }),
    });
  });
  return requests;
}

export async function mockLogin(page, status = 401) {
  const requests = [];
  await page.route('**/api/v1/auth/csrf', route => route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({ headerName: 'X-CSRF-TOKEN', token: 'gui-csrf-token' }),
  }));
  await page.route('**/api/v1/auth/login', async route => {
    const request = route.request();
    const body = new URLSearchParams(request.postData() ?? '');
    requests.push({
      method: request.method(),
      login: body.get('login'),
      password: body.get('password'),
      csrf: request.headers()['x-csrf-token'],
    });
    await route.fulfill({
      status,
      contentType: 'application/json',
      body: JSON.stringify(status === 200 ? { ok: true } : { error: 'Unauthorized' }),
    });
  });
  return requests;
}

export async function mockCurrentUser(page) {
  await page.route('**/api/v1/users/me', route => route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({
      login: 'playwright_gui_user',
      displayName: 'Playwright GUI User',
      email: 'playwright-gui@example.test',
    }),
  }));
}
