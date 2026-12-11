import { defineConfig, devices } from '@playwright/test';

// KAN-128: real E2E suite. Separate from 10 mocked GUI tests in ./specs.
export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.spec.js',
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  workers: 1,
  reporter: [['list'], ['html', { open: 'never', outputFolder: './playwright-report' }]],
  use: {
    baseURL: 'http://127.0.0.1:5174',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    ...devices['Desktop Chrome'],
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: 'npm run dev --prefix ../sportmeet-frontend -- --config vite.config.e2e.js',
    url: 'http://127.0.0.1:5174/register',
    reuseExistingServer: !process.env.CI,
    timeout: 90_000,
  },
});
