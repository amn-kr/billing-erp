/** Fill a purchase bill from a photo: the real app and API with a pretend Claude (nothing leaves this computer, no cost). */
import { createRequire } from 'node:module';
import { expect, test, type Page } from '@playwright/test';
import type * as FakeClaudeModule from '../../api/test/fake-claude';
import { APP, freshShop, newPage, signInAs } from './setup';

const { ANSWER, startFakeClaude } = createRequire(import.meta.url)('../../api/test/fake-claude.ts') as typeof FakeClaudeModule;

let claude: FakeClaudeModule.FakeClaude;
test.beforeAll(async () => { claude = await startFakeClaude(3199); });
test.afterAll(async () => { await claude.close(); });

const line = { ...ANSWER.lines[0]!, name: 'LED bulb 9W', qty: '10', rate: '60.00', gstPercent: '12', amount: '600.00' };
const bill = { ...ANSWER, supplier: { name: 'Kanpur Lights House', gstin: '', phone: '' }, billNo: 'KL-778', transport: '', lines: [line, { ...line, name: 'Ceramic Holder B22', qty: '20', unit: 'Nos', rate: '15.00', amount: '300.00', unsure: ['rate'] }], total: '1008.00' };
const PAPER = `<body style="margin:0;padding:40px;width:900px;font:20px Arial;background:#fff"><h1>Kanpur Lights House</h1><p>Tax Invoice KL-778 &nbsp; Date 28/09/2026</p>
<table border=1 cellpadding=10 width=100% style="border-collapse:collapse"><tr><th>Item<th>Qty<th>Rate<th>GST<th>Amount<tr><td>LED bulb 9W<td>10 Pcs<td>60.00<td>12%<td>600.00<tr><td>Ceramic Holder B22<td>20 Nos<td>15.00<td>12%<td>300.00</table><h2>Total 1,008.00</h2></body>`;

async function photo(page: Page): Promise<Buffer> {
  const p = await page.context().newPage();
  await p.setContent(PAPER);
  const b = await p.screenshot({ type: 'jpeg' });
  await p.close();
  return b;
}
async function start(browser: Parameters<typeof newPage>[0], request: Parameters<typeof freshShop>[0]) {
  const page = await newPage(browser, 1366);
  await signInAs(page, await freshShop(request, 'purchase-shop'));
  await page.goto(APP + '/purchases/new?kind=bill');
  await page.waitForSelector('#peScan');
  claude.next = { answer: bill };
  claude.calls.length = 0;
  return page;
}
const choose = async (page: Page) => page.setInputFiles('#peScanFile', { name: 'bill.jpg', mimeType: 'image/jpeg', buffer: await photo(page) });

test('a photo fills the bill; the person checks it, adds the missing item and saves', async ({ browser, request }) => {
  const page = await start(browser, request);
  await choose(page);
  await expect(page.locator('#peScanCard')).toContainText('Check it, then press Save');
  await expect(page.locator('#peRef')).toHaveValue('KL-778');
  await expect(page.locator('#peRefDate')).toHaveValue('2026-09-28');
  const r0 = page.locator('#peRows tr[data-ln="0"]'), r1 = page.locator('#peRows tr[data-ln="1"]');
  await expect(r0.locator('[data-pf="qty"]')).toHaveValue('10');
  await expect(r0.locator('[data-pf="rate"]')).toHaveValue('60');
  await expect(r0.locator('[data-pf="gst"]')).toHaveValue('12');
  await expect(r1.locator('.pe-item')).toHaveValue('Ceramic Holder B22');
  await expect(page.locator('#peTot .tt b')).toHaveText('1,008.00');
  await expect(page.locator('#peScanNotes')).toContainText('Row 2: “Ceramic Holder B22” isn’t in your items');
  if (process.env.SCAN_PICTURE) { await page.mouse.move(0, 0); await page.setViewportSize({ width: 1366, height: 980 }); await page.screenshot({ path: process.env.SCAN_PICTURE }); await page.setViewportSize({ width: 1024, height: 900 }); await page.screenshot({ path: process.env.SCAN_PICTURE.replace('.png', '-1024.png') }); await page.setViewportSize({ width: 1366, height: 768 }); }
  // nothing is saved by the reading, and the missing item stops the save
  await page.click('#peSave');
  await expect(page.locator('#peErr')).toContainText(/Choose the supplier|isn’t in your items/);
  // supplier
  await page.click('#peParty');
  await page.fill('#peParty', 'Kanpur');
  await page.waitForTimeout(150);
  await page.keyboard.press('ArrowDown'); await page.keyboard.press('Enter');
  await expect(page.locator('#peParty_ .sipi')).toBeVisible();
  // the new item starts with what the bill says, and the line keeps the bill's quantity and rate
  await r1.locator('.pe-item').click();
  await page.locator('.cbl:not([hidden])').getByText('Add new item').click();
  await expect(page.locator('#aiName')).toHaveValue('Ceramic Holder B22');
  await expect(page.locator('#ai [data-f="gst"]')).toHaveValue('12');
  await expect(page.locator('#ai [data-f="hsn"]')).toHaveValue('8539');
  await page.click('#aiSave');
  await expect(r1.locator('small')).toContainText('Stock');
  await expect(r1.locator('[data-pf="qty"]')).toHaveValue('20');
  await expect(r1.locator('[data-pf="rate"]')).toHaveValue('15');
  // the rate Claude was unsure of is still marked: saving asks
  await page.click('#peSave');
  await expect(page.locator('#slm')).toContainText('Save without checking?');
  await page.click('#slmCancel');
  await page.click('#peScanOk');
  await page.click('#peSave');
  await expect(page.locator('#toast')).toHaveText('Purchase Bill saved successfully');
  await expect(page.locator('#puRows tr[data-bno="PB-0003"]')).toContainText('1,008.00');
});

test('read again uses the better model; a total that differs is said; the bill can be shown', async ({ browser, request }) => {
  const page = await start(browser, request);
  claude.next = { answer: { ...bill, total: '1100.00' } };
  await choose(page);
  await expect(page.locator('#peScanNotes')).toContainText('92.00 less');
  await page.click('#peScanShow');
  await expect(page.locator('#slmBody img')).toBeVisible();
  await page.click('#slmCancel');
  claude.next = { answer: bill };
  await page.click('#peScanAgain');
  await expect(page.locator('#peScanNotes')).not.toContainText('less');
  await expect(page.locator('#peScanAgain')).toHaveCount(0);
  expect(claude.calls.map((c) => c.body.model)).toEqual(['claude-haiku-5-5', 'claude-sonnet-5-6']);
  await expect(page.locator('#peScanCard')).toContainText('2 of 10 bills read');
});

test('a failed reading leaves the screen as it was; replacing typed work asks first', async ({ browser, request }) => {
  const page = await start(browser, request);
  await page.locator('#peRows .pe-item').first().fill('Typed by hand');
  await choose(page);
  await expect(page.locator('#slm')).toContainText('Replace what is entered?');
  await page.click('#slmCancel');
  expect(claude.calls).toEqual([]);
  claude.next = { answer: { ...bill, isBill: false, lines: [] } };
  await choose(page);
  await page.click('#slmOk');
  await expect(page.locator('#toast')).toContainText('doesn’t look like a bill');
  await expect(page.locator('#peRows .pe-item').first()).toHaveValue('Typed by hand');
  await expect(page.locator('#peScanCard')).toHaveCount(0);
});
