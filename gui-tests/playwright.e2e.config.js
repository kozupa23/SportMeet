import {defineConfig, devices} from '@playwright/test';
import {loadE2eConfig} from './e2e-env.js';

const {webPort} = loadE2eConfig();
const baseURL = `http://127.0.0.1:${webPort}`;

// KAN-128: real E2E suite. Separate from 10 mocked GUI tests in ./specs.
export default defineConfig({
    testDir: './e2e',
    testMatch: '**/*.spec.js',
    fullyParallel: false,
    forbidOnly: Boolean(process.env.CI),
    retries: 0,
    workers: 1,
    reporter: [['list'], ['html', {open: 'never', outputFolder: './playwright-report'}]],
    use: {
        baseURL,
        trace: 'retain-on-failure',
        screenshot: 'only-on-failure',
        ...devices['Desktop Chrome'],
    },
    projects: [{name: 'chromium', use: {...devices['Desktop Chrome']}}],
    webServer: {
        command: 'npm run dev --prefix ../sportmeet-frontend -- --config vite.config.e2e.js',
        url: `${baseURL}/register`,
        reuseExistingServer: !process.env.CI,
        timeout: 90_000,
    },
});
