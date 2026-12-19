/**
 * The Settings page (owner, 19 Dec 2026, "Design 2"): tabs on top with small cards. Nothing scrolls on a
 * 1440 x 900 screen, the search opens the right card for every entry, and the (i) buttons explain.
 */
import { expect, test, type Page } from '@playwright/test';
import { INDEX, type Found } from '../src/features/settings/search';
import { addStaff } from './staff-reset.data';
import { APP, freshShop, newPage, signInAs } from './setup';

const TABS = ['biz', 'tax', 'txn', 'print', 'items', 'display', 'team', 'backup'];
/** what each tab loads last */
const READY: Record<string, string> = { biz: '#bzGstin', tax: '#pv .pvl.t', txn: '#pxTable tbody tr', print: '#pvPaper .ppage', what: '#pvPaper .ppage', items: '#cPlSet .st-row', display: '#setTxt', team: '#tmList b', backup: '#bkpDest input:not(:disabled)' };
const open = async (page: Page, tab: string) => { await page.click(`#subnav [data-settab="${tab}"]`); await page.waitForSelector('#vSet .st-card'); };
/** what sticks out of its card, or is cut inside its own box (menus and text boxes scroll by themselves) */
const faults = (page: Page) => page.evaluate(() => {
  const out: string[] = [];
  if (document.documentElement.scrollWidth > innerWidth) out.push(`page ${document.documentElement.scrollWidth}px wide`);
  for (const card of document.querySelectorAll('#vSet .st-card, #subnav')) {
    const c = card.getBoundingClientRect();
    for (const e of card.querySelectorAll<HTMLElement>('button, input, select, textarea, b, small, label, h2, td')) {
      const r = e.getBoundingClientRect();
      if (!r.width || e.closest('.ov, .vh, .tgs')) continue;
      if (r.right > c.right + 1 || r.left < c.left - 1 || r.bottom > c.bottom + 1) out.push(`${card.id}: ${e.id || e.textContent} sticks out`);
      if (!/INPUT|SELECT|TEXTAREA/.test(e.tagName) && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).display !== 'inline') out.push(`${card.id}: ${e.id || e.textContent} is cut`);
    }
  }
  return out;
});

test('every tab fits a 1440 x 900 screen without scrolling, and nothing is cut from 1024 to 1920', async ({ browser, request }) => {
  test.setTimeout(120_000);
  const page = await newPage(browser, 1440);
  await signInAs(page, await freshShop(request, 'sales-shop'));
  await page.goto(APP + '/settings');
  const tall: string[] = [], bad: string[] = [];
  for (const width of [1440, 1024, 1280, 1366, 1920]) {
    await page.setViewportSize({ width, height: 900 });
    for (const t of [...TABS, 'what']) {
      await open(page, t === 'what' ? 'print' : t);
      if (t === 'print' || t === 'what') await page.click(`[data-prsub="${t === 'what' ? 'what' : 'look'}"]`);
      await page.waitForSelector(READY[t]!);
      bad.push(...(await faults(page)).map((f) => `${t} at ${width}px: ${f}`));
      const h = await page.evaluate(() => document.documentElement.scrollHeight);
      if (width === 1440 && h > 900) tall.push(`${t} is ${h}px tall`);
      if (process.env.SET_SHOTS) await page.screenshot({ path: `${process.env.SET_SHOTS}/${width}-${t}.png`, fullPage: true });
    }
  }
  expect({ bad, tall }).toEqual({ bad: [], tall: [] });
});

