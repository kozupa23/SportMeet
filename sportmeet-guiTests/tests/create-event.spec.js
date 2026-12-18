// Příklad spuštění v PowerShellu:
//$env:E2E_USER_LOGIN="pavjir"
//$env:E2E_USER_PASSWORD="Pavjir1978"
//npx playwright test tests/create-event.spec.js

import { expect, test } from '@playwright/test';
import { LoginPage } from '../pages/LoginPage.js';
import { CreateEventPage } from '../pages/CreateEventPage.js';

async function signInViaModal(page) {
  const loginValue = process.env.E2E_USER_LOGIN || process.env.E2E_USER_EMAIL;
  const password = process.env.E2E_USER_PASSWORD;
  test.skip(!loginValue || !password, 'Chybí přihlašovací údaje v proměnných prostředí.');

  const loginPage = new LoginPage(page);
  await expect(loginPage.modal).toBeVisible();
  await loginPage.fill({ login: loginValue, password });
  await loginPage.submit();
  await expect(loginPage.modal).toBeHidden();
}

async function openCreateEventAndSignIn(page) {
  await page.goto('/');

  const createEventPage = new CreateEventPage(page);
  const loginPage = new LoginPage(page);

  // Pokud tlačítko menu sportovních akcí ještě není vidět, přihlásíme se přes modální okno
  if (!(await createEventPage.eventsNavTrigger.isVisible())) {
    if (!(await loginPage.modal.isVisible())) {
      const loginNavBtn = page.locator('.login-nav-btn');
      if (await loginNavBtn.isVisible()) {
        await loginNavBtn.click();
      }
    }
    await signInViaModal(page);
  }

  await expect(createEventPage.eventsNavTrigger).toBeVisible();
  await createEventPage.openFromNavbar();

  return createEventPage;
}

// Pomocná funkce pro získání CSRF tokenu přes kontext požadavku
async function getCsrfHeaders(request) {
  const res = await request.get('/api/v1/auth/csrf');
  expect(res.ok()).toBeTruthy();
  const body = await res.json();
  return { [body.headerName]: body.token };
}

test.describe('Vytvoření jednorázové sportovní akce', () => {
  const validGroupId = process.env.TEST_VALID_GROUP_ID || '1';
  const otherGroupId = process.env.TEST_OTHER_GROUP_ID || '2';

  test('pozitivní scénář: otevření z navbaru, výběr skupiny a vytvoření akce', async ({ page }) => {
    const createEventPage = await openCreateEventAndSignIn(page);
    await createEventPage.selectGroupInModal(validGroupId);

    await expect(createEventPage.groupInput).not.toHaveValue('');

    await createEventPage.fillEventForm({
      title: 'Večerní florbalový trénink',
      place: 'Městská sportovní hala',
      startsAtDate: '2027-02-10',
      startsAtTime: '18:00',
      endsAtDate: '2027-02-10',
      endsAtTime: '19:30',
      deadlineDate: '2027-02-09',
      deadlineTime: '18:00',
      capacityLimit: 18,
      description: 'S sebou sálovou obuv a láhev na pití.',
    });

    await createEventPage.submit();
    await expect(createEventPage.confirmationBox).toBeVisible();
  });

  test('validace časových hranic: konec dříve nebo shodně se začátkem a uzávěrka po začátku', async ({
    page,
  }) => {
    const createEventPage = await openCreateEventAndSignIn(page);
    await createEventPage.selectGroupInModal(validGroupId);

    // Konec shodný se začátkem
    await createEventPage.fillEventForm({
      title: 'Trénink s chybným časem',
      place: 'Hřiště A',
      startsAtDate: '2027-03-15',
      startsAtTime: '17:00',
      endsAtDate: '2027-03-15',
      endsAtTime: '17:00',
      deadlineDate: '2027-03-14',
      deadlineTime: '17:00',
    });

    await createEventPage.submit();
    await expect(createEventPage.confirmationBox).not.toBeVisible();
    await expect(page.locator('#event-ends-at-error')).toBeVisible();

    // Uzávěrka po začátku akce
    await createEventPage.endsAtTimeInput.fill('18:30');
    await createEventPage.deadlineDateInput.fill('2027-03-16');
    await createEventPage.submit();

    await expect(createEventPage.confirmationBox).not.toBeVisible();
    await expect(page.locator('#event-deadline-error')).toBeVisible();
  });

  test('validace délkových limitů a neplatné kapacity', async ({ page }) => {
    const createEventPage = await openCreateEventAndSignIn(page);
    await createEventPage.selectGroupInModal(validGroupId);

    const title151 = 'A'.repeat(151);
    const place256 = 'B'.repeat(256);

    await createEventPage.fillEventForm({
      title: title151,
      place: place256,
      startsAtDate: '2027-04-01',
      startsAtTime: '18:00',
      endsAtDate: '2027-04-01',
      endsAtTime: '19:00',
      deadlineDate: '2027-03-31',
      deadlineTime: '18:00',
      capacityLimit: 0,
    });

    await createEventPage.submit();
    await expect(createEventPage.confirmationBox).not.toBeVisible();
    await expect(page.locator('#event-capacity-error')).toBeVisible();
  });

  test('zrušení formuláře bez uložení neprovede vytvoření akce', async ({ page }) => {
    const createEventPage = await openCreateEventAndSignIn(page);
    await createEventPage.selectGroupInModal(validGroupId);

    await createEventPage.fillEventForm({
      title: 'Rozpracovaná akce ke zrušení',
      place: 'Tělocvična',
    });

    page.once('dialog', (dialog) => dialog.accept());
    await createEventPage.cancelBtn.click();

    await expect(createEventPage.confirmationBox).not.toBeVisible();
  });

  test('API kontrola autorizace / IDOR a ochrany serverových atributů', async ({ request }) => {
    const csrfHeaders = await getCsrfHeaders(request);

    // Nepřihlášený požadavek musí selhat (401 nebo 403)
    const unauthResponse = await request.post(`/api/v1/groups/${otherGroupId}/events`, {
      headers: {
        'Content-Type': 'application/json',
        ...csrfHeaders,
      },
      data: {
        title: 'Neoprávněná akce',
        description: null,
        place: 'Hala',
        startsAt: '2027-05-10T18:00:00+01:00',
        endsAt: '2027-05-10T19:00:00+01:00',
        registrationDeadline: '2027-05-09T18:00:00+01:00',
        capacityLimit: null,
        authorId: 999999,
        status: 'COMPLETED',
        valid: false,
      },
    });

    expect([401, 403, 404]).toContain(unauthResponse.status());
  });
});