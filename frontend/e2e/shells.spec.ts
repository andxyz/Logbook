import process from 'node:process';
import { AxeBuilder } from '@axe-core/playwright';
import { devices, expect, test as base, type Page } from '@playwright/test';

const appUrl = process.env.LOGBOOK_URL_APP ?? '';
const wwwUrl = process.env.LOGBOOK_URL_WWW ?? '';

const test = base.extend<{ problems: string[] }>({
  problems: [
    async ({ page }, use) => {
      const problems: string[] = [];
      page.on('pageerror', (error) => problems.push(`uncaught error: ${error.message}`));
      await page.exposeFunction('reportPolicyViolation', (text: string) => problems.push(`content security policy: ${text}`));
      await page.addInitScript(() => {
        document.addEventListener('securitypolicyviolation', (event) => {
          const report = (window as unknown as { reportPolicyViolation: (text: string) => void }).reportPolicyViolation;
          report(`${event.violatedDirective} blocked ${event.blockedURI}`);
        });
      });
      await use(problems);
      expect(problems).toEqual([]);
    },
    { auto: true },
  ],
});

const appName = (page: Page) => page.locator('meta[name="logbook-app"]').getAttribute('content');

async function markDocument(page: Page) {
  await page.evaluate(() => Object.assign(window, { sameDocument: true }));
}

const openMenu = (page: Page) => page.getByRole('button', { name: 'Menu' }).click();

const isSameDocument = (page: Page) => page.evaluate(() => 'sameDocument' in window);

test('the public site is prerendered and its runtime starts', async ({ page, request }) => {
  const html = await (await request.get(`${wwwUrl}/`)).text();
  expect(html).toMatch(/<h1[^>]*>(<!--.*?-->)*Logbook(<!--.*?-->)*<\/h1>/);

  const runtime = page.waitForResponse((response) => response.url().includes('/_app/immutable/entry/app.') && response.ok());
  await page.goto(`${wwwUrl}/`);
  await runtime;
  expect(await appName(page)).toBe('www');
  await expect(page).toHaveTitle('Logbook');
});

test('the three apps are dark with a light system setting', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'light' });
  for (const url of [`${wwwUrl}/`, '/', '/login', '/admin']) {
    await page.goto(url);
    await expect(page.locator('html')).toHaveCSS('background-color', 'rgb(18, 18, 18)');
  }
});

test('the public site sends a visitor to the login page of the app host', async ({ page }) => {
  await page.goto(`${wwwUrl}/`);
  await markDocument(page);
  await openMenu(page);
  await page.getByRole('link', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in to Logbook' })).toBeVisible();
  expect(page.url()).toBe(`${appUrl}/login`);
  expect(await isSameDocument(page)).toBe(false);
});

test('an unknown page of the public site is its own 404 page', async ({ page }) => {
  const response = await page.goto(`${wwwUrl}/no-such-page`);
  expect(response?.status()).toBe(404);
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
});

test('the app shell starts on a deep link and shows a visitor as not signed in', async ({ page }) => {
  await page.goto('/pilot/lb_123');
  await expect(page.getByRole('heading', { name: 'Logbook app' })).toBeVisible();
  await expect(page.getByText('Path: /pilot/lb_123')).toBeVisible();
  await expect(page.locator('[data-session="signed-out"]')).toBeVisible();
  expect(await appName(page)).toBe('app');
});

test('the app shell shows a signed-in user after the dev login', async ({ page }) => {
  const login = await page.request.post(`/dev/login?user=browser-${Date.now()}`);
  expect(login.status()).toBe(204);
  await page.goto('/');
  await expect(page.locator('[data-session="signed-in"]')).toBeVisible();
});

test('a sign-out ends the session', async ({ page }) => {
  await page.request.post(`/dev/login?user=browser-${Date.now()}`);
  await page.goto('/pilot/lb_123');
  await markDocument(page);
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.locator('[data-session="signed-out"]')).toBeVisible();
  await expect(page.getByText('Path: /', { exact: true })).toBeVisible();
  expect(await isSameDocument(page)).toBe(false);
  expect((await page.request.get('/v1/logbooks')).status()).toBe(401);
});

test('a sign-out that fails shows a message and keeps the page', async ({ page }) => {
  await page.request.post(`/dev/login?user=browser-${Date.now()}`);
  await page.route('**/v1/auth/logout', (route) => route.fulfill({ status: 500 }));
  await page.goto('/');
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('alert')).toHaveText('The sign-out did not work. Try again.');
  await expect(page.locator('[data-session="signed-in"]')).toBeVisible();
});

test('a page from the back/forward cache loads again', async ({ page }) => {
  await page.goto('/pilot');
  await expect(page.locator('[data-session="signed-out"]')).toBeVisible();
  await markDocument(page);
  const reloaded = page.waitForEvent('load');
  await page.evaluate(() => void window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true })));
  await reloaded;
  expect(await isSameDocument(page)).toBe(false);
});

