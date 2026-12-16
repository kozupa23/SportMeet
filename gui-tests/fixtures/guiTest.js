import {expect, test as base} from '@playwright/test';

// Safety: all /api/v1/ requests are mocked or blocked, never sent to real backend.
// A specific page.route registered by a test takes priority over this catch-all.
export const test = base.extend({
    page: async ({page}, use) => {
        await page.route('**/api/v1/**', route => route.fulfill({
            status: 503,
            contentType: 'application/json',
            body: JSON.stringify({error: 'Unexpected API call in isolated GUI test'}),
        }));
        await use(page);
    },
});

export {expect};
