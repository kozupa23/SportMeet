import { randomUUID } from 'node:crypto';
import pg from 'pg';
import { test, expect } from '@playwright/test';
import { RegisterPage } from '../pages/RegisterPage.js';
import { LoginPage } from '../pages/LoginPage.js';

const { Client } = pg;

// KAN-128: Real browser -> React -> REST API -> Spring Boot -> test PostgreSQL.
// This file intentionally DOES NOT import fixtures/guiTest.js: no API mocks.
test('KAN-128: registration creates exactly one active user without membership', async ({ page }) => {
  test.setTimeout(60_000);

  const dbName = 'sportmeet_test_kan135';
  const dbPassword = process.env.SPORTMEET_E2E_DB_PASSWORD;
  if (!dbPassword) {
    throw new Error('SPORTMEET_E2E_DB_PASSWORD is missing. Run Start-KAN128-E2E.ps1.');
  }

  const suffix = randomUUID().replaceAll('-', '');
  const data = {
    login: `kan128e2e${suffix}`,
    displayName: 'KAN-128 E2E User',
    email: `kan128-${suffix}@example.test`,
    password: 'SafePass123',
    confirmPassword: 'SafePass123',
  };

  const db = new Client({
    host: '127.0.0.1',
    port: 5432,
    database: dbName,
    user: 'sportmeet_kan135',
    password: dbPassword,
    connectionTimeoutMillis: 10_000,
  });

  let connected = false;
  try {
    await db.connect();
    connected = true;

    // Hard stop if this test is ever pointed at a non-test database.
    const databaseCheck = await db.query('SELECT current_database() AS database');
    expect(databaseCheck.rows[0].database).toBe(dbName);

    // 2. Unique identity does not exist prior to registration.
    const before = await db.query(
      'SELECT COUNT(*)::integer AS total FROM t_user WHERE login = $1 OR email = $2',
      [data.login, data.email],
    );
    expect(before.rows[0].total).toBe(0);

    // 1. User fills in the real React registration form.
    const form = new RegisterPage(page);
    await form.goto();
    await expect(form.form).toBeVisible();
    await form.fill(data);

    // 3. Capture the full REAL backend response before React navigates to /login.
    // route.fetch() forwards the POST to the real REST server; it is NOT a mock.
    const actualResponses = [];
    await page.route('**/api/v1/users', async route => {
      if (route.request().method() !== 'POST') {
        await route.continue();
        return;
      }
      const realResponse = await route.fetch({ timeout: 20_000, maxRedirects: 0 });
      const body = await realResponse.text();
      actualResponses.push({
        status: realResponse.status(),
        headers: realResponse.headers(),
        body,
        sent: route.request().postDataJSON(),
      });
      await route.fulfill({ response: realResponse });
    });

    await form.submit();
    await expect(page).toHaveURL(/\/login$/);
    expect(actualResponses).toHaveLength(1);
    const response = actualResponses[0];
    expect(response.status).toBe(201);
    expect(response.sent).toEqual({
      login: data.login,
      displayName: data.displayName,
      email: data.email,
      password: data.password,
    });
    const responseText = response.body;
    const userResponse = JSON.parse(responseText);
    expect(userResponse.id).toBeTruthy();
    expect(userResponse.login).toBe(data.login);
    expect(userResponse.displayName).toBe(data.displayName);
    expect(userResponse.email).toBe(data.email);
    expect(userResponse.state).toBe('ACTIVE');
    expect(response.headers.location).toBe(`/api/v1/users/${userResponse.id}`);

    // 7. API must not disclose a cleartext password or a password hash.
    expect(responseText).not.toContain(data.password);
    for (const forbidden of ['password', 'passwordHash', 'password_hash', 'hash']) {
      expect(Object.hasOwn(userResponse, forbidden)).toBe(false);
    }

    // A user-facing success indicator appears after the real registration.
    const login = new LoginPage(page);
    await expect(login.registeredMessage).toBeVisible();

    // 4. Exactly one account was stored with this generated identity.
    const stored = await db.query(
      `SELECT id, login, display_name, email, password_hash, state, valid
         FROM t_user
        WHERE login = $1 OR email = $2`,
      [data.login, data.email],
    );
    expect(stored.rowCount).toBe(1);
    const user = stored.rows[0];

    // 5. Persisted fields and approved initial state are correct.
    expect(String(user.id)).toBe(String(userResponse.id));
    expect(user.login).toBe(data.login);
    expect(user.display_name).toBe(data.displayName);
    expect(user.email).toBe(data.email);
    expect(user.state).toBe('ACTIVE');
    expect(user.valid).toBe(true);
    expect(user.password_hash).toBeTruthy();
    expect(user.password_hash).not.toBe(data.password);

    // 6. Registration must not create any sports-group membership.
    const membership = await db.query(
      'SELECT COUNT(*)::integer AS total FROM t_group_membership WHERE user_id = $1',
      [user.id],
    );
    expect(membership.rows[0].total).toBe(0);
  } finally {
    if (connected) {
      try {
        // Delete only the account with BOTH unique test values.
        // Do not touch unrelated users or any membership records.
        await db.query('DELETE FROM t_user WHERE login = $1 AND email = $2',
          [data.login, data.email]);
      } finally {
        await db.end();
      }
    }
  }
});
