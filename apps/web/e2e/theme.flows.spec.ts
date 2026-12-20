/**
 * Light and dark look (owner's request, 15 Dec 2026): the moon / sun button in the top bar. The choice is
 * kept on this computer; until it is pressed the app follows the computer's own setting.
 */
import { expect, test, type Page } from '@playwright/test';
import { APP, freshShop, newPage, signIn, signInAs } from './setup';

const bg = (page: Page) => page.evaluate(() => getComputedStyle(document.body).backgroundColor);
const LIGHT = 'rgb(242, 246, 245)';
const DARK = 'rgb(11, 19, 18)';

test('Dark / light button: switches at once, kept after reload, on the sign-in page too', async ({ browser }) => {
  const page = await newPage(browser, 1366);
  await signIn(page);
  const btn = page.locator('#themeBtn');
  await expect(btn).toHaveAttribute('aria-label', 'Switch to dark mode');
  expect(await bg(page)).toBe(LIGHT);

  await btn.click();
  expect(await bg(page)).toBe(DARK);
  await expect(btn).toHaveAttribute('aria-label', 'Switch to light mode');

  // the chosen sub-item in the side menu stays readable: light writing on the dark card
  await page.goto(APP + '/sales');
  await expect(page.locator('.subs .ni.on')).toHaveCSS('color', 'rgb(233, 235, 244)');

  await page.reload();
  await page.waitForSelector('#themeBtn');
  expect(await bg(page)).toBe(DARK);
  // someone already signed in is sent on from the sign-in page to the app: wait for that, as opening '/' by hand
  // at the same moment makes one of the two cancel the other (net::ERR_ABORTED). toHaveURL and not waitForURL,
  // which fails with the same error when the app sends them on before the sign-in page has finished loading
  await page.goto(APP + '/login', { waitUntil: 'commit' });
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(page).toHaveURL(APP + '/');
  await btn.click();
  expect(await bg(page)).toBe(LIGHT);
});

test('Dark / light button: follows the computer until pressed, then the choice wins', async ({ browser }) => {
  const page = await newPage(browser, 1366);
  await page.emulateMedia({ colorScheme: 'dark' });
  await signIn(page);
  expect(await bg(page)).toBe(DARK);
  await expect(page.locator('#themeBtn')).toHaveAttribute('aria-label', 'Switch to light mode');
  await page.emulateMedia({ colorScheme: 'light' });
  await expect(page.locator('#themeBtn')).toHaveAttribute('aria-label', 'Switch to dark mode');
  await page.emulateMedia({ colorScheme: 'dark' });
  await page.locator('#themeBtn').click();
  expect(await bg(page)).toBe(LIGHT);
});

test('Dark mode: paper still prints in the light look, and the screen is dark again afterwards', async ({ browser, request }) => {
  const who = await freshShop(request, 'commission-shop');
  const page = await newPage(browser, 1366);
  await page.addInitScript(() => {
    localStorage.setItem('erp-theme', 'dark');
    window.print = () => { document.body.dataset.printBg = getComputedStyle(document.body).backgroundColor; };
  });
  await signInAs(page, who);
  for (const [path, open] of [['/sales', '#slRows tr'], ['/parties', 'main.page button:has-text("Statement")']] as const) {
    await page.goto(APP + path);
    await page.locator(open).first().click();
    if (path === '/parties') await page.click('#psPrint');
    await page.locator('#ipvPrint').click();
    await expect(page.locator('body')).toHaveAttribute('data-print-bg', LIGHT);
    await page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
    expect(await bg(page)).toBe(DARK);
  }
});
