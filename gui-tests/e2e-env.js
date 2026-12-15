import {readFileSync} from 'node:fs';

// Single source of truth for the KAN-128 real E2E suite.
// Priority: process environment variables (same names the Spring Boot backend
// itself reads, see application.properties: SERVER_PORT, DB_NAME) win over the
// defaults in gui-tests/e2e.properties. This lets you start the backend with
//   $env:SERVER_PORT=8080; $env:DB_NAME='sportmeet_test_kan135'; mvn spring-boot:run
// and have the E2E tooling automatically match it without editing any config file.
export function loadE2eConfig() {
    const propsPath = new URL('./e2e.properties', import.meta.url);
    const text = readFileSync(propsPath, 'utf-8');
    const defaults = {};
    for (const line of text.split(/\r?\n/)) {
        const trimmed = line.trim();
        if (!trimmed || trimmed.startsWith('#')) continue;
        const [key, ...rest] = trimmed.split('=');
        defaults[key.trim()] = rest.join('=').trim();
    }

    return {
        apiPort: process.env.SERVER_PORT ?? defaults.API_PORT,
        webPort: process.env.E2E_WEB_PORT ?? defaults.WEB_PORT,
        dbName: process.env.DB_NAME ?? defaults.DB_NAME,
    };
}