test('search: every entry opens its tab with its card ringed and the setting on screen', async ({ browser, request }) => {
  test.setTimeout(180_000);
  const page = await newPage(browser, 1440);
  await signInAs(page, await freshShop(request));
  await page.goto(APP + '/settings');
  await page.waitForSelector('#setQ');
  for (const f of INDEX as Found[]) {
    await page.fill('#setQ', f.name);
    const path = f.name === f.title ? '' : ` › ${f.title}`;
    const tab = (await page.locator(`#subnav [data-settab="${f.tab}"]`).innerText()).trim();
    const hit = page.locator('#setHits button').filter({ has: page.locator(`small:text-is("${tab + path}")`) }).filter({ hasText: f.name });
    await hit.first().click();
    const card = page.locator(`#${f.card}.hl`);
    await expect(card, f.name).toBeVisible();
    await expect(card, f.name).toContainText(f.name);
    await expect(page.locator(`#subnav [data-settab="${f.tab}"]`)).toHaveAttribute('aria-current', 'page');
  }
  // other words, the keyboard, and nothing found
  await page.fill('#setQ', 'rack');
  await expect(page.locator('#setHits button')).toHaveText([/^Item location/]);
  await page.press('#setQ', 'Enter');
  await expect(page.locator('#cItemSet')).toHaveClass(/hl/);
  await expect(page.locator('#setHits')).toHaveCount(0);
  await page.fill('#setQ', 'zzz');
  await expect(page.locator('#setHits')).toHaveText('No setting found. Try another word.');
  await page.press('#setQ', 'Escape');
  await expect(page.locator('#setHits')).toHaveCount(0);
});

test('the (i) button explains a setting; the UPI ID has one place and business details keep it', async ({ browser, request }) => {
  const page = await newPage(browser, 1440);
  await signInAs(page, await freshShop(request));
  await page.goto(APP + '/settings');
  const qr = page.locator('[data-box="sPayQr"]');
  await expect(qr.locator('small')).toHaveCount(0);
  await qr.locator('.st-help').click();
  await expect(qr.locator('small')).toHaveText('Unpaid invoices get a UPI QR for the balance due, beside your UPI ID.');
  await qr.locator('.st-help').click();
  await expect(qr.locator('small')).toHaveCount(0);

  await page.fill('#sUpi', 'verma@okhdfcbank');
  await page.press('#sUpi', 'Tab');
  await expect(page.locator('#toast')).toHaveText('Payment details saved');
  await page.fill('#bzCity', 'Kanpur');
  await page.click('#bzSaveBtn');
  await expect(page.locator('#toast')).toHaveText('Business details saved');
  await page.reload();
  await expect(page.locator('#bzCity')).toHaveValue('Kanpur');
  await expect(page.locator('#sUpi')).toHaveValue('verma@okhdfcbank');

  let saved: Promise<unknown>;
  // a wrong UPI ID is not saved, not even with the name; an empty one takes it away
  await page.fill('#sUpi', 'verma');
  await expect(page.locator('#sUpiErr')).toBeVisible();
  await page.fill('#sUpiN', 'Verma Stores');
  saved = page.waitForResponse((r) => r.url().includes('/settings') && r.request().method() !== 'GET' && r.request().method() !== 'OPTIONS' && r.ok());
  await page.press('#sUpiN', 'Tab');
  await saved;
  await page.reload();
  await expect(page.locator('#sUpiN')).toHaveValue('Verma Stores');
  await expect(page.locator('#sUpi')).toHaveValue('verma@okhdfcbank');
  saved = page.waitForResponse((r) => r.url().includes('/settings') && r.request().method() !== 'GET' && r.request().method() !== 'OPTIONS' && r.ok());
  await page.fill('#sUpi', '');
  await page.press('#sUpi', 'Tab');
  await saved;
  await page.reload();
  await expect(page.locator('#sUpiN')).toHaveValue('Verma Stores');
  await expect(page.locator('#sUpi')).toHaveValue('');
});

test('amount in words has one tick, which also brings back words hidden the old way', async ({ browser, request }) => {
  const page = await newPage(browser, 1440);
  await signInAs(page, await freshShop(request));
  await page.goto(APP + '/settings');
  await open(page, 'print');
  await page.click('[data-prsub="what"]');
  const words = page.locator('#pvPaper', { hasText: 'Amount in Words' });
  await expect(words).toHaveCount(1);
  await page.uncheck('#pWords');
  await expect(words).toHaveCount(0);
  await page.check('#pWords');
  await expect(words).toHaveCount(1);
});

test('staff: no Items tab, and the search doesn’t offer it', async ({ browser, request }) => {
  const owner = await freshShop(request);
  const page = await newPage(browser, 1440);
  await signInAs(page, await addStaff(owner, 'Mohan Lal'));
  await page.goto(APP + '/settings');
  await page.waitForSelector('#setQ');
  await expect(page.locator('#subnav [data-settab="items"]')).toHaveCount(0);
  await page.fill('#setQ', 'rack');
  await expect(page.locator('#setHits')).toHaveText('No setting found. Try another word.');
});
