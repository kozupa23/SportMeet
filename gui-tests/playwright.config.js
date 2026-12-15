import {defineConfig, devices} from '@playwright/test';

// Standalone suite: never reads the root playwright.config.ts and never runs old tests.
export default defineConfig({
    testDir: './specs',
    testMatch: '**/*.spec.js',
    fullyParallel: true,
    forbidOnly: Boolean(process.env.CI),
    retries: process.env.CI ? 1 : 0,
    workers: process.env.CI ? 1 : undefined,
    reporter: [['list'], ['html', {open: 'never', outputFolder: './playwright-report'}]],
    use: {
        baseURL: 'http://127.0.0.1:5173',
        trace: 'on-first-retry',
        screenshot: 'only-on-failure',
    },
    projects: [{
        name: 'chromium',
        use: {...devices['Desktop Chrome']},
    }],
    webServer: {
        command: 'npm run dev --prefix ../sportmeet-frontend -- --host 127.0.0.1 --port 5173 --strictPort',
        url: 'http://127.0.0.1:5173/register',
        reuseExistingServer: !process.env.CI,
        timeout: 90_000,
    },
});
