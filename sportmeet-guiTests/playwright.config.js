import {defineConfig, devices} from '@playwright/test';
import {loadGuiTestsConfig} from './guiTests-env.js';

const {webPort} = loadGuiTestsConfig();
const baseURL = `http://127.0.0.1:${webPort}`;

// Full end-to-end GUI test suite: real browser -> React -> REST API -> Spring Boot -> test PostgreSQL.
export default defineConfig({
    testDir: './tests',
    testMatch: '**/*.spec.js',
    fullyParallel: false,
    forbidOnly: Boolean(process.env.CI),
    retries: process.env.CI ? 1 : 0,
    workers: 1,
    reporter: [['list'], ['html', {open: 'never', outputFolder: './playwright-report'}]],
    use: {
        baseURL,
        trace: 'retain-on-failure',
        screenshot: 'only-on-failure',
    },
    projects: [{name: 'chromium', use: {...devices['Desktop Chrome']}}],
    webServer: {
        command: 'npm run dev --prefix ../sportmeet-frontend -- --config vite.config.guiTests.js',
        url: `${baseURL}/register`,
        reuseExistingServer: !process.env.CI,
        timeout: 90_000,
    },
});