const signInButton = (page: Page) => page.getByRole('button', { name: 'Continue with Google' });

async function googleStarts(page: Page) {
  const starts: URLSearchParams[] = [];
  await page.route('**/v1/auth/google/start*', async (route) => {
    starts.push(new URL(route.request().url()).searchParams);
    await route.fulfill({ contentType: 'text/html', body: '<h1>Google</h1>' });
  });
  return starts;
}

test('the login page is prerendered, and its button waits for the runtime', async ({ page, request }) => {
  const html = await (await request.get('/login')).text();
  expect(html).toContain('Continue with Google');
  expect(html).toMatch(/<button[^>]* disabled/);
  expect(html).not.toContain('Dev login');

  await page.goto('/login');
  await expect(signInButton(page)).toBeEnabled();
  await expect(page.getByRole('alert')).toHaveCount(0);
  expect(
    await signInButton(page)
      .locator('img')
      .evaluate((logo: HTMLImageElement) => logo.naturalWidth),
  ).toBe(20);
});

test('the login page has one text for an account that is not allowed and one for every other error', async ({ page }) => {
  const alert = page.getByRole('alert');
  await page.goto('/login?error=account_not_allowed');
  await expect(alert).toContainText(
    'This Google account cannot use Logbook. Use your @andxyz.com account. If you did, ask an administrator.',
  );
  await expect(alert.getByText('error=account_not_allowed', { exact: true })).toBeVisible();
  for (const error of ['login_failed', 'access_denied', '']) {
    await page.goto(`/login?error=${error}`);
    await expect(alert).toContainText('The sign-in did not work. Try again.');
    await expect(alert.getByText('error=login_failed', { exact: true })).toBeVisible();
  }
});

test('the login page does not print an error value that it does not know', async ({ page }) => {
  await page.goto(`/login?error=${encodeURIComponent('<b>pwned</b>')}`);
  await expect(page.getByRole('alert').getByText('error=login_failed', { exact: true })).toBeVisible();
  expect(await page.locator('body').innerText()).not.toContain('pwned');
});

test('the button starts the login, and return_to goes with it only when it is a path of the app', async ({ page }) => {
  const starts = await googleStarts(page);
  for (const returnTo of ['/pilot/lb_123', '//evil.example/x', 'https://evil.example']) {
    await page.goto(`/login?return_to=${returnTo}`);
    await signInButton(page).click();
    await expect(page.getByRole('heading', { name: 'Google' })).toBeVisible();
  }
  expect(starts.map((start) => Object.fromEntries(start))).toEqual([{ return_to: '/pilot/lb_123' }, {}, {}]);
});

test('the button has the focus after the load, and Enter starts the login', async ({ page }) => {
  const starts = await googleStarts(page);
  await page.goto('/login');
  await expect(signInButton(page)).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Google' })).toBeVisible();
  expect(starts.map((start) => Object.fromEntries(start))).toEqual([{}]);
});

test('a click shows that Google opens, a second click does nothing, and the button works again after the back button', async ({ page }) => {
  let starts = 0;
  await page.route('**/v1/auth/google/start*', async (route) => {
    starts++;
    await route.fulfill({ status: 204 }); // the browser stays on the page
  });
  await page.goto('/login');
  await signInButton(page).click();
  const opening = page.getByRole('button', { name: 'Opening Google…' });
  await expect(opening).toHaveAttribute('aria-busy', 'true');
  await expect(opening).toBeFocused();
  await page.evaluate(() => document.querySelector('button')?.click());
  await expect.poll(() => starts).toBe(1);

  await page.evaluate(() => void window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true })));
  await signInButton(page).click();
  await expect(opening).toBeVisible();
  await expect.poll(() => starts).toBe(2);
});

test('axe finds no violation on the login page', async ({ page }) => {
  for (const path of ['/login', '/login?error=account_not_allowed']) {
    await page.goto(path);
    await expect(signInButton(page)).toBeEnabled();
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  }
});

test('the login page has no cut text with text of 200 % on a small phone', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  await page.goto('/login?error=account_not_allowed');
  await expect(page.getByRole('alert')).toBeVisible();
  const cut = await page.evaluate(() => {
    document.documentElement.style.fontSize = '200%';
    const wide = [...document.querySelectorAll('body *')].filter((element) => element.getBoundingClientRect().right > innerWidth + 1);
    const clipped = [...document.querySelectorAll('button, p, h1')].filter(
      (element) => element.scrollWidth > element.clientWidth + 1 || element.scrollHeight > element.clientHeight + 1,
    );
    return [...wide, ...clipped].map((element) => element.outerHTML);
  });
  expect(cut).toEqual([]);
});

test('a phone does not focus the button', async ({ browser }) => {
  const phone = await browser.newContext({ ...devices['Pixel 7'], ignoreHTTPSErrors: true });
  const page = await phone.newPage();
  await page.goto('/login');
  await expect(signInButton(page)).toBeEnabled();
  await expect(signInButton(page)).not.toBeFocused();
  await phone.close();
});

test('the hint about the account is not next to the alert that says the same', async ({ page }) => {
  const hint = page.getByText('Use your @andxyz.com account.', { exact: true });
  await page.goto('/login?error=login_failed');
  await expect(page.getByRole('alert')).toBeVisible();
  await expect(hint).toBeVisible();
  await page.goto('/login?error=account_not_allowed');
  await expect(page.getByRole('alert')).toBeVisible();
  await expect(hint).toHaveCount(0);
});

test('a link from the app to the admin app loads a new document, and the link back does too', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Logbook app' })).toBeVisible();
  await markDocument(page);
  await openMenu(page);
  await page.getByRole('link', { name: 'Admin' }).click();
  await expect(page.getByRole('heading', { name: 'Logbook admin' })).toBeVisible();
  expect(await appName(page)).toBe('admin');
  expect(await isSameDocument(page)).toBe(false);

  await markDocument(page);
  await openMenu(page);
  await page.getByRole('link', { name: 'App', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Logbook app' })).toBeVisible();
  expect(await isSameDocument(page)).toBe(false);
});

test('the nav stays at the top of a phone while the page scrolls, and it does not hide the focus', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  for (const url of [`${wwwUrl}/`, '/', '/admin']) {
    await page.goto(url, { waitUntil: 'networkidle' }); // the runtime of the public site removes what it did not make
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await page.evaluate(() => {
      const main = document.querySelector('main')!;
      const link = (text: string) => Object.assign(document.createElement('a'), { href: '#', textContent: text });
      const space = (height: number) => Object.assign(document.createElement('div'), { style: `height: ${height}px` });
      main.append(space(1500), link('first'), space(200), link('last'), space(1500));
    });
    const nav = page.getByRole('navigation', { name: 'Sites' });
    const first = page.getByRole('link', { name: 'first' });
    await page.getByRole('link', { name: 'last' }).focus();
    await first.evaluate((link) => scrollBy(0, link.getBoundingClientRect().top - 10));
    const { y, height } = (await nav.boundingBox())!;
    expect(y).toBe(0);
    expect((await first.boundingBox())!.y).toBeLessThan(height);

    await page.keyboard.press('Shift+Tab');
    await expect(first).toBeFocused();
    expect((await first.boundingBox())!.y).toBeGreaterThanOrEqual(height);

    const scrolled = await page.evaluate(() => scrollY);
    await page.getByRole('button', { name: 'Menu' }).focus();
    expect(await page.evaluate(() => scrollY)).toBe(scrolled);
    await openMenu(page);
    await expect(nav.getByRole('link').first()).toBeInViewport({ ratio: 1 });
    expect(await page.evaluate(() => scrollY)).toBe(scrolled);
    await page.keyboard.press('Escape');
    await expect(nav.getByRole('link')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Menu' })).toBeFocused();
    await openMenu(page);
    await page.mouse.click(20, 400);
    await expect(nav.getByRole('link')).toHaveCount(0);
  }
});

test('the menu of the public site opens before the JavaScript arrives', async ({ browser }) => {
  const context = await browser.newContext({ javaScriptEnabled: false, ignoreHTTPSErrors: true });
  const page = await context.newPage();
  await page.goto(`${wwwUrl}/`);
  await openMenu(page);
  await expect(page.getByRole('link', { name: 'Sign in' })).toBeVisible();
  await context.close();
});

test('the nav fits a small phone with text of 200 %', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  await page.goto('/');
  await expect(page.locator('[data-session="signed-out"]')).toBeVisible();
  await page.evaluate(() => (document.documentElement.style.fontSize = '200%'));
  await openMenu(page);
  for (const link of await page.getByRole('navigation').getByRole('link').all()) await expect(link).toBeInViewport({ ratio: 1 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
});

test('a plain link from the app to an admin path leaves the app router', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Logbook app' })).toBeVisible();
  await page.evaluate(() => {
    const link = Object.assign(document.createElement('a'), { href: '/admin/users/7', textContent: 'plain admin link' });
    document.body.append(link);
  });
  await page.getByRole('link', { name: 'plain admin link' }).click();
  await expect(page.getByRole('heading', { name: 'Logbook admin' })).toBeVisible();
  await expect(page.getByText('Path: /admin/users/7')).toBeVisible();
});

test('a link inside the app stays in the same document', async ({ page }) => {
  await page.goto('/pilot');
  await expect(page.locator('[data-session="signed-out"]')).toBeVisible();
  await markDocument(page);
  await page.getByRole('link', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in to Logbook' })).toBeVisible();
  expect(page.url()).toBe(`${appUrl}/login?return_to=/pilot`);
  expect(await isSameDocument(page)).toBe(true);
});
